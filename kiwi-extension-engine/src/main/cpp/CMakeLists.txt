cmake_minimum_required(VERSION 3.22.1)
project(kiwi_extension_core LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

include_directories(BEFORE
    ${CMAKE_CURRENT_SOURCE_DIR}/shims/chromium_compat
)
include_directories(
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${CMAKE_CURRENT_SOURCE_DIR}/upstream
)

add_library(kiwi_extension_core SHARED
    kiwi_extension_core_jni.cpp
    kiwi_installer_core.cpp
    kiwi_api_router.cpp
    upstream/extensions/browser/extension_registry.cc
    upstream/extensions/common/constants.cc
    upstream/extensions/common/error_utils.cc
    upstream/extensions/common/extension_resource.cc
    upstream/extensions/common/extension_set.cc
    upstream/extensions/common/extension_urls.cc
    upstream/extensions/common/hashed_extension_id.cc
    upstream/extensions/common/manifest_constants.cc
    upstream/extensions/common/manifest_handlers/csp_info.cc
    upstream/extensions/common/manifest_handlers/default_locale_handler.cc
    upstream/extensions/common/manifest_handlers/incognito_info.cc
    upstream/extensions/common/manifest_handlers/options_page_info.cc
    upstream/extensions/common/manifest_handlers/sandboxed_page_info.cc
    upstream/extensions/common/manifest_handlers/web_accessible_resources_info.cc
    upstream/extensions/common/switches.cc
    upstream/extensions/common/url_pattern.cc
    upstream/extensions/common/url_pattern_set.cc
    upstream/extensions/common/user_script.cc
)

find_library(log-lib log)
target_link_libraries(kiwi_extension_core ${log-lib})
