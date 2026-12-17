// Copyright 2013 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#ifndef EXTENSIONS_BROWSER_EXTENSION_REGISTRY_H_
#define EXTENSIONS_BROWSER_EXTENSION_REGISTRY_H_

#include <cstdint>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

#include "extensions/browser/uninstall_reason.h"
#include "extensions/common/extension_id.h"

namespace extensions {

// Adapted in-place for Android C++17 (Chromium KeyedService/BrowserContext deps removed).
class ExtensionRegistry {
 public:
  enum IncludeFlag {
    NONE = 0,
    ENABLED = 1 << 0,
    DISABLED = 1 << 1,
    TERMINATED = 1 << 2,
    BLOCKLISTED = 1 << 3,
    BLOCKED = 1 << 4,
    EVERYTHING = (1 << 5) - 1,
  };

  struct Record {
    ExtensionId id;
    std::string version;
    int manifest_version = 3;
    IncludeFlag state = ENABLED;
    bool ready = false;
  };

  ExtensionRegistry();
  ExtensionRegistry(const ExtensionRegistry&) = delete;
  ExtensionRegistry& operator=(const ExtensionRegistry&) = delete;
  ~ExtensionRegistry();

  static ExtensionRegistry* Get();

  bool AddEnabled(const ExtensionId& id, const std::string& version, int manifest_version);
  bool AddDisabled(const ExtensionId& id);
  bool AddTerminated(const ExtensionId& id);
  bool AddBlocklisted(const ExtensionId& id);
  bool AddBlocked(const ExtensionId& id);
  bool AddReady(const ExtensionId& id);
  bool RemoveExtension(const ExtensionId& id, UninstallReason reason = UNINSTALL_REASON_USER_INITIATED);

  bool HasExtension(const ExtensionId& id, int include_mask = EVERYTHING) const;
  std::string GetVersion(const ExtensionId& id) const;
  std::vector<Record> GenerateInstalledExtensionsSet(int include_mask = EVERYTHING) const;
  void ClearAll();

 private:
  bool MoveToSet(const ExtensionId& id, IncludeFlag target_state, bool clear_ready);

  mutable std::mutex mutex_;
  std::unordered_map<ExtensionId, Record> records_;
};

}  // namespace extensions

#endif  // EXTENSIONS_BROWSER_EXTENSION_REGISTRY_H_
