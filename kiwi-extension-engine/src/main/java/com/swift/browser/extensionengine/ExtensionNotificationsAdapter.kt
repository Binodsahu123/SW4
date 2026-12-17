package com.swift.browser.extensionengine

import android.app.NotificationManager
import android.content.Context
import com.swift.browser.notificationengine.NotificationBrowsingContext
import com.swift.browser.notificationengine.showWebNotificationAndAwait
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class ExtensionNotificationsAdapter(
    private val context: Context? = null,
    private val permissionManager: PermissionManager,
    private val registry: ExtensionRegistry,
    private val eventManager: EventManager
) {
    private val activeNotifications = ConcurrentHashMap<String, JSONObject>() // "extId_notifId"
    private val autoIdGenerator = AtomicInteger(1)

    private fun validate(sender: ExtensionSender): ParsedExtension =
        ExtensionSenderAccessValidator.validate(
            sender = sender,
            registry = registry,
            permissionManager = permissionManager,
            apiPermission = "notifications",
            useSecurityException = true
        )

    companion object {
        fun cleanupExtensionState(adapter: ExtensionNotificationsAdapter, extensionId: String) {
            adapter.clearAllForExtension(extensionId)
        }
    }

    fun clearAllForExtension(extensionId: String) {
        val prefix = "${extensionId.lowercase().trim()}_"
        val keysToRemove = activeNotifications.keys().toList().filter { it.startsWith(prefix) }
        for (k in keysToRemove) {
            val notifId = k.removePrefix(prefix)
            activeNotifications.remove(k)
            context?.let { ctx ->
                try {
                    val manager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    val normalizedExtensionId = extensionId.lowercase().trim()
                    val clickUrl = "chrome-extension://$normalizedExtensionId/$notifId"
                    manager?.cancel("chrome-extension://$normalizedExtensionId|$clickUrl", 0)
                } catch (_: Exception) {}
            }
        }
    }

    suspend fun create(sender: ExtensionSender, notificationId: String?, options: JSONObject, delegate: BrowserDelegate? = null): JSONObject {
        val ext = validate(sender)
        val notifId = notificationId?.takeIf { it.isNotBlank() } ?: "notif_${autoIdGenerator.getAndIncrement()}"
        validateBasicNotificationOptions(options)
        val title = options.optString("title", ext.name)
        val message = options.optString("message", options.optString("body", ""))
        val ctx = context ?: throw IllegalStateException("NOTIFICATIONS_ANDROID_HOST_UNAVAILABLE")
        val clickUrl = "chrome-extension://${ext.id}/$notifId"
        val posted = showWebNotificationAndAwait(
            context = ctx,
            websiteUrl = "chrome-extension://${ext.id}",
            websiteName = ext.name,
            title = title,
            body = message,
            clickUrl = clickUrl,
            contextMode = NotificationBrowsingContext(isPrivate = sender.isPrivate),
            // Extension notifications are governed by the extension permission + Android POST_NOTIFICATIONS,
            // not a website notification permission prompt for chrome-extension:// origins.
            requireWebsitePermission = false
        )
        if (!posted) throw SecurityException("NOTIFICATIONS_SYSTEM_PERMISSION_DENIED")
        activeNotifications["${ext.id}_$notifId"] = JSONObject(options.toString())
        return JSONObject().put("status", "created").put("notificationId", notifId)
    }

    suspend fun update(sender: ExtensionSender, notificationId: String, options: JSONObject): JSONObject {
        val ext = validate(sender)
        val key = "${ext.id}_$notificationId"
        val existing = activeNotifications[key] ?: return JSONObject().put("updated", false)
        validateBasicNotificationOptions(options, allowPartial = true)
        val keys = options.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            existing.put(k, options.get(k))
        }

        val ctx = context ?: throw IllegalStateException("NOTIFICATIONS_ANDROID_HOST_UNAVAILABLE")
        val clickUrl = "chrome-extension://${ext.id}/$notificationId"
        val posted = showWebNotificationAndAwait(
            context = ctx,
            websiteUrl = "chrome-extension://${ext.id}",
            websiteName = ext.name,
            title = existing.optString("title", ext.name),
            body = existing.optString("message", existing.optString("body", "")),
            clickUrl = clickUrl,
            contextMode = NotificationBrowsingContext(isPrivate = sender.isPrivate),
            requireWebsitePermission = false
        )
        if (!posted) throw SecurityException("NOTIFICATIONS_SYSTEM_PERMISSION_DENIED")
        activeNotifications[key] = existing
        return JSONObject().put("updated", true)
    }

    private fun validateBasicNotificationOptions(options: JSONObject, allowPartial: Boolean = false) {
        val type = options.optString("type", "basic")
        if (type != "basic") {
            throw UnsupportedOperationException("NOTIFICATIONS_TYPE_UNSUPPORTED: only the basic notification type is rendered by the Android host")
        }
        val buttons = options.optJSONArray("buttons")
        if (buttons != null && buttons.length() > 0) {
            throw UnsupportedOperationException("NOTIFICATIONS_BUTTONS_UNSUPPORTED: action buttons are not wired to an Android PendingIntent receiver yet")
        }
        if (!allowPartial && options.optString("title", "").isBlank() && options.optString("message", options.optString("body", "")).isBlank()) {
            throw IllegalArgumentException("NOTIFICATIONS_TITLE_OR_MESSAGE_REQUIRED")
        }
    }

    fun clear(sender: ExtensionSender, notificationId: String): JSONObject {
        val ext = validate(sender)
        val key = "${ext.id}_$notificationId"
        val existed = activeNotifications.remove(key) != null

        if (existed) {
            context?.let { ctx ->
                try {
                    val manager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    val clickUrl = "chrome-extension://${ext.id}/$notificationId"
                    manager?.cancel("chrome-extension://${ext.id}|$clickUrl", 0)
                } catch (_: Exception) {}
            }
            eventManager.triggerEvent("notifications.onClosed", JSONObject().apply {
                put("notificationId", notificationId)
                put("byUser", false)
            })
        }

        return JSONObject().put("cleared", existed)
    }

    fun getAll(sender: ExtensionSender): JSONObject {
        val ext = validate(sender)
        val result = JSONObject()
        val prefix = "${ext.id}_"
        for ((k, notif) in activeNotifications) {
            if (k.startsWith(prefix)) {
                val notifId = k.removePrefix(prefix)
                result.put(notifId, notif)
            }
        }
        return result
    }

    fun triggerClick(extensionId: String, notificationId: String, buttonIndex: Int? = null) {
        val ext = registry.getExtension(extensionId) ?: return
        if (!registry.isExtensionEnabled(extensionId)) return

        if (buttonIndex != null) {
            eventManager.triggerEvent("notifications.onButtonClicked", JSONObject().apply {
                put("notificationId", notificationId)
                put("buttonIndex", buttonIndex)
            })
        } else {
            eventManager.triggerEvent("notifications.onClicked", JSONObject().put("notificationId", notificationId))
        }
    }

    fun getPermissionLevel(sender: ExtensionSender): String {
        validate(sender)
        val ctx = context ?: throw IllegalStateException("NOTIFICATIONS_ANDROID_HOST_UNAVAILABLE")
        val manager = androidx.core.app.NotificationManagerCompat.from(ctx)
        return if (manager.areNotificationsEnabled()) "granted" else "denied"
    }
}
