#pragma once
#include "base/values.h"
#include <memory>
#include <string>
#include <vector>

namespace extensions::api::content_scripts {

enum RunAt {
  RUN_AT_NONE = 0,
  RUN_AT_DOCUMENT_IDLE,
  RUN_AT_DOCUMENT_START,
  RUN_AT_DOCUMENT_END,
  RUN_AT_LAST = RUN_AT_DOCUMENT_END
};

enum ExecutionWorld {
  EXECUTION_WORLD_NONE = 0,
  EXECUTION_WORLD_ISOLATED,
  EXECUTION_WORLD_MAIN,
  EXECUTION_WORLD_LAST = EXECUTION_WORLD_MAIN
};

struct ContentScript {
  std::vector<std::string> matches;
  std::unique_ptr<std::vector<std::string>> exclude_matches;
  std::unique_ptr<std::vector<std::string>> css;
  std::unique_ptr<std::vector<std::string>> js;
  std::unique_ptr<bool> all_frames;
  std::unique_ptr<bool> match_about_blank;
  std::unique_ptr<bool> match_origin_as_fallback;
  std::unique_ptr<std::vector<std::string>> include_globs;
  std::unique_ptr<std::vector<std::string>> exclude_globs;
  RunAt run_at = RUN_AT_NONE;
  ExecutionWorld world = EXECUTION_WORLD_NONE;
};

struct ManifestKeys {
  static constexpr const char kContentScripts[] = "content_scripts";
  std::vector<ContentScript> content_scripts;

  static bool ParseFromDictionary(const base::Value::Dict& dict,
                                  ManifestKeys* out,
                                  std::u16string* /*error*/) {
    const base::Value::List* list = dict.FindList(kContentScripts);
    if (!list) return false;
    for (const auto& item : *list) {
      const base::Value::Dict* d = item.GetIfDict();
      if (!d) return false;
      ContentScript cs;
      if (const auto* m = d->FindList("matches")) {
        for (const auto& v : *m) if (v.is_string()) cs.matches.push_back(v.GetString());
      }
      auto read_list = [&](const char* k, std::unique_ptr<std::vector<std::string>>& dst) {
        if (const auto* l = d->FindList(k)) {
          dst = std::make_unique<std::vector<std::string>>();
          for (const auto& v : *l) if (v.is_string()) dst->push_back(v.GetString());
        }
      };
      read_list("exclude_matches", cs.exclude_matches);
      read_list("css", cs.css);
      read_list("js", cs.js);
      read_list("include_globs", cs.include_globs);
      read_list("exclude_globs", cs.exclude_globs);
      if (auto b = d->FindBool("all_frames")) cs.all_frames = std::make_unique<bool>(*b);
      if (auto b = d->FindBool("match_about_blank")) cs.match_about_blank = std::make_unique<bool>(*b);
      if (auto b = d->FindBool("match_origin_as_fallback")) cs.match_origin_as_fallback = std::make_unique<bool>(*b);
      if (const auto* ra = d->FindString("run_at")) {
        if (*ra == "document_start") cs.run_at = RUN_AT_DOCUMENT_START;
        else if (*ra == "document_end") cs.run_at = RUN_AT_DOCUMENT_END;
        else if (*ra == "document_idle") cs.run_at = RUN_AT_DOCUMENT_IDLE;
      }
      if (const auto* w = d->FindString("world")) {
        if (*w == "MAIN") cs.world = EXECUTION_WORLD_MAIN;
        else if (*w == "ISOLATED") cs.world = EXECUTION_WORLD_ISOLATED;
      }
      out->content_scripts.push_back(std::move(cs));
    }
    return true;
  }
};

}  // namespace extensions::api::content_scripts
