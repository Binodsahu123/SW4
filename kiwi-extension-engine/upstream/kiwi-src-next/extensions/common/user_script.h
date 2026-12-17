// Copyright 2013 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#ifndef EXTENSIONS_COMMON_USER_SCRIPT_H_
#define EXTENSIONS_COMMON_USER_SCRIPT_H_

#include <cstdint>
#include <memory>
#include <string>
#include <string_view>
#include <vector>

#include "extensions/common/url_pattern.h"
#include "extensions/common/url_pattern_set.h"

namespace extensions {

// Adapted in-place for Android C++17 (mojom/base/GURL dependencies removed).
class UserScript {
 public:
  enum class RunLocation {
    kUndefined = 0,
    kDocumentStart = 1,
    kDocumentEnd = 2,
    kDocumentIdle = 3,
  };

  enum class ExecutionWorld {
    kIsolated = 0,
    kMain = 1,
    kUserScript = 2,
  };

  static const char kFileExtension[];
  static const char kGeneratedIDPrefix;

  static std::string GenerateUserScriptID();
  static bool IsURLUserScript(std::string_view url, std::string_view mime_type);
  static int ValidUserScriptSchemes(bool can_execute_script_everywhere = false);
  static bool IsIDGenerated(std::string_view id);

  class File {
   public:
    File(const std::string& extension_root,
         const std::string& relative_path,
         const std::string& url);
    File();
    File(const File& other);
    ~File();

    const std::string& extension_root() const { return extension_root_; }
    const std::string& relative_path() const { return relative_path_; }
    const std::string& url() const { return url_; }
    void set_url(const std::string& url) { url_ = url; }

    std::string_view GetContent() const {
      return external_content_.empty() ? content_ : external_content_;
    }
    void set_external_content(std::string_view content) {
      external_content_ = std::string(content);
    }
    void set_content(std::string_view content) {
      content_ = std::string(content);
    }

   private:
    std::string extension_root_;
    std::string relative_path_;
    std::string url_;
    std::string content_;
    std::string external_content_;
  };

  using FileList = std::vector<std::unique_ptr<File>>;

  UserScript();
  ~UserScript();

  const std::string& id() const { return id_; }
  void set_id(const std::string& id) { id_ = id; }

  const std::string& extension_id() const { return extension_id_; }
  void set_extension_id(const std::string& id) { extension_id_ = id; }

  RunLocation run_location() const { return run_location_; }
  void set_run_location(RunLocation location) { run_location_ = location; }

  ExecutionWorld execution_world() const { return execution_world_; }
  void set_execution_world(ExecutionWorld world) { execution_world_ = world; }

  bool match_all_frames() const { return match_all_frames_; }
  void set_match_all_frames(bool val) { match_all_frames_ = val; }

  const URLPatternSet& url_patterns() const { return url_patterns_; }
  void add_url_pattern(const URLPattern& pattern) { url_patterns_.AddPattern(pattern); }

  const URLPatternSet& exclude_url_patterns() const { return exclude_url_patterns_; }
  void add_exclude_url_pattern(const URLPattern& pattern) {
    exclude_url_patterns_.AddPattern(pattern);
  }

  FileList& js_scripts() { return js_scripts_; }
  const FileList& js_scripts() const { return js_scripts_; }
  FileList& css_scripts() { return css_scripts_; }
  const FileList& css_scripts() const { return css_scripts_; }

  bool MatchesURL(std::string_view url) const;

 private:
  std::string id_;
  std::string extension_id_;
  RunLocation run_location_ = RunLocation::kDocumentIdle;
  ExecutionWorld execution_world_ = ExecutionWorld::kIsolated;
  bool match_all_frames_ = false;
  URLPatternSet url_patterns_;
  URLPatternSet exclude_url_patterns_;
  FileList js_scripts_;
  FileList css_scripts_;
};

}  // namespace extensions

#endif  // EXTENSIONS_COMMON_USER_SCRIPT_H_
