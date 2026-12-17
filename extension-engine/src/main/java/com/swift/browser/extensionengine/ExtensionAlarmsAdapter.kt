package com.swift.browser.extensionengine

import android.os.Handler
import android.os.Looper
import com.swift.browser.extensionengine.nativecore.NativeExtensionCoreBridge
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToLong

data class ExtensionAlarm(
    val name: String,
    val scheduledTime: Long,
    val periodInMinutes: Double?
)

/**
 * Kiwi Browser (`extensions/browser/api/alarms/`) parity adapter backed by
 * C++ `KiwiAlarmManager` (`libswift_extension_core.so`) with JVM-safe fallback.
 */
class ExtensionAlarmsAdapter(
    private val permissionManager: PermissionManager,
    private val registry: ExtensionRegistry,
    private val eventManager: EventManager
) {
    companion object {
        private const val MS_PER_MINUTE = 60_000.0
        private const val DEV_DELAY_MIN_MINUTES = 0.016667
        private const val RELEASE_DELAY_MIN_MINUTES = 1.0
        private const val ERR_BOTH_TIME = "Cannot set both when and delayInMinutes."
        private const val ERR_NO_TIME = "Must set at least one of when, delayInMinutes, or periodInMinutes."
    }

    var serviceWorkerEventDispatcher: ServiceWorkerEventDispatcher? = null
    private val alarmsMap = ConcurrentHashMap<String, ExtensionAlarm>() // "$extId\u0000$alarmName"
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    @Volatile
    private var scheduledPollRunnable: Runnable? = null

    private fun validate(sender: ExtensionSender): ParsedExtension =
        ExtensionSenderAccessValidator.validate(
            sender = sender,
            registry = registry,
            permissionManager = permissionManager,
            apiPermission = "alarms",
            useSecurityException = true
        )

    private fun alarmKey(extensionId: String, name: String): String = "$extensionId\u0000$name"

    fun create(sender: ExtensionSender, name: String, alarmInfo: JSONObject): Any? {
        val ext = validate(sender)
        val alarmName = name // Kiwi uses "" (kDefaultAlarmName) when omitted
        val hasWhen = alarmInfo.has("when") && !alarmInfo.isNull("when")
        val hasDelay = alarmInfo.has("delayInMinutes") && !alarmInfo.isNull("delayInMinutes")
        val hasPeriod = alarmInfo.has("periodInMinutes") && !alarmInfo.isNull("periodInMinutes")

        if (hasWhen && hasDelay) {
            throw IllegalArgumentException(ERR_BOTH_TIME)
        }
        if (!hasWhen && !hasDelay && !hasPeriod) {
            throw IllegalArgumentException(ERR_NO_TIME)
        }

        val whenMs = if (hasWhen) alarmInfo.optDouble("when", 0.0) else 0.0
        val delayMin = if (hasDelay) alarmInfo.optDouble("delayInMinutes", 0.0) else 0.0
        val periodMin = if (hasPeriod) alarmInfo.optDouble("periodInMinutes", 0.0) else 0.0
        val isUnpacked = ext.installPath.isNotBlank()
        val nowMs = System.currentTimeMillis().toDouble()

        val nativeRes = NativeExtensionCoreBridge.alarmCreate(
            extensionId = ext.id,
            name = alarmName,
            hasWhen = hasWhen,
            whenMs = whenMs,
            hasDelay = hasDelay,
            delayMinutes = delayMin,
            hasPeriod = hasPeriod,
            periodMinutes = periodMin,
            isUnpacked = isUnpacked,
            nowMs = nowMs
        )

        if (nativeRes != null) {
            if (!nativeRes.optBoolean("ok", false)) {
                throw IllegalArgumentException(nativeRes.optString("error", "Invalid alarm parameters"))
            }
            val alarmJson = nativeRes.optJSONObject("alarm")
            if (alarmJson != null) {
                val periodVal = if (alarmJson.has("periodInMinutes")) alarmJson.optDouble("periodInMinutes") else null
                alarmsMap[alarmKey(ext.id, alarmName)] = ExtensionAlarm(
                    name = alarmName,
                    scheduledTime = alarmJson.optLong("scheduledTime", System.currentTimeMillis()),
                    periodInMinutes = periodVal
                )
            }
            scheduleNextPoll()
            return null
        }

        // Pure-JVM fallback matching Kiwi AlarmManager::Alarm
        val scheduledTime: Long = if (hasWhen) {
            whenMs.roundToLong()
        } else {
            val effectiveDelay = if (hasDelay) delayMin else periodMin
            (nowMs + effectiveDelay * MS_PER_MINUTE).roundToLong()
        }
        val period = if (hasPeriod) periodMin else null
        alarmsMap[alarmKey(ext.id, alarmName)] = ExtensionAlarm(
            name = alarmName,
            scheduledTime = scheduledTime,
            periodInMinutes = period
        )
        scheduleNextPoll()
        return null
    }

    fun get(sender: ExtensionSender, name: String): JSONObject? {
        val ext = validate(sender)
        NativeExtensionCoreBridge.alarmGet(ext.id, name)?.let { return it }
        val alarm = alarmsMap[alarmKey(ext.id, name)] ?: return null
        return JSONObject().apply {
            put("name", alarm.name)
            put("scheduledTime", alarm.scheduledTime)
            alarm.periodInMinutes?.let { put("periodInMinutes", it) }
        }
    }

    fun getAll(sender: ExtensionSender): JSONArray {
        val ext = validate(sender)
        NativeExtensionCoreBridge.alarmGetAll(ext.id)?.let { return it }
        val result = JSONArray()
        val prefix = "${ext.id}\u0000"
        for ((k, alarm) in alarmsMap) {
            if (k.startsWith(prefix)) {
                result.put(JSONObject().apply {
                    put("name", alarm.name)
                    put("scheduledTime", alarm.scheduledTime)
                    alarm.periodInMinutes?.let { put("periodInMinutes", it) }
                })
            }
        }
        return result
    }

    fun clear(sender: ExtensionSender, name: String): Boolean {
        val ext = validate(sender)
        val nativeRemoved = NativeExtensionCoreBridge.alarmClear(ext.id, name)
        val mapRemoved = alarmsMap.remove(alarmKey(ext.id, name)) != null
        scheduleNextPoll()
        return nativeRemoved ?: mapRemoved
    }

    fun clearAll(sender: ExtensionSender): Boolean {
        val ext = validate(sender)
        NativeExtensionCoreBridge.alarmClearAll(ext.id)
        val prefix = "${ext.id}\u0000"
        val keys = alarmsMap.keys().toList().filter { it.startsWith(prefix) }
        for (k in keys) {
            alarmsMap.remove(k)
        }
        scheduleNextPoll()
        return true
    }

    fun onExtensionUninstalled(extensionId: String) {
        NativeExtensionCoreBridge.alarmClearAll(extensionId)
        val prefix = "${extensionId}\u0000"
        val keys = alarmsMap.keys().toList().filter { it.startsWith(prefix) }
        for (k in keys) {
            alarmsMap.remove(k)
        }
        scheduleNextPoll()
    }

    private fun scheduleNextPoll() {
        val nowMs = System.currentTimeMillis().toDouble()
        val nativeDelay = NativeExtensionCoreBridge.alarmNextPollDelayMs(nowMs)
        val delayMs: Long = if (nativeDelay != null) {
            nativeDelay
        } else {
            val soonest = alarmsMap.values.minOfOrNull { it.scheduledTime } ?: return
            max(0L, soonest - System.currentTimeMillis())
        }
        if (delayMs < 0L) return

        runCatching {
            scheduledPollRunnable?.let { mainHandler.removeCallbacks(it) }
            val pollRunnable = Runnable { pollDueAlarms() }
            scheduledPollRunnable = pollRunnable
            mainHandler.postDelayed(pollRunnable, delayMs)
        }
    }

    private fun pollDueAlarms() {
        val nowMs = System.currentTimeMillis().toDouble()
        val nativeDue = NativeExtensionCoreBridge.alarmPollDue(nowMs)
        if (nativeDue != null) {
            for (i in 0 until nativeDue.length()) {
                val entry = nativeDue.optJSONObject(i) ?: continue
                val extId = entry.optString("extensionId", "")
                val alarmJson = entry.optJSONObject("alarm") ?: continue
                if (extId.isNotBlank() && registry.isExtensionEnabled(extId)) {
                    eventManager.triggerEventForExtension(extId, "alarms.onAlarm", alarmJson)
                }
            }
            scheduleNextPoll()
            return
        }

        // Fallback poll
        val nowLong = nowMs.toLong()
        val iterator = alarmsMap.entries.iterator()
        while (iterator.hasNext()) {
            val (key, alarm) = iterator.next()
            if (alarm.scheduledTime <= nowLong + 1000L) {
                val extId = key.substringBefore('\u0000')
                if (registry.isExtensionEnabled(extId)) {
                    val payload = JSONObject().apply {
                        put("name", alarm.name)
                        put("scheduledTime", alarm.scheduledTime)
                        alarm.periodInMinutes?.let { put("periodInMinutes", it) }
                    }
                    eventManager.triggerEventForExtension(extId, "alarms.onAlarm", payload)
                }
                val period = alarm.periodInMinutes
                if (period != null && period > 0.0) {
                    val periodMs = (period * MS_PER_MINUTE).roundToLong()
                    val transpired = if (nowLong > alarm.scheduledTime && periodMs > 0L) {
                        (nowLong - alarm.scheduledTime) / periodMs
                    } else 0L
                    alarmsMap[key] = alarm.copy(scheduledTime = alarm.scheduledTime + periodMs * (transpired + 1L))
                } else {
                    iterator.remove()
                }
            }
        }
        scheduleNextPoll()
    }
}
