// Copyright 2013 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#ifndef EXTENSIONS_COMMON_MANIFEST_HANDLERS_BACKGROUND_INFO_H_
#define EXTENSIONS_COMMON_MANIFEST_HANDLERS_BACKGROUND_INFO_H_

#include <string>
#include <vector>

namespace extensions {

enum class BackgroundServiceWorkerScriptType {
  kClassic = 0,
  kModule = 1,
};

// Adapted in-place for Android C++17 (Chromium GURL/base::Value deps removed).
class BackgroundInfo {
 public:
  BackgroundInfo();
  ~BackgroundInfo();

  static const std::string& GetBackgroundURL(const BackgroundInfo* info);
  static const std::vector<std::string>& GetBackgroundScripts(const BackgroundInfo* info);
  static const std::string& GetBackgroundServiceWorkerScript(const BackgroundInfo* info);
  static BackgroundServiceWorkerScriptType GetBackgroundServiceWorkerType(const BackgroundInfo* info);
  static bool HasBackgroundPage(const BackgroundInfo* info);
  static bool HasPersistentBackgroundPage(const BackgroundInfo* info);
  static bool HasLazyBackgroundPage(const BackgroundInfo* info);
  static bool IsServiceWorkerBased(const BackgroundInfo* info);

  std::string background_url;
  std::vector<std::string> background_scripts;
  std::string service_worker_script;
  BackgroundServiceWorkerScriptType service_worker_type = BackgroundServiceWorkerScriptType::kClassic;
  bool is_persistent = true;
  bool allow_js_access = true;
};

}  // namespace extensions

#endif  // EXTENSIONS_COMMON_MANIFEST_HANDLERS_BACKGROUND_INFO_H_
