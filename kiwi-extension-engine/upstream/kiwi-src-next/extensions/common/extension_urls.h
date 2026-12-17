// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright 2013 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#ifndef EXTENSIONS_COMMON_EXTENSION_URLS_H_
#define EXTENSIONS_COMMON_EXTENSION_URLS_H_

#include <string>
#include <string_view>

namespace extensions {

// Determine whether or not a source came from an extension.
bool IsSourceFromAnExtension(std::string_view source);

}  // namespace extensions

namespace extension_urls {

extern const char kChromeWebstoreBaseURL[];
extern const char kChromeWebstoreUpdateURL[];

std::string GetWebstoreLaunchURL();
std::string GetWebstoreExtensionsCategoryURL();
std::string GetWebstoreItemDetailURLPrefix();
std::string GetWebstoreItemJsonDataURL(const std::string& extension_id);
std::string GetDefaultWebstoreUpdateUrl();
std::string GetWebstoreUpdateUrl();
bool IsWebstoreUpdateUrl(std::string_view url);

}  // namespace extension_urls

#endif  // EXTENSIONS_COMMON_EXTENSION_URLS_H_
