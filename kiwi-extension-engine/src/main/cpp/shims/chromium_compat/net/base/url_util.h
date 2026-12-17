#pragma once
#include "base/strings/escape.h"
#include "base/strings/string_piece.h"
#include "base/strings/string_util.h"
#include "url/gurl.h"
#include "url/url_util.h"
#include <string>

namespace net {
inline std::string CanonicalizeHost(base::StringPiece host, url::CanonHostInfo* host_info) {
  std::string out = base::ToLowerASCII(host);
  if (host_info) host_info->family = url::CanonHostInfo::NEUTRAL;
  return out;
}
inline GURL AppendQueryParameter(const GURL& url, base::StringPiece name, base::StringPiece value) {
  std::string sep = url.has_query() ? "&" : "?";
  return GURL(url.spec() + sep + base::EscapeQueryParamValue(name, true) + "=" + base::EscapeQueryParamValue(value, true));
}
inline bool GetValueForKeyInQuery(const GURL& url, base::StringPiece search_key, std::string* out_value) {
  const std::string& q = url.query();
  size_t pos = 0;
  while (pos < q.size()) {
    size_t amp = q.find('&', pos);
    std::string pair = (amp == std::string::npos) ? q.substr(pos) : q.substr(pos, amp - pos);
    size_t eq = pair.find('=');
    if (eq != std::string::npos && pair.substr(0, eq) == search_key) {
      if (out_value) *out_value = pair.substr(eq + 1);
      return true;
    }
    if (amp == std::string::npos) break;
    pos = amp + 1;
  }
  return false;
}
}  // namespace net
