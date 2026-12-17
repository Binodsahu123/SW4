// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright 2014 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#include "extensions/common/manifest_handlers/externally_connectable.h"

#include <algorithm>

namespace extensions {

ExternallyConnectableInfo::ExternallyConnectableInfo() = default;
ExternallyConnectableInfo::~ExternallyConnectableInfo() = default;

bool ExternallyConnectableInfo::IdCanConnect(std::string_view id) const {
  if (all_ids) return true;
  return std::find(ids.begin(), ids.end(), id) != ids.end();
}

bool ExternallyConnectableInfo::MatchesURL(std::string_view url) const {
  return matches.MatchesURL(url);
}

}  // namespace extensions
