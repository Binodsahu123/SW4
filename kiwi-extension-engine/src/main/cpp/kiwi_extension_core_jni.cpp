#include <jni.h>
#include <string>
#include <unordered_set>
#include <vector>

#include "kiwi_api_router.h"
#include "kiwi_installer_core.h"
#include "extensions/common/url_pattern.h"
#include "url/gurl.h"

namespace {
std::string JStringToStdString(JNIEnv* env, jstring jstr) {
  if (!jstr) return "";
  const char* utf = env->GetStringUTFChars(jstr, nullptr);
  if (!utf) return "";
  std::string out(utf);
  env->ReleaseStringUTFChars(jstr, utf);
  return out;
}
}  // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeParseCrxHeader(
    JNIEnv* env, jobject /*thiz*/, jbyteArray jbytes) {
  if (!jbytes) return env->NewStringUTF("ERR|Null CRX bytes");
  jsize len = env->GetArrayLength(jbytes);
  std::vector<uint8_t> bytes(static_cast<size_t>(len));
  if (len > 0) {
    env->GetByteArrayRegion(jbytes, 0, len, reinterpret_cast<jbyte*>(bytes.data()));
  }
  auto res = kiwi_installer::ParseCrxHeader(bytes);
  if (!res.valid) {
    return env->NewStringUTF(("ERR|" + res.error).c_str());
  }
  std::string out = "OK|" + std::to_string(res.version) + "|" +
                    std::to_string(res.zip_offset) + "|" + res.extension_id;
  return env->NewStringUTF(out.c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeIsExtensionDownload(
    JNIEnv* env, jobject /*thiz*/, jstring jurl, jstring jmime, jstring jcd) {
  return kiwi_installer::IsExtensionDownload(
      JStringToStdString(env, jurl),
      JStringToStdString(env, jmime),
      JStringToStdString(env, jcd)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeBuildWebstoreCrxUrl(
    JNIEnv* env, jobject /*thiz*/, jstring jid, jstring jver) {
  std::string url = kiwi_installer::BuildWebstoreCrxUrl(
      JStringToStdString(env, jid),
      JStringToStdString(env, jver));
  return env->NewStringUTF(url.c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeIsSafeArchiveEntryPath(
    JNIEnv* env, jobject /*thiz*/, jstring jpath) {
  return kiwi_installer::IsSafeArchiveEntryPath(JStringToStdString(env, jpath))
      ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeMatchUrlPattern(
    JNIEnv* env, jobject /*thiz*/, jstring jpattern, jstring jurl) {
  std::string pat_str = JStringToStdString(env, jpattern);
  std::string url_str = JStringToStdString(env, jurl);
  extensions::URLPattern pattern(extensions::URLPattern::SCHEME_ALL);
  if (pattern.Parse(pat_str) != extensions::URLPattern::ParseResult::kSuccess) {
    return JNI_FALSE;
  }
  return pattern.MatchesURL(GURL(url_str)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_swift_browser_kiwiextension_KiwiNativeCoreBridge_nativeIsApiCallPermitted(
    JNIEnv* env, jobject /*thiz*/, jstring jid, jobjectArray jperms, jstring japi) {
  std::string ext_id = JStringToStdString(env, jid);
  std::string api_name = JStringToStdString(env, japi);
  std::unordered_set<std::string> perms;
  if (jperms) {
    jsize n = env->GetArrayLength(jperms);
    for (jsize i = 0; i < n; ++i) {
      auto item = static_cast<jstring>(env->GetObjectArrayElement(jperms, i));
      if (item) {
        perms.insert(JStringToStdString(env, item));
        env->DeleteLocalRef(item);
      }
    }
  }
  return kiwi_api::IsApiCallPermitted(ext_id, perms, api_name) ? JNI_TRUE : JNI_FALSE;
}

}  // extern "C"
