// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright 2013 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#include "extension_urls.h"
#include "constants.h"

namespace extensions {

bool IsSourceFromAnExtension(std::string_view source) {
  return source.rfind("chrome-extension://", 0) == 0 ||
         source == "event_bindings" ||
         source == "schemaUtils";
}

}  // namespace extensions

namespace extension_urls {

const char kChromeWebstoreBaseURL[] = "https://chrome.google.com/webstore";
const char kChromeWebstoreUpdateURL[] =
    "https://clients2.google.com/service/update2/crx";

std::string GetWebstoreLaunchURL() {
  return kChromeWebstoreBaseURL;
}

std::string GetWebstoreExtensionsCategoryURL() {
  return std::string(kChromeWebstoreBaseURL) + "/category/extensions";
}

std::string GetWebstoreItemDetailURLPrefix() {
  return std::string(kChromeWebstoreBaseURL) + "/detail/";
}

std::string GetWebstoreItemJsonDataURL(const std::string& extension_id) {
  return std::string(kChromeWebstoreBaseURL) + "/inlineinstall/detail/" +
         extension_id;
}

std::string GetDefaultWebstoreUpdateUrl() {
  return kChromeWebstoreUpdateURL;
}

std::string GetWebstoreUpdateUrl() {
  return GetDefaultWebstoreUpdateUrl();
}

bool IsWebstoreUpdateUrl(std::string_view url) {
  return url.rfind(kChromeWebstoreUpdateURL, 0) == 0;
}

}  // namespace extension_urls
