#pragma once
#include "url/gurl.h"
#include <string>

namespace url {

class Origin {
 public:
  Origin() = default;
  static Origin Create(const GURL& url) {
    Origin o;
    if (url.is_valid()) {
      o.scheme_ = url.scheme();
      o.host_ = url.host();
      o.port_ = url.port();
      o.opaque_ = o.scheme_.empty();
    }
    return o;
  }
  const std::string& scheme() const { return scheme_; }
  const std::string& host() const { return host_; }
  bool opaque() const { return opaque_; }
  bool IsSameOriginWith(const Origin& other) const { return !opaque_ && *this == other; }
  bool DomainIs(base::StringPiece domain) const {
    if (opaque_ || host_.size() < domain.size()) return false;
    if (host_.size() == domain.size()) return base::EqualsCaseInsensitiveASCII(host_, domain);
    size_t off = host_.size() - domain.size();
    return host_[off - 1] == '.' && base::EqualsCaseInsensitiveASCII(base::StringPiece(host_).substr(off), domain);
  }
  std::string Serialize() const {
    if (opaque_) return "null";
    return scheme_ + "://" + host_ + (port_.empty() ? "" : ":" + port_);
  }
  GURL GetURL() const { return opaque_ ? GURL() : GURL(Serialize()); }
  bool operator==(const Origin& other) const {
    return opaque_ == other.opaque_ && scheme_ == other.scheme_ && host_ == other.host_ && port_ == other.port_;
  }
  bool operator!=(const Origin& other) const { return !(*this == other); }
 private:
  std::string scheme_;
  std::string host_;
  std::string port_;
  bool opaque_ = true;
};

}  // namespace url
