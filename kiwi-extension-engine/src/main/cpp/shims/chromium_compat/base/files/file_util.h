#pragma once
#include "base/files/file_path.h"
#include <sys/stat.h>
#include <cstdlib>
#include <fstream>
#include <string>

namespace base {
inline FilePath MakeAbsoluteFilePath(const FilePath& input) {
  char resolved[4096];
  if (realpath(input.value().c_str(), resolved) != nullptr) {
    return FilePath(resolved);
  }
  return input;
}
inline bool PathExists(const FilePath& path) {
  struct stat st;
  return stat(path.value().c_str(), &st) == 0;
}
inline bool DirectoryExists(const FilePath& path) {
  struct stat st;
  return stat(path.value().c_str(), &st) == 0 && S_ISDIR(st.st_mode);
}
inline bool ReadFileToString(const FilePath& path, std::string* contents) {
  if (!contents) return false;
  std::ifstream ifs(path.value(), std::ios::binary);
  if (!ifs) return false;
  contents->assign((std::istreambuf_iterator<char>(ifs)), std::istreambuf_iterator<char>());
  return true;
}
}  // namespace base
