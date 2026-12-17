// Adapted in-place for Android C++17 (Swift Browser Kiwi Engine)
// Copyright (c) 2011 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#ifndef EXTENSIONS_COMMON_ERROR_UTILS_H_
#define EXTENSIONS_COMMON_ERROR_UTILS_H_

#include <string>
#include <string_view>

namespace extensions {

class ErrorUtils {
 public:
  // Creates an error messages from a pattern.
  static std::string FormatErrorMessage(std::string_view format,
                                        std::string_view s1);

  static std::string FormatErrorMessage(std::string_view format,
                                        std::string_view s1,
                                        std::string_view s2);

  static std::string FormatErrorMessage(std::string_view format,
                                        std::string_view s1,
                                        std::string_view s2,
                                        std::string_view s3);

  static std::u16string FormatErrorMessageUTF16(std::string_view format,
                                                std::string_view s1);

  static std::u16string FormatErrorMessageUTF16(std::string_view format,
                                                std::string_view s1,
                                                std::string_view s2);

  static std::u16string FormatErrorMessageUTF16(std::string_view format,
                                                std::string_view s1,
                                                std::string_view s2,
                                                std::string_view s3);
};

}  // namespace extensions

#endif  // EXTENSIONS_COMMON_ERROR_UTILS_H_
