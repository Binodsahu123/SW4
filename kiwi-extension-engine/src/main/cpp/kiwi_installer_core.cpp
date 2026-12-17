#include "kiwi_installer_core.h"
#include "extensions/common/extension_urls.h"
#include "base/strings/string_util.h"
#include <algorithm>
#include <cstring>

namespace kiwi_installer {

namespace {

uint32_t ReadLE32(const uint8_t* p) {
  return static_cast<uint32_t>(p[0]) |
         (static_cast<uint32_t>(p[1]) << 8) |
         (static_cast<uint32_t>(p[2]) << 16) |
         (static_cast<uint32_t>(p[3]) << 24);
}

// Minimal SHA-256 for CRX2/CRX3 [a-p]{32} extension ID derivation without external deps
void Sha256(const uint8_t* data, size_t len, uint8_t out[32]) {
  static const uint32_t K[64] = {
    0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,
    0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,
    0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,
    0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,
    0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,
    0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,
    0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,
    0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2
  };
  uint32_t H[8] = {
    0x6a09e667,0xbb67ae85,0x3c6ef372,0xa54ff53a,
    0x510e527f,0x9b05688c,0x1f83d9ab,0x5be0cd19
  };
  auto rotr = [](uint32_t x, uint32_t n) { return (x >> n) | (x << (32 - n)); };
  std::vector<uint8_t> msg(data, data + len);
  msg.push_back(0x80);
  while ((msg.size() % 64) != 56) msg.push_back(0x00);
  uint64_t bit_len = static_cast<uint64_t>(len) * 8;
  for (int i = 7; i >= 0; --i) msg.push_back(static_cast<uint8_t>((bit_len >> (i * 8)) & 0xFF));
  for (size_t off = 0; off < msg.size(); off += 64) {
    uint32_t w[64];
    for (int i = 0; i < 16; ++i) {
      w[i] = (static_cast<uint32_t>(msg[off + i * 4]) << 24) |
             (static_cast<uint32_t>(msg[off + i * 4 + 1]) << 16) |
             (static_cast<uint32_t>(msg[off + i * 4 + 2]) << 8) |
             static_cast<uint32_t>(msg[off + i * 4 + 3]);
    }
    for (int i = 16; i < 64; ++i) {
      uint32_t s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >> 3);
      uint32_t s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >> 10);
      w[i] = w[i - 16] + s0 + w[i - 7] + s1;
    }
    uint32_t a = H[0], b = H[1], c = H[2], d = H[3];
    uint32_t e = H[4], f = H[5], g = H[6], h = H[7];
    for (int i = 0; i < 64; ++i) {
      uint32_t S1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
      uint32_t ch = (e & f) ^ ((~e) & g);
      uint32_t t1 = h + S1 + ch + K[i] + w[i];
      uint32_t S0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
      uint32_t maj = (a & b) ^ (a & c) ^ (b & c);
      uint32_t t2 = S0 + maj;
      h = g; g = f; f = e; e = d + t1;
      d = c; c = b; b = a; a = t1 + t2;
    }
    H[0] += a; H[1] += b; H[2] += c; H[3] += d;
    H[4] += e; H[5] += f; H[6] += g; H[7] += h;
  }
  for (int i = 0; i < 8; ++i) {
    out[i * 4] = static_cast<uint8_t>(H[i] >> 24);
    out[i * 4 + 1] = static_cast<uint8_t>(H[i] >> 16);
    out[i * 4 + 2] = static_cast<uint8_t>(H[i] >> 8);
    out[i * 4 + 3] = static_cast<uint8_t>(H[i]);
  }
}

std::string DeriveIdFromKey(const uint8_t* key, size_t len) {
  uint8_t digest[32];
  Sha256(key, len, digest);
  std::string id;
  id.reserve(32);
  for (int i = 0; i < 16; ++i) {
    id.push_back(static_cast<char>('a' + ((digest[i] >> 4) & 0x0F)));
    id.push_back(static_cast<char>('a' + (digest[i] & 0x0F)));
  }
  return id;
}

std::string DeriveIdFromRaw16(const uint8_t* raw16) {
  std::string id;
  id.reserve(32);
  for (int i = 0; i < 16; ++i) {
    id.push_back(static_cast<char>('a' + ((raw16[i] >> 4) & 0x0F)));
    id.push_back(static_cast<char>('a' + (raw16[i] & 0x0F)));
  }
  return id;
}

bool ReadVarint(const uint8_t* data, size_t end, size_t* pos, uint64_t* out) {
  uint64_t val = 0;
  int shift = 0;
  while (*pos < end && shift < 64) {
    uint8_t b = data[(*pos)++];
    val |= static_cast<uint64_t>(b & 0x7F) << shift;
    if ((b & 0x80) == 0) {
      *out = val;
      return true;
    }
    shift += 7;
  }
  return false;
}

std::string ExtractCrx3Id(const uint8_t* header, size_t header_len) {
  size_t pos = 0;
  std::string fallback_key_id;
  while (pos < header_len) {
    uint64_t tag = 0;
    if (!ReadVarint(header, header_len, &pos, &tag)) break;
    uint32_t field = static_cast<uint32_t>(tag >> 3);
    uint32_t wire = static_cast<uint32_t>(tag & 0x07);
    if (wire == 2) {
      uint64_t len = 0;
      if (!ReadVarint(header, header_len, &pos, &len) || pos + len > header_len) break;
      if (field == 2 && fallback_key_id.empty()) {
        // AsymmetricKeyProof -> field 1 is public_key
        size_t sub_pos = pos;
        size_t sub_end = pos + static_cast<size_t>(len);
        while (sub_pos < sub_end) {
          uint64_t stag = 0;
          if (!ReadVarint(header, sub_end, &sub_pos, &stag)) break;
          if ((stag & 0x07) == 2) {
            uint64_t slen = 0;
            if (!ReadVarint(header, sub_end, &sub_pos, &slen) || sub_pos + slen > sub_end) break;
            if ((stag >> 3) == 1) {
              fallback_key_id = DeriveIdFromKey(header + sub_pos, static_cast<size_t>(slen));
              break;
            }
            sub_pos += static_cast<size_t>(slen);
          } else {
            break;
          }
        }
      } else if (field == 10000) {
        // SignedData -> field 1 is crx_id (16 bytes)
        size_t sub_pos = pos;
        size_t sub_end = pos + static_cast<size_t>(len);
        while (sub_pos < sub_end) {
          uint64_t stag = 0;
          if (!ReadVarint(header, sub_end, &sub_pos, &stag)) break;
          if ((stag & 0x07) == 2) {
            uint64_t slen = 0;
            if (!ReadVarint(header, sub_end, &sub_pos, &slen) || sub_pos + slen > sub_end) break;
            if ((stag >> 3) == 1 && slen == 16) {
              return DeriveIdFromRaw16(header + sub_pos);
            }
            sub_pos += static_cast<size_t>(slen);
          } else {
            break;
          }
        }
      }
      pos += static_cast<size_t>(len);
    } else if (wire == 0) {
      uint64_t dummy = 0;
      if (!ReadVarint(header, header_len, &pos, &dummy)) break;
    } else {
      break;
    }
  }
  return fallback_key_id;
}

}  // namespace

CrxParseResult ParseCrxHeader(const std::vector<uint8_t>& bytes) {
  CrxParseResult res;
  if (bytes.size() < 12) {
    res.error = "CRX file too small";
    return res;
  }
  if (std::memcmp(bytes.data(), "Cr24", 4) != 0) {
    res.error = "Invalid CRX magic";
    return res;
  }
  uint32_t ver = ReadLE32(bytes.data() + 4);
  res.version = ver;
  if (ver == 2) {
    if (bytes.size() < 16) {
      res.error = "CRX2 header truncated";
      return res;
    }
    uint32_t pub_len = ReadLE32(bytes.data() + 8);
    uint32_t sig_len = ReadLE32(bytes.data() + 12);
    uint64_t total = 16ULL + pub_len + sig_len;
    if (total > bytes.size() || pub_len == 0) {
      res.error = "CRX2 lengths out of bounds";
      return res;
    }
    res.zip_offset = static_cast<uint32_t>(total);
    res.extension_id = DeriveIdFromKey(bytes.data() + 16, pub_len);
    res.valid = true;
    return res;
  } else if (ver == 3) {
    uint32_t hdr_len = ReadLE32(bytes.data() + 8);
    uint64_t total = 12ULL + hdr_len;
    if (total > bytes.size() || hdr_len == 0) {
      res.error = "CRX3 header out of bounds";
      return res;
    }
    res.zip_offset = static_cast<uint32_t>(total);
    res.extension_id = ExtractCrx3Id(bytes.data() + 12, hdr_len);
    res.valid = !res.extension_id.empty();
    if (!res.valid) res.error = "CRX3 missing crx_id/key";
    return res;
  }
  res.error = "Unsupported CRX version";
  return res;
}

bool IsExtensionDownload(const std::string& url,
                         const std::string& mime_type,
                         const std::string& content_disposition) {
  std::string low_mime = base::ToLowerASCII(mime_type);
  if (low_mime == "application/x-chrome-extension" ||
      low_mime == "application/x-navigator-extension") {
    return true;
  }
  std::string low_url = base::ToLowerASCII(url);
  auto q = low_url.find('?');
  std::string path_only = (q == std::string::npos) ? low_url : low_url.substr(0, q);
  if (base::EndsWith(path_only, ".crx") || base::EndsWith(path_only, ".user.js")) {
    return true;
  }
  std::string low_cd = base::ToLowerASCII(content_disposition);
  return low_cd.find(".crx") != std::string::npos || low_cd.find(".user.js") != std::string::npos;
}

std::string BuildWebstoreCrxUrl(const std::string& extension_id,
                                const std::string& prod_version) {
  std::string base_url = extension_urls::GetWebstoreUpdateUrl().spec();
  std::string ver = prod_version.empty() ? "130.0.6723.58" : prod_version;
  return base_url + "?response=redirect&prodversion=" + ver +
         "&acceptformat=crx2,crx3&x=id%3D" + extension_id + "%26uc";
}

bool IsSafeArchiveEntryPath(const std::string& entry_path) {
  if (entry_path.empty() || entry_path.front() == '/' || entry_path.front() == '\\') return false;
  if (entry_path.find("..") != std::string::npos) {
    size_t pos = 0;
    while (pos < entry_path.size()) {
      size_t slash = entry_path.find_first_of("/\\", pos);
      std::string seg = (slash == std::string::npos)
          ? entry_path.substr(pos)
          : entry_path.substr(pos, slash - pos);
      if (seg == "..") return false;
      if (slash == std::string::npos) break;
      pos = slash + 1;
    }
  }
  return true;
}

}  // namespace kiwi_installer
