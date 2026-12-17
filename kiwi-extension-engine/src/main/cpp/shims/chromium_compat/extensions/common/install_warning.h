#pragma once
#include <string>

namespace extensions {
struct InstallWarning {
  InstallWarning() = default;
  explicit InstallWarning(std::string message) : message(std::move(message)) {}
  InstallWarning(std::string message, std::string key)
      : message(std::move(message)), key(std::move(key)) {}
  InstallWarning(std::string message, std::string key, std::string specific)
      : message(std::move(message)), key(std::move(key)), specific(std::move(specific)) {}
  std::string message;
  std::string key;
  std::string specific;
  bool operator==(const InstallWarning& o) const {
    return message == o.message && key == o.key && specific == o.specific;
  }
};
}  // namespace extensions
