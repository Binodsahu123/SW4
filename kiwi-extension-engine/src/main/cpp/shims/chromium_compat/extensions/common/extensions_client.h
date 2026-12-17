#pragma once
#include "url/gurl.h"
#include <string>

namespace extensions {
class ExtensionsClient {
 public:
  static ExtensionsClient* Get() {
    static ExtensionsClient instance;
    return &instance;
  }
  const GURL& GetWebstoreBaseURL() const {
    static const GURL kUrl("https://chrome.google.com/webstore");
    return kUrl;
  }
  const GURL& GetNewWebstoreBaseURL() const {
    static const GURL kUrl("https://chromewebstore.google.com/");
    return kUrl;
  }
  const GURL& GetWebstoreUpdateURL() const {
    static const GURL kUrl("https://clients2.google.com/service/update2/crx");
    return kUrl;
  }
  bool IsScriptableURL(const GURL& /*url*/, std::string* /*error*/) const { return true; }
  bool IsBlocklistUpdateURL(const GURL& url) const {
    return url.DomainIs("clients2.google.com") || url.DomainIs("sb-ssl.google.com");
  }
};
}  // namespace extensions
