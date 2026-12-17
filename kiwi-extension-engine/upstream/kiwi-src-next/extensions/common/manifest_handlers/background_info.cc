// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright 2013 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#include "extensions/common/manifest_handlers/background_info.h"

namespace extensions {

BackgroundInfo::BackgroundInfo() = default;
BackgroundInfo::~BackgroundInfo() = default;

// static
const std::string& BackgroundInfo::GetBackgroundURL(const BackgroundInfo* info) {
  static const std::string kEmpty;
  return info ? info->background_url : kEmpty;
}

// static
const std::vector<std::string>& BackgroundInfo::GetBackgroundScripts(const BackgroundInfo* info) {
  static const std::vector<std::string> kEmpty;
  return info ? info->background_scripts : kEmpty;
}

// static
const std::string& BackgroundInfo::GetBackgroundServiceWorkerScript(const BackgroundInfo* info) {
  static const std::string kEmpty;
  return info ? info->service_worker_script : kEmpty;
}

// static
BackgroundServiceWorkerScriptType BackgroundInfo::GetBackgroundServiceWorkerType(
    const BackgroundInfo* info) {
  return info ? info->service_worker_type : BackgroundServiceWorkerScriptType::kClassic;
}

// static
bool BackgroundInfo::HasBackgroundPage(const BackgroundInfo* info) {
  return info && (!info->background_url.empty() || !info->background_scripts.empty());
}

// static
bool BackgroundInfo::HasPersistentBackgroundPage(const BackgroundInfo* info) {
  return HasBackgroundPage(info) && info->is_persistent;
}

// static
bool BackgroundInfo::HasLazyBackgroundPage(const BackgroundInfo* info) {
  return HasBackgroundPage(info) && !info->is_persistent;
}

// static
bool BackgroundInfo::IsServiceWorkerBased(const BackgroundInfo* info) {
  return info && !info->service_worker_script.empty();
}

}  // namespace extensions
