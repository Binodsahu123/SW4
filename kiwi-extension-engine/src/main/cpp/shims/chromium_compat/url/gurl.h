#pragma once
#include "base/check_op.h"
#include "base/strings/string_piece.h"
#include "base/strings/string_util.h"
#include "base/strings/utf_string_conversions.h"
#include <string>

class GURL {
 public:
  GURL() = default;
  explicit GURL(base::StringPiece url_string) : spec_(url_string) { Parse(); }
  explicit GURL(base::StringPiece16 url_string) : spec_(base::UTF16ToUTF8(url_string)) { Parse(); }
  explicit GURL(const std::string& url_string) : spec_(url_string) { Parse(); }
  explicit GURL(const char* url_string) : spec_(url_string ? url_string : "") { Parse(); }

  bool is_valid() const { return valid_; }
  bool is_empty() const { return spec_.empty(); }
  const std::string& spec() const { return spec_; }

  std::string scheme() const { return scheme_; }
  base::StringPiece scheme_piece() const { return scheme_; }
  std::string host() const { return host_; }
  base::StringPiece host_piece() const { return host_; }
  std::string port() const { return port_; }
  int EffectiveIntPort() const {
    if (!port_.empty()) {
      int p = 0;
      for (char c : port_) if (c >= '0' && c <= '9') p = p * 10 + (c - '0');
      return p;
    }
    if (SchemeIs("http") || SchemeIs("ws")) return 80;
    if (SchemeIs("https") || SchemeIs("wss")) return 443;
    if (SchemeIs("ftp")) return 21;
    return -1;
  }
  std::string path() const { return path_; }
  base::StringPiece path_piece() const { return path_; }
  std::string query() const { return query_; }
  bool has_query() const { return !query_.empty(); }
  bool has_host() const { return !host_.empty(); }
  bool has_port() const { return !port_.empty(); }
  bool has_path() const { return !path_.empty(); }
  std::string PathForRequest() const { return query_.empty() ? path_ : (path_ + "?" + query_); }
  std::string ExtractFileName() const {
    auto slash = path_.rfind('/');
    return slash == std::string::npos ? path_ : path_.substr(slash + 1);
  }
  const GURL* inner_url() const { return nullptr; }
  bool SchemeIsFileSystem() const { return SchemeIs("filesystem"); }
  bool HostIsIPAddress() const {
    if (host_.empty()) return false;
    if (host_.front() == '[' && host_.back() == ']') return true;
    for (char c : host_) if (!((c >= '0' && c <= '9') || c == '.')) return false;
    return true;
  }
  bool SchemeIs(base::StringPiece s) const { return base::EqualsCaseInsensitiveASCII(scheme_, s); }
  bool SchemeIsHTTPOrHTTPS() const { return SchemeIs("http") || SchemeIs("https"); }
  bool SchemeIsFile() const { return SchemeIs("file"); }
  bool DomainIs(base::StringPiece domain) const {
    if (host_.size() < domain.size()) return false;
    if (host_.size() == domain.size()) return base::EqualsCaseInsensitiveASCII(host_, domain);
    size_t off = host_.size() - domain.size();
    return host_[off - 1] == '.' && base::EqualsCaseInsensitiveASCII(base::StringPiece(host_).substr(off), domain);
  }

  GURL GetWithEmptyPath() const {
    if (!valid_) return GURL();
    return GURL(scheme_ + "://" + host_ + (port_.empty() ? "" : ":" + port_) + "/");
  }
  GURL DeprecatedGetOriginAsURL() const { return GetWithEmptyPath(); }

  bool operator==(const GURL& other) const { return spec_ == other.spec_; }
  bool operator!=(const GURL& other) const { return spec_ != other.spec_; }
  bool operator<(const GURL& other) const { return spec_ < other.spec_; }

  static const GURL& EmptyGURL() {
    static const GURL kEmpty;
    return kEmpty;
  }

 private:
  void Parse() {
    auto scheme_end = spec_.find(':');
    if (scheme_end == std::string::npos || scheme_end == 0) {
      valid_ = false;
      return;
    }
    scheme_ = base::ToLowerASCII(base::StringPiece(spec_).substr(0, scheme_end));
    valid_ = true;
    size_t pos = scheme_end + 1;
    if (pos + 1 < spec_.size() && spec_[pos] == '/' && spec_[pos + 1] == '/') {
      pos += 2;
      size_t path_start = spec_.find_first_of("/?#", pos);
      std::string authority = (path_start == std::string::npos)
          ? spec_.substr(pos)
          : spec_.substr(pos, path_start - pos);
      auto colon = authority.rfind(':');
      if (colon != std::string::npos && authority.find(']') == std::string::npos) {
        host_ = base::ToLowerASCII(authority.substr(0, colon));
        port_ = authority.substr(colon + 1);
      } else {
        host_ = base::ToLowerASCII(authority);
      }
      if (path_start != std::string::npos) {
        auto q = spec_.find('?', path_start);
        auto f = spec_.find('#', path_start);
        size_t p_end = std::min(q, f);
        path_ = spec_.substr(path_start, p_end - path_start);
        if (q != std::string::npos && q < f) {
          query_ = spec_.substr(q + 1, (f == std::string::npos ? spec_.size() : f) - (q + 1));
        }
      } else {
        path_ = "/";
      }
    } else {
      path_ = spec_.substr(pos);
    }
  }

  std::string spec_;
  std::string scheme_;
  std::string host_;
  std::string port_;
  std::string path_;
  std::string query_;
  bool valid_ = false;
};
