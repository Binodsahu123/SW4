#pragma once
#include "base/files/file_path.h"
#include <dirent.h>
#include <string>
#include <vector>

namespace base {
class FileEnumerator {
 public:
  enum FileType { FILES = 1 << 0, DIRECTORIES = 1 << 1 };
  FileEnumerator(const FilePath& root_path, bool /*recursive*/, int file_type)
      : root_(root_path), file_type_(file_type) {
    DIR* dir = opendir(root_.value().c_str());
    if (dir) {
      struct dirent* ent;
      while ((ent = readdir(dir)) != nullptr) {
        std::string name(ent->d_name);
        if (name == "." || name == "..") continue;
        bool is_dir = (ent->d_type == DT_DIR);
        if ((is_dir && (file_type_ & DIRECTORIES)) || (!is_dir && (file_type_ & FILES))) {
          entries_.push_back(root_.Append(name));
        }
      }
      closedir(dir);
    }
  }
  FilePath Next() {
    if (idx_ >= entries_.size()) return FilePath();
    return entries_[idx_++];
  }
 private:
  FilePath root_;
  int file_type_;
  std::vector<FilePath> entries_;
  size_t idx_ = 0;
};
}  // namespace base
