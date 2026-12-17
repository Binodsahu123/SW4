#include "kiwi_installer_core.h"

#include <algorithm>
#include <cctype>
#include <cstring>
#include <sstream>

namespace kiwi::extension {

namespace {

std::string ToLower(std::string s) {
    std::transform(s.begin(), s.end(), s.begin(),
                   [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    return s;
}

bool EndsWith(const std::string& s, const std::string& suffix) {
    if (s.size() < suffix.size()) return false;
    return std::equal(suffix.rbegin(), suffix.rend(), s.rbegin());
}

uint32_t ReadLe32(const uint8_t* p) {
    return static_cast<uint32_t>(p[0]) |
           (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) |
           (static_cast<uint32_t>(p[3]) << 24);
}

std::string BytesToExtensionId(const uint8_t* raw16) {
    std::string out;
    out.reserve(32);
    for (int i = 0; i < 16; ++i) {
        const uint8_t b = raw16[i];
        out.push_back(static_cast<char>('a' + ((b >> 4) & 0x0F)));
        out.push_back(static_cast<char>('a' + (b & 0x0F)));
    }
    return out;
}

// Reads varint from protobuf buffer.
bool ReadVarint(const uint8_t* data, size_t len, size_t& pos, uint64_t& val) {
    val = 0;
    int shift = 0;
    while (pos < len && shift < 64) {
        uint8_t b = data[pos++];
        val |= static_cast<uint64_t>(b & 0x7F) << shift;
        if ((b & 0x80) == 0) return true;
        shift += 7;
    }
    return false;
}

// Extracts CrxFileHeader.crx_id (field 10000, wire type 2 = length-delimited 16 bytes) if present.
std::string ExtractCrx3IdFromHeader(const uint8_t* hdr, size_t hdrLen) {
    size_t pos = 0;
    while (pos < hdrLen) {
        uint64_t tag = 0;
        if (!ReadVarint(hdr, hdrLen, pos, tag)) break;
        const uint64_t fieldNum = tag >> 3;
        const uint64_t wireType = tag & 0x07;
        if (wireType == 2) {
            uint64_t length = 0;
            if (!ReadVarint(hdr, hdrLen, pos, length)) break;
            if (pos + length > hdrLen) break;
            if (fieldNum == 10000 && length == 16) {
                return BytesToExtensionId(hdr + pos);
            }
            pos += static_cast<size_t>(length);
        } else if (wireType == 0) {
            uint64_t dummy = 0;
            if (!ReadVarint(hdr, hdrLen, pos, dummy)) break;
        } else if (wireType == 1) {
            if (pos + 8 > hdrLen) break;
            pos += 8;
        } else if (wireType == 5) {
            if (pos + 4 > hdrLen) break;
            pos += 4;
        } else {
            break;
        }
    }
    return "";
}

std::string StripQueryAndFragment(const std::string& url) {
    size_t cut = url.find_first_of("?#");
    return cut == std::string::npos ? url : url.substr(0, cut);
}

}  // namespace

bool KiwiInstallerCore::IsExtensionDownload(const std::string& url,
                                              const std::string& mimeType,
                                              const std::string& contentDisposition) {
    const std::string lowerMime = ToLower(mimeType);
    if (lowerMime == "application/x-chrome-extension" ||
        lowerMime == "application/x-navigator-extension") {
        return true;
    }

    const std::string lowerUrl = ToLower(url);
    const std::string cleanUrl = StripQueryAndFragment(lowerUrl);
    if (EndsWith(cleanUrl, ".crx") || EndsWith(cleanUrl, ".user.js")) {
        return true;
    }

    if (lowerUrl.find("clients2.google.com/service/update2/crx") != std::string::npos ||
        lowerUrl.find("clients2.googleusercontent.com/crx/") != std::string::npos) {
        return true;
    }

    const std::string lowerDisp = ToLower(contentDisposition);
    if (lowerDisp.find(".crx") != std::string::npos) {
        return true;
    }

    return false;
}

bool KiwiInstallerCore::IsTrustedWebstoreUrl(const std::string& url) {
    const std::string lower = ToLower(url);
    return lower.rfind("https://chromewebstore.google.com/", 0) == 0 ||
           lower.rfind("https://chrome.google.com/webstore", 0) == 0 ||
           lower.rfind("https://clients2.google.com/service/update2/crx", 0) == 0 ||
           lower.rfind("https://clients2.googleusercontent.com/crx/", 0) == 0;
}

std::string KiwiInstallerCore::BuildWebstoreCrxUrl(const std::string& extensionId,
                                                     const std::string& prodVersion) {
    const std::string ver = prodVersion.empty() ? "124.0.0.0" : prodVersion;
    return "https://clients2.google.com/service/update2/crx?response=redirect&prodversion=" +
           ver + "&acceptformat=crx2,crx3&x=id%3D" + extensionId + "%26uc";
}

CrxHeaderInfo KiwiInstallerCore::InspectCrxHeader(const uint8_t* data, size_t size) {
    CrxHeaderInfo info;
    if (!data || size < 12) {
        info.error = "Package too small";
        return info;
    }

    // Raw ZIP magic: PK\x03\x04
    if (data[0] == 0x50 && data[1] == 0x4B && data[2] == 0x03 && data[3] == 0x04) {
        info.valid = true;
        info.isCrx = false;
        info.version = 0;
        info.zipOffset = 0;
        return info;
    }

    // CRX magic: "Cr24"
    if (data[0] != 'C' || data[1] != 'r' || data[2] != '2' || data[3] != '4') {
        info.error = "Invalid CRX/ZIP magic header";
        return info;
    }

    info.isCrx = true;
    const uint32_t version = ReadLe32(data + 4);
    info.version = version;

    if (version == 3) {
        const uint32_t hdrLen = ReadLe32(data + 8);
        const size_t zipOffset = 12 + static_cast<size_t>(hdrLen);
        if (zipOffset >= size) {
            info.error = "Truncated CRX3 header";
            return info;
        }
        info.valid = true;
        info.zipOffset = zipOffset;
        info.extensionId = ExtractCrx3IdFromHeader(data + 12, hdrLen);
        return info;
    }

    if (version == 2 && size >= 16) {
        const uint32_t pubKeyLen = ReadLe32(data + 8);
        const uint32_t sigLen = ReadLe32(data + 12);
        const size_t zipOffset = 16 + static_cast<size_t>(pubKeyLen) + static_cast<size_t>(sigLen);
        if (zipOffset >= size) {
            info.error = "Truncated CRX2 header";
            return info;
        }
        info.valid = true;
        info.zipOffset = zipOffset;
        return info;
    }

    info.error = "Unsupported CRX version";
    return info;
}

std::string KiwiInstallerCore::InspectCrxHeaderJson(const uint8_t* data, size_t size) {
    const CrxHeaderInfo info = InspectCrxHeader(data, size);
    std::ostringstream oss;
    oss << "{\"valid\":" << (info.valid ? "true" : "false")
        << ",\"isCrx\":" << (info.isCrx ? "true" : "false")
        << ",\"version\":" << info.version
        << ",\"zipOffset\":" << info.zipOffset
        << ",\"extensionId\":\"" << info.extensionId << "\""
        << ",\"error\":\"" << info.error << "\"}";
    return oss.str();
}

bool KiwiInstallerCore::IsSafeArchiveEntryPath(const std::string& entryName) {
    if (entryName.empty() || entryName[0] == '/' || entryName[0] == '\\') return false;
    if (entryName.find("..") != std::string::npos) return false;
    const std::string lower = ToLower(entryName);
    if (lower.rfind("__macosx/", 0) == 0) return false;
    return true;
}

}  // namespace kiwi::extension
