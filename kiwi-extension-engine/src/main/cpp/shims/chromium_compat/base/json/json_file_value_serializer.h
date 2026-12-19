#pragma once
#include "base/files/file_path.h"
#include "base/values.h"
#include <memory>
#include <string>

class JSONFileValueDeserializer {
 public:
  explicit JSONFileValueDeserializer(const base::FilePath& path, int options = 0) : path_(path), options_(options) {}
  std::unique_ptr<base::Value> Deserialize(int* error_code, std::string* error_message) {
    if (error_code) *error_code = 0;
    if (error_message) error_message->clear();
    return nullptr;
  }
 private:
  base::FilePath path_;
  int options_;
};
