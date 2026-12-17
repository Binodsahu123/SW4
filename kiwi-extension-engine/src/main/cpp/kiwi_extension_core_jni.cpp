#include <jni.h>
#include <cstdint>
#include <sstream>
#include <string>
#include <vector>

#include "kiwi_api_router.h"
#include "kiwi_content_scripts.h"
#include "kiwi_extension_registry.h"
#include "kiwi_installer_core.h"
#include "kiwi_manifest_handler.h"
#include "kiwi_ui_action_store.h"
#include "extensions/common/constants.h"
#include "extensions/common/url_pattern.h"
#include "extensions/browser/uninstall_reason.h"

namespace {

std::string JString(JNIEnv* env, jstring value) {
    if (!env || !value) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    std::string out = chars ? chars : "";
    if (chars) env->ReleaseStringUTFChars(value, chars);
    if (env->ExceptionCheck()) env->ExceptionClear();
    return out;
}

jstring ToJString(JNIEnv* env, const std::string& value) {
    if (!env) return nullptr;
    if (value.empty()) {
        jstring empty = env->NewString(nullptr, 0);
        if (env->ExceptionCheck()) env->ExceptionClear();
        return empty;
    }
    return env->NewStringUTF(value.c_str());
}

std::vector<std::string> SplitLines(const std::string& raw) {
    std::vector<std::string> out;
    std::istringstream iss(raw);
    std::string line;
    while (std::getline(iss, line)) {
        if (!line.empty()) out.push_back(line);
    }
    return out;
}

std::vector<std::string> SplitPipe(const std::string& raw) {
    std::vector<std::string> out;
    std::istringstream iss(raw);
    std::string item;
    while (std::getline(iss, item, '|')) {
        if (!item.empty()) out.push_back(item);
    }
    return out;
}

}  // namespace

extern "C" JNIEXPORT jint JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeRegisterEnabled(
    JNIEnv* env, jobject, jstring extId, jstring version, jstring installPath, jint manifestVersion) {
    try {
        return kiwi::extension::KiwiExtensionRegistry::GetInstance().AddEnabled(
            JString(env, extId),
            JString(env, version),
            JString(env, installPath),
            static_cast<int32_t>(manifestVersion));
    } catch (...) {
        return 0;
    }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeDisableExtension(
    JNIEnv* env, jobject, jstring extId) {
    try {
        return kiwi::extension::KiwiExtensionRegistry::GetInstance().AddDisabled(
            JString(env, extId)) ? JNI_TRUE : JNI_FALSE;
    } catch (...) {
        return JNI_FALSE;
    }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeRemoveExtension(
    JNIEnv* env, jobject, jstring extId) {
    try {
        const std::string id = JString(env, extId);
        kiwi::extension::KiwiManifestHandler::GetInstance().UnregisterManifest(id);
        kiwi::extension::KiwiUiActionStore::GetInstance().ClearExtension(id);
        kiwi::extension::KiwiApiRouter::GetInstance().ClearExtension(id);
        kiwi::extension::KiwiContentScripts::GetInstance().UnregisterExtension(id);
        return kiwi::extension::KiwiExtensionRegistry::GetInstance().RemoveExtension(id)
            ? JNI_TRUE : JNI_FALSE;
    } catch (...) {
        return JNI_FALSE;
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeGetRegistryJson(
    JNIEnv* env, jobject, jint includeMask) {
    try {
        return ToJString(env, kiwi::extension::KiwiExtensionRegistry::GetInstance().BuildRegistryJson(
            static_cast<int32_t>(includeMask)));
    } catch (...) {
        return ToJString(env, "[]");
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeRegisterManifest(
    JNIEnv* env, jobject,
    jstring extId, jint manifestVersion, jstring name, jstring version, jstring defaultLocale,
    jint incognitoMode, jstring extensionPagesCsp, jstring sandboxCsp, jstring sandboxPagesJoined,
    jstring optionsPage, jboolean optionsOpenInTab,
    jstring defaultPopup, jstring defaultTitle, jstring iconPath,
    jstring backgroundServiceWorker, jboolean backgroundIsModule,
    jstring backgroundPage, jboolean backgroundPersistent,
    jstring warEntriesEncoded) {
    try {
        kiwi::extension::ManifestMetadata meta;
        meta.extensionId = JString(env, extId);
        meta.manifestVersion = static_cast<int32_t>(manifestVersion);
        meta.name = JString(env, name);
        meta.version = JString(env, version);
        meta.defaultLocale = JString(env, defaultLocale);
        if (incognitoMode == 1) meta.incognitoMode = kiwi::extension::IncognitoMode::SPLIT;
        else if (incognitoMode == 2) meta.incognitoMode = kiwi::extension::IncognitoMode::NOT_ALLOWED;
        else meta.incognitoMode = kiwi::extension::IncognitoMode::SPANNING;

        meta.extensionPagesCsp = JString(env, extensionPagesCsp);
        meta.sandboxCsp = JString(env, sandboxCsp);
        meta.sandboxPages = SplitLines(JString(env, sandboxPagesJoined));
        meta.optionsPage = JString(env, optionsPage);
        meta.optionsOpenInTab = (optionsOpenInTab == JNI_TRUE);
        meta.defaultPopup = JString(env, defaultPopup);
        meta.defaultTitle = JString(env, defaultTitle);
        meta.backgroundServiceWorker = JString(env, backgroundServiceWorker);
        meta.backgroundIsModule = (backgroundIsModule == JNI_TRUE);
        meta.backgroundPage = JString(env, backgroundPage);
        meta.backgroundPersistent = (backgroundPersistent == JNI_TRUE);

        for (const auto& line : SplitLines(JString(env, warEntriesEncoded))) {
            std::vector<std::string> cols;
            std::istringstream rowStream(line);
            std::string col;
            while (std::getline(rowStream, col, '\t')) {
                cols.push_back(col);
            }
            if (cols.empty()) continue;
            kiwi::extension::WebAccessibleResourceEntry entry;
            entry.resources = SplitPipe(cols[0]);
            if (cols.size() > 1) entry.matches = SplitPipe(cols[1]);
            if (cols.size() > 2) entry.extensionIds = SplitPipe(cols[2]);
            if (cols.size() > 3) entry.allowAllExtensions = (cols[3] == "1");
            if (cols.size() > 4) entry.useDynamicUrl = (cols[4] == "1");
            if (!entry.resources.empty()) {
                meta.webAccessibleResources.push_back(std::move(entry));
            }
        }

        kiwi::extension::KiwiManifestHandler::GetInstance().RegisterManifest(meta);
        kiwi::extension::KiwiUiActionStore::GetInstance().SetActionDefaults(
            meta.extensionId, meta.defaultTitle, meta.defaultPopup, JString(env, iconPath));
    } catch (...) {
    }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeIsResourceWebAccessible(
    JNIEnv* env, jobject, jstring extId, jstring relativePath, jstring initiatorUrl) {
    try {
        return kiwi::extension::KiwiManifestHandler::GetInstance().IsResourceWebAccessible(
            JString(env, extId), JString(env, relativePath), JString(env, initiatorUrl))
            ? JNI_TRUE : JNI_FALSE;
    } catch (...) {
        return JNI_FALSE;
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeGetResourceCsp(
    JNIEnv* env, jobject, jstring extId, jstring relativePath) {
    try {
        return ToJString(env, kiwi::extension::KiwiManifestHandler::GetInstance().GetResourceCsp(
            JString(env, extId), JString(env, relativePath)));
    } catch (...) {
        return ToJString(env, kiwi::extension::KiwiManifestHandler::DefaultExtensionPagesCsp());
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeSetActionBadgeText(
    JNIEnv* env, jobject, jstring extId, jstring text) {
    try {
        kiwi::extension::KiwiUiActionStore::GetInstance().SetBadgeText(
            JString(env, extId), JString(env, text));
    } catch (...) {
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeGetActionStateJson(
    JNIEnv* env, jobject, jstring extId) {
    try {
        return ToJString(env, kiwi::extension::KiwiUiActionStore::GetInstance().GetActionStateJson(
            JString(env, extId)));
    } catch (...) {
        return ToJString(env, "{}");
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeSetGrantedPermissions(
    JNIEnv* env, jobject, jstring extId, jstring permissionsJoined) {
    try {
        std::unordered_set<std::string> perms;
        for (const auto& p : SplitLines(JString(env, permissionsJoined))) {
            perms.insert(p);
        }
        kiwi::extension::KiwiApiRouter::GetInstance().SetGrantedPermissions(JString(env, extId), perms);
    } catch (...) {
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeResolveApiRouteJson(
    JNIEnv* env, jobject, jstring extId, jstring apiName) {
    try {
        return ToJString(env, kiwi::extension::KiwiApiRouter::GetInstance().ResolveApiRouteJson(
            JString(env, extId), JString(env, apiName)));
    } catch (...) {
        return ToJString(env, "{\"allowed\":false,\"target\":\"core_native\",\"reason\":\"JNI_ERROR\"}");
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeRegisterContentScripts(
    JNIEnv* env, jobject, jstring extId, jstring rulesEncoded) {
    try {
        const std::string id = JString(env, extId);
        std::vector<kiwi::extension::ContentScriptRule> rules;
        // Format per line: scriptId \t runAt \t world \t matches_pipe \t exclude_pipe \t js_pipe \t css_pipe
        for (const auto& line : SplitLines(JString(env, rulesEncoded))) {
            std::vector<std::string> cols;
            std::istringstream row(line);
            std::string col;
            while (std::getline(row, col, '\t')) cols.push_back(col);
            if (cols.size() < 4) continue;
            kiwi::extension::ContentScriptRule rule;
            rule.extensionId = id;
            rule.scriptId = cols[0];
            rule.runAt = cols[1].empty() ? "document_idle" : cols[1];
            rule.world = cols[2].empty() ? "ISOLATED" : cols[2];
            rule.matches = SplitPipe(cols[3]);
            if (cols.size() > 4) rule.excludeMatches = SplitPipe(cols[4]);
            if (cols.size() > 5) rule.jsFiles = SplitPipe(cols[5]);
            if (cols.size() > 6) rule.cssFiles = SplitPipe(cols[6]);
            if (!rule.matches.empty()) rules.push_back(std::move(rule));
        }
        kiwi::extension::KiwiContentScripts::GetInstance().RegisterRules(id, rules);
    } catch (...) {
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeMatchContentScriptsJson(
    JNIEnv* env, jobject, jstring url, jstring runAt) {
    try {
        return ToJString(env, kiwi::extension::KiwiContentScripts::GetInstance().MatchScriptsJson(
            JString(env, url), JString(env, runAt)));
    } catch (...) {
        return ToJString(env, "[]");
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeGetUpstreamConstantsJson(
    JNIEnv* env, jobject) {
    try {
        std::ostringstream oss;
        oss << "{\"extensionScheme\":\"" << extensions::kExtensionScheme << "\""
            << ",\"manifestFilename\":\"" << extensions::kManifestFilename << "\""
            << ",\"localeFolder\":\"" << extensions::kLocaleFolder << "\""
            << ",\"messagesFilename\":\"" << extensions::kMessagesFilename << "\""
            << ",\"indexedRulesetDirectory\":\"" << extensions::kIndexedRulesetDirectory << "\""
            << ",\"installDirectoryName\":\"" << extensions::kInstallDirectoryName << "\""
            << ",\"uninstallReasonUser\":" << extensions::UNINSTALL_REASON_USER_INITIATED
            << "}";
        return ToJString(env, oss.str());
    } catch (...) {
        return ToJString(env, "{}");
    }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeMatchesUpstreamUrlPattern(
    JNIEnv* env, jobject, jstring pattern, jstring url) {
    try {
        URLPattern pat(URLPattern::SCHEME_ALL);
        if (pat.Parse(JString(env, pattern)) != URLPattern::ParseResult::kSuccess) {
            return JNI_FALSE;
        }
        return pat.MatchesURL(JString(env, url)) ? JNI_TRUE : JNI_FALSE;
    } catch (...) {
        return JNI_FALSE;
    }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeIsExtensionDownload(
    JNIEnv* env, jobject, jstring url, jstring mimeType, jstring contentDisposition) {
    try {
        return kiwi::extension::KiwiInstallerCore::IsExtensionDownload(
            JString(env, url), JString(env, mimeType), JString(env, contentDisposition))
            ? JNI_TRUE : JNI_FALSE;
    } catch (...) {
        return JNI_FALSE;
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeBuildWebstoreCrxUrl(
    JNIEnv* env, jobject, jstring extensionId, jstring prodVersion) {
    try {
        return ToJString(env, kiwi::extension::KiwiInstallerCore::BuildWebstoreCrxUrl(
            JString(env, extensionId), JString(env, prodVersion)));
    } catch (...) {
        return ToJString(env, "");
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeInspectCrxHeaderJson(
    JNIEnv* env, jobject, jbyteArray packageBytes) {
    if (!packageBytes) return ToJString(env, "{\"valid\":false,\"error\":\"null bytes\"}");
    try {
        const jsize len = env->GetArrayLength(packageBytes);
        std::vector<uint8_t> buf(static_cast<size_t>(len));
        env->GetByteArrayRegion(packageBytes, 0, len, reinterpret_cast<jbyte*>(buf.data()));
        return ToJString(env, kiwi::extension::KiwiInstallerCore::InspectCrxHeaderJson(buf.data(), buf.size()));
    } catch (...) {
        return ToJString(env, "{\"valid\":false,\"error\":\"jni error\"}");
    }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeIsSafeArchiveEntryPath(
    JNIEnv* env, jobject, jstring entryName) {
    try {
        return kiwi::extension::KiwiInstallerCore::IsSafeArchiveEntryPath(JString(env, entryName))
            ? JNI_TRUE : JNI_FALSE;
    } catch (...) {
        return JNI_FALSE;
    }
}

jint JNI_OnLoad(JavaVM*, void*) {
    return JNI_VERSION_1_6;
}
