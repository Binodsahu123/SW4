// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright 2014 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#include "extensions/common/manifest_handlers/extension_action_handler.h"

namespace extensions {

ActionInfo::ActionInfo(Type type) : type(type) {}
ActionInfo::~ActionInfo() = default;

}  // namespace extensions
