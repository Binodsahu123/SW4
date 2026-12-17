cmake_minimum_required(VERSION 3.22.1)
project(swift_extension_core LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

add_library(swift_extension_core SHARED
    extension_core/kiwi_crx_stream_parser.c
    extension_core/kiwi_url_pattern_matcher.cpp
    extension_core/kiwi_script_injection_engine.cpp
    extension_core/kiwi_dnr_matcher.cpp
    extension_core/kiwi_proxy_pac_engine.cpp
    extension_core/kiwi_alarm_manager.cpp
    extension_core/kiwi_web_request_router.cpp
    extension_core/kiwi_sockets_engine.cpp
    extension_core/kiwi_device_hardware_bridge.cpp
    extension_core/kiwi_app_platform_core.cpp
    extension_core/kiwi_tabs_navigation_core.cpp
    extension_core/kiwi_cookies_browsing_core.cpp
    extension_core/kiwi_extension_ui_prefs_core.cpp
    extension_core/kiwi_vpn_declarative_core.cpp
    extension_core/apis/kiwi_dns_api.cpp
    extension_core/apis/kiwi_sockets_tcp_api.cpp
    extension_core/apis/kiwi_sockets_tcp_server_api.cpp
    extension_core/apis/kiwi_sockets_udp_api.cpp
    extension_core/apis/kiwi_socket_legacy_api.cpp
    extension_core/apis/kiwi_cast_channel_api.cpp
    extension_core/apis/kiwi_networking_api.cpp
    extension_core/apis/kiwi_usb_api.cpp
    extension_core/apis/kiwi_hid_api.cpp
    extension_core/apis/kiwi_serial_api.cpp
    extension_core/apis/kiwi_audio_api.cpp
    extension_core/apis/kiwi_bluetooth_api.cpp
    extension_core/apis/kiwi_printer_scan_webcam_api.cpp
    extension_core/apis/kiwi_app_window_runtime_api.cpp
    extension_core/apis/kiwi_filesystem_handlers_api.cpp
    extension_core/apis/kiwi_platform_misc_api.cpp
    extension_core/apis/kiwi_bookmarks_history_topsites_api.cpp
    extension_core/apis/kiwi_cookies_api.cpp
    extension_core/apis/kiwi_browsing_data_api.cpp
    extension_core/apis/kiwi_downloads_api.cpp
    extension_core/apis/kiwi_tabs_windows_sessions_api.cpp
    extension_core/apis/kiwi_web_navigation_capture_api.cpp
    extension_core/apis/kiwi_action_menus_commands_api.cpp
    extension_core/apis/kiwi_settings_privacy_devtools_api.cpp
    extension_core/apis/kiwi_developer_activity_metrics_api.cpp
    extension_core/apis/kiwi_autofill_passwords_safebrowsing_api.cpp
    extension_core/apis/kiwi_settings_language_overrides_api.cpp
    extension_core/apis/kiwi_automation_webview_store_api.cpp
    extension_core/kiwi_extension_service_core.cpp
    extension_core/kiwi_manifest_handler.cpp
    extension_core/isolated_world_manager.cpp
    extension_core/main_world_executor.cpp
    extension_core/extension_core_jni.cpp
)

target_include_directories(swift_extension_core PRIVATE
    ${CMAKE_CURRENT_LIST_DIR}/extension_core
)

find_library(log-lib log)
target_link_libraries(swift_extension_core ${log-lib})
