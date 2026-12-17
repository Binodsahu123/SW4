// Copyright 2014 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#ifndef EXTENSIONS_COMMON_MANIFEST_HANDLERS_WEB_ACCESSIBLE_RESOURCES_INFO_H_
#define EXTENSIONS_COMMON_MANIFEST_HANDLERS_WEB_ACCESSIBLE_RESOURCES_INFO_H_

#include <set>
#include <string>
#include <string_view>
#include <vector>

#include "extensions/common/extension_id.h"
#include "extensions/common/url_pattern_set.h"

namespace extensions {

// Adapted in-place for Android C++17 (Chromium base/absl/url::Origin deps removed).
struct WebAccessibleResourcesInfo {
  WebAccessibleResourcesInfo();
  ~WebAccessibleResourcesInfo();

  struct Entry {
    Entry();
    Entry(Entry&& other) noexcept;
    ~Entry();

    std::vector<std::string> resources;
    URLPatternSet matches;
    std::set<ExtensionId> extension_ids;
    bool use_dynamic_url = false;
    bool allow_all_extensions = false;
  };

  static bool IsResourceWebAccessible(const WebAccessibleResourcesInfo* info,
                                      int manifest_version,
                                      std::string_view relative_path,
                                      std::string_view initiator_url);
  static bool HasWebAccessibleResources(const WebAccessibleResourcesInfo* info);
  static bool ShouldUseDynamicUrl(const WebAccessibleResourcesInfo* info,
                                  std::string_view resource);

  std::vector<Entry> web_accessible_resources;
};

}  // namespace extensions

#endif  // EXTENSIONS_COMMON_MANIFEST_HANDLERS_WEB_ACCESSIBLE_RESOURCES_INFO_H_
