// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright (c) 2011 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#include "error_utils.h"

#include <initializer_list>
#include <string>
#include <string_view>

namespace extensions {

namespace {

std::string FormatErrorMessageInternal(
    std::string_view format,
    std::initializer_list<std::string_view> args) {
  std::string out;
  out.reserve(format.size() + 32);
  auto* args_it = args.begin();
  for (char c : format) {
    if (c == '*' && args_it != args.end()) {
      out.append(*args_it);
      ++args_it;
    } else {
      out.push_back(c);
    }
  }
  return out;
}

std::u16string AsciiOrUtf8ToUtf16(const std::string& utf8) {
  std::u16string out;
  out.reserve(utf8.size());
  for (unsigned char c : utf8) {
    out.push_back(static_cast<char16_t>(c));
  }
  return out;
}

}  // namespace

std::string ErrorUtils::FormatErrorMessage(std::string_view format,
                                           std::string_view s1) {
  return FormatErrorMessageInternal(format, {s1});
}

std::string ErrorUtils::FormatErrorMessage(std::string_view format,
                                           std::string_view s1,
                                           std::string_view s2) {
  return FormatErrorMessageInternal(format, {s1, s2});
}

std::string ErrorUtils::FormatErrorMessage(std::string_view format,
                                           std::string_view s1,
                                           std::string_view s2,
                                           std::string_view s3) {
  return FormatErrorMessageInternal(format, {s1, s2, s3});
}

std::u16string ErrorUtils::FormatErrorMessageUTF16(std::string_view format,
                                                   std::string_view s1) {
  return AsciiOrUtf8ToUtf16(FormatErrorMessageInternal(format, {s1}));
}

std::u16string ErrorUtils::FormatErrorMessageUTF16(std::string_view format,
                                                   std::string_view s1,
                                                   std::string_view s2) {
  return AsciiOrUtf8ToUtf16(FormatErrorMessageInternal(format, {s1, s2}));
}

std::u16string ErrorUtils::FormatErrorMessageUTF16(std::string_view format,
                                                   std::string_view s1,
                                                   std::string_view s2,
                                                   std::string_view s3) {
  return AsciiOrUtf8ToUtf16(FormatErrorMessageInternal(format, {s1, s2, s3}));
}

}  // namespace extensions
