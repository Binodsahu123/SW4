package com.swift.browser.extensionengine

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Chrome tts.* adapter backed by Android's real TextToSpeech service.
 * Android does not expose a pause/resume primitive equivalent to Chrome's extension TTS
 * engine, so those methods fail explicitly instead of reporting synthetic success.
 */
class ExtensionTtsAdapter(
    private val permissionManager: PermissionManager,
    private val registry: ExtensionRegistry,
    private val applicationContext: Context? = null,
    private val eventManager: EventManager? = null
) : TextToSpeech.OnInitListener {
    @Volatile private var tts: TextToSpeech? = null
    @Volatile private var isInitialized = false
    @Volatile private var initResult: CompletableDeferred<Boolean>? = null
    private val initLock = Any()
    private val utteranceOwners = ConcurrentHashMap<String, String>()

    private fun validate(sender: ExtensionSender): ParsedExtension =
        ExtensionSenderAccessValidator.validate(
            sender = sender,
            registry = registry,
            permissionManager = permissionManager,
            apiPermission = "tts",
            useSecurityException = true
        )

    private suspend fun awaitTts(context: Context?): TextToSpeech {
        val appContext = context?.applicationContext ?: applicationContext?.applicationContext
            ?: throw IllegalStateException("TTS_ANDROID_CONTEXT_UNAVAILABLE")
        val deferred = synchronized(initLock) {
            if (tts == null) {
                val ready = CompletableDeferred<Boolean>()
                initResult = ready
                tts = TextToSpeech(appContext, this).apply {
                    setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            dispatchTtsEvent(utteranceId, "start")
                        }

                        override fun onDone(utteranceId: String?) {
                            dispatchTtsEvent(utteranceId, "end", removeOwner = true)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            dispatchTtsEvent(utteranceId, "error", errorMessage = "TTS playback error", removeOwner = true)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            dispatchTtsEvent(utteranceId, "error", errorMessage = "TTS playback error ($errorCode)", removeOwner = true)
                        }

                        override fun onStop(utteranceId: String?, interrupted: Boolean) {
                            dispatchTtsEvent(utteranceId, if (interrupted) "interrupted" else "cancelled", removeOwner = true)
                        }
                    })
                }
                ready
            } else {
                initResult ?: CompletableDeferred<Boolean>().also { it.complete(isInitialized) }
            }
        }
        val ready = withTimeout(12_000L) { deferred.await() }
        if (!ready || !isInitialized) {
            throw IllegalStateException("TTS_ENGINE_INITIALIZATION_FAILED")
        }
        return tts ?: throw IllegalStateException("TTS_ENGINE_UNAVAILABLE")
    }

    override fun onInit(status: Int) {
        val ready = status == TextToSpeech.SUCCESS
        isInitialized = ready
        initResult?.complete(ready)
    }

    suspend fun speak(
        sender: ExtensionSender,
        utterance: String,
        options: JSONObject,
        context: Context? = null
    ): JSONObject {
        validate(sender)
        if (utterance.isBlank()) throw IllegalArgumentException("TTS_UTTERANCE_EMPTY")
        val engine = awaitTts(context)

        val rate = options.optDouble("rate", 1.0)
        val pitch = options.optDouble("pitch", 1.0)
        val volume = options.optDouble("volume", 1.0)
        if (!rate.isFinite() || rate !in 0.1..10.0) throw IllegalArgumentException("TTS_INVALID_RATE")
        if (!pitch.isFinite() || pitch !in 0.1..10.0) throw IllegalArgumentException("TTS_INVALID_PITCH")
        if (!volume.isFinite() || volume !in 0.0..1.0) throw IllegalArgumentException("TTS_INVALID_VOLUME")

        val languageTag = options.optString("lang", "").trim()
        if (languageTag.isNotEmpty()) {
            val locale = Locale.forLanguageTag(languageTag)
            if (locale.language.isBlank()) throw IllegalArgumentException("TTS_INVALID_LANGUAGE")
            val languageStatus = engine.setLanguage(locale)
            if (languageStatus == TextToSpeech.LANG_MISSING_DATA || languageStatus == TextToSpeech.LANG_NOT_SUPPORTED) {
                throw IllegalArgumentException("TTS_LANGUAGE_NOT_SUPPORTED: $languageTag")
            }
        }

        val voiceName = options.optString("voiceName", "").trim()
        if (voiceName.isNotEmpty()) {
            val voice = engine.voices?.firstOrNull { it.name == voiceName }
                ?: throw IllegalArgumentException("TTS_VOICE_NOT_FOUND: $voiceName")
            engine.voice = voice
        }

        engine.setSpeechRate(rate.toFloat())
        engine.setPitch(pitch.toFloat())
        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume.toFloat()) }
        val queueMode = if (options.optBoolean("enqueue", false)) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH
        val utteranceId = "swift_ext_tts_${UUID.randomUUID()}"
        utteranceOwners[utteranceId] = sender.extensionId
        val result = engine.speak(utterance, queueMode, params, utteranceId)
        if (result != TextToSpeech.SUCCESS) {
            utteranceOwners.remove(utteranceId)
            throw IllegalStateException("TTS_SPEAK_REQUEST_REJECTED: Android TextToSpeech returned $result")
        }
        // chrome.tts.speak resolves when the utterance is accepted by the TTS engine,
        // not when playback has finished.
        return JSONObject()
    }

    private fun dispatchTtsEvent(
        utteranceId: String?,
        type: String,
        errorMessage: String? = null,
        removeOwner: Boolean = false
    ) {
        val id = utteranceId ?: return
        val extId = if (removeOwner) utteranceOwners.remove(id) else utteranceOwners[id]
        if (extId.isNullOrBlank()) return
        val payload = JSONObject().apply {
            put("type", type)
            put("charIndex", 0)
            if (!errorMessage.isNullOrBlank()) put("errorMessage", errorMessage)
        }
        eventManager?.triggerEventForExtension(extId, "tts.onEvent", payload)
    }

    fun stop(sender: ExtensionSender): JSONObject {
        validate(sender)
        tts?.stop()
        return JSONObject()
    }

    fun pause(sender: ExtensionSender): JSONObject {
        validate(sender)
        throw UnsupportedOperationException("TTS_PAUSE_UNSUPPORTED: Android TextToSpeech has no equivalent pause/resume contract")
    }

    fun resume(sender: ExtensionSender): JSONObject {
        validate(sender)
        throw UnsupportedOperationException("TTS_RESUME_UNSUPPORTED: Android TextToSpeech has no equivalent pause/resume contract")
    }

    fun isSpeaking(sender: ExtensionSender): JSONObject {
        validate(sender)
        return JSONObject().put("speaking", tts?.isSpeaking == true)
    }

    suspend fun getVoices(sender: ExtensionSender, context: Context? = null): JSONArray {
        validate(sender)
        val engine = awaitTts(context)
        val result = JSONArray()
        engine.voices?.forEach { voice ->
            result.put(JSONObject().apply {
                put("voiceName", voice.name)
                put("lang", voice.locale.toLanguageTag())
                put("remote", voice.isNetworkConnectionRequired)
            })
        }
        return result
    }

    fun shutdown() {
        val engine = tts
        tts = null
        isInitialized = false
        engine?.shutdown()
        initResult?.complete(false)
        initResult = null
    }
}
