cmake_minimum_required(VERSION 3.22.1)
project(kiwi_extension_core LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

add_library(kiwi_extension_core SHARED
    kiwi_manifest_handler.cpp
    kiwi_extension_registry.cpp
    kiwi_ui_action_store.cpp
    kiwi_api_router.cpp
    kiwi_content_scripts.cpp
    kiwi_installer_core.cpp
    ../../../upstream/kiwi-src-next/extensions/common/constants.cc
    ../../../upstream/kiwi-src-next/extensions/common/error_utils.cc
    ../../../upstream/kiwi-src-next/extensions/common/extension_urls.cc
    ../../../upstream/kiwi-src-next/extensions/common/csp_validator.cc
    ../../../upstream/kiwi-src-next/extensions/common/url_pattern.cc
    ../../../upstream/kiwi-src-next/extensions/common/url_pattern_set.cc
    ../../../upstream/kiwi-src-next/extensions/common/manifest_constants.cc
    ../../../upstream/kiwi-src-next/extensions/common/user_script.cc
    ../../../upstream/kiwi-src-next/extensions/common/manifest_handlers/incognito_info.cc
    ../../../upstream/kiwi-src-next/extensions/common/manifest_handlers/default_locale_handler.cc
    ../../../upstream/kiwi-src-next/extensions/common/manifest_handlers/options_page_info.cc
    ../../../upstream/kiwi-src-next/extensions/common/manifest_handlers/background_info.cc
    ../../../upstream/kiwi-src-next/extensions/common/manifest_handlers/web_accessible_resources_info.cc
    ../../../upstream/kiwi-src-next/extensions/common/manifest_handlers/csp_info.cc
    ../../../upstream/kiwi-src-next/extensions/common/manifest_handlers/content_scripts_handler.cc
    ../../../upstream/kiwi-src-next/extensions/common/manifest_handlers/extension_action_handler.cc
    ../../../upstream/kiwi-src-next/extensions/common/manifest_handlers/externally_connectable.cc
    ../../../upstream/kiwi-src-next/extensions/common/view_type_util.cc
    ../../../upstream/kiwi-src-next/extensions/common/install_warning.cc
    ../../../upstream/kiwi-src-next/extensions/browser/extension_registry.cc
    kiwi_extension_core_jni.cpp
)

target_include_directories(kiwi_extension_core PRIVATE
    ${CMAKE_CURRENT_LIST_DIR}
    ${CMAKE_CURRENT_LIST_DIR}/chromium_shims
    ${CMAKE_CURRENT_LIST_DIR}/../../../upstream/kiwi-src-next
)

target_compile_options(kiwi_extension_core PRIVATE
    -include "${CMAKE_CURRENT_LIST_DIR}/chromium_shims/build/build_config.h"
)

find_library(log-lib log)
target_link_libraries(kiwi_extension_core ${log-lib})
