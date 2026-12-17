// Adapted in-place for Android C++17 (verified with chromium_shims)
// Copyright 2013 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#include "extensions/browser/extension_registry.h"

namespace extensions {

ExtensionRegistry::ExtensionRegistry() = default;
ExtensionRegistry::~ExtensionRegistry() = default;

// static
ExtensionRegistry* ExtensionRegistry::Get() {
  static ExtensionRegistry* instance = new ExtensionRegistry();
  return instance;
}

bool ExtensionRegistry::AddEnabled(const ExtensionId& id,
                                   const std::string& version,
                                   int manifest_version) {
  if (id.empty()) return false;
  std::lock_guard<std::mutex> lock(mutex_);
  auto& rec = records_[id];
  rec.id = id;
  rec.version = version;
  rec.manifest_version = manifest_version;
  rec.state = ENABLED;
  rec.ready = false;
  return true;
}

bool ExtensionRegistry::MoveToSet(const ExtensionId& id,
                                  IncludeFlag target_state,
                                  bool clear_ready) {
  if (id.empty()) return false;
  std::lock_guard<std::mutex> lock(mutex_);
  auto it = records_.find(id);
  if (it == records_.end()) return false;
  it->second.state = target_state;
  if (clear_ready) it->second.ready = false;
  return true;
}

bool ExtensionRegistry::AddDisabled(const ExtensionId& id) {
  return MoveToSet(id, DISABLED, true);
}

bool ExtensionRegistry::AddTerminated(const ExtensionId& id) {
  return MoveToSet(id, TERMINATED, true);
}

bool ExtensionRegistry::AddBlocklisted(const ExtensionId& id) {
  return MoveToSet(id, BLOCKLISTED, true);
}

bool ExtensionRegistry::AddBlocked(const ExtensionId& id) {
  return MoveToSet(id, BLOCKED, true);
}

bool ExtensionRegistry::AddReady(const ExtensionId& id) {
  std::lock_guard<std::mutex> lock(mutex_);
  auto it = records_.find(id);
  if (it == records_.end() || it->second.state != ENABLED) return false;
  it->second.ready = true;
  return true;
}

bool ExtensionRegistry::RemoveExtension(const ExtensionId& id, UninstallReason) {
  if (id.empty()) return false;
  std::lock_guard<std::mutex> lock(mutex_);
  return records_.erase(id) > 0;
}

bool ExtensionRegistry::HasExtension(const ExtensionId& id, int include_mask) const {
  std::lock_guard<std::mutex> lock(mutex_);
  auto it = records_.find(id);
  if (it == records_.end()) return false;
  return (static_cast<int>(it->second.state) & include_mask) != 0;
}

std::string ExtensionRegistry::GetVersion(const ExtensionId& id) const {
  std::lock_guard<std::mutex> lock(mutex_);
  auto it = records_.find(id);
  return it == records_.end() ? "" : it->second.version;
}

std::vector<ExtensionRegistry::Record> ExtensionRegistry::GenerateInstalledExtensionsSet(
    int include_mask) const {
  std::lock_guard<std::mutex> lock(mutex_);
  std::vector<Record> out;
  out.reserve(records_.size());
  for (const auto& [_, rec] : records_) {
    if ((static_cast<int>(rec.state) & include_mask) != 0) {
      out.push_back(rec);
    }
  }
  return out;
}

void ExtensionRegistry::ClearAll() {
  std::lock_guard<std::mutex> lock(mutex_);
  records_.clear();
}

}  // namespace extensions
