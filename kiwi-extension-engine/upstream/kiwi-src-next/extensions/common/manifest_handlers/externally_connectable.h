// Copyright 2014 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#ifndef EXTENSIONS_COMMON_MANIFEST_HANDLERS_EXTERNALLY_CONNECTABLE_H_
#define EXTENSIONS_COMMON_MANIFEST_HANDLERS_EXTERNALLY_CONNECTABLE_H_

#include <string_view>
#include <vector>

#include "extensions/common/extension_id.h"
#include "extensions/common/url_pattern_set.h"

namespace extensions {

// Adapted in-place for Android C++17 (using adapted URLPatternSet).
struct ExternallyConnectableInfo {
  ExternallyConnectableInfo();
  ~ExternallyConnectableInfo();

  URLPatternSet matches;
  std::vector<ExtensionId> ids;
  bool all_ids = false;
  bool accepts_tls_channel_id = false;

  bool IdCanConnect(std::string_view id) const;
  bool MatchesURL(std::string_view url) const;
};

}  // namespace extensions

#endif  // EXTENSIONS_COMMON_MANIFEST_HANDLERS_EXTERNALLY_CONNECTABLE_H_
