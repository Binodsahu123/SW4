#pragma once
#include "base/strings/string_piece.h"
#include <string>
namespace base {
class CommandLine {
 public:
  static CommandLine* ForCurrentProcess() {
    static CommandLine instance;
    return &instance;
  }
  bool HasSwitch(StringPiece /*switch_string*/) const { return false; }
  std::string GetSwitchValueASCII(StringPiece /*switch_string*/) const { return ""; }
};
}  // namespace base
