package com.swift.browser.extensionengine

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Chrome exposes tab group IDs as integers. TabEngine stores UUIDs. Keep a
 * collision-free mapping for the lifetime of the browser process instead of
 * leaking String.hashCode() values to extensions.
 */
object TabGroupIdMapper {
    private const val NO_GROUP_ID = -1
    private val uuidToPublicId = ConcurrentHashMap<String, Int>()
    private val publicIdToUuid = ConcurrentHashMap<Int, String>()
    private val nextId = AtomicInteger(1)

    fun getIntId(groupUuid: String?): Int {
        if (groupUuid.isNullOrBlank()) return NO_GROUP_ID
        return uuidToPublicId.computeIfAbsent(groupUuid) {
            var candidate = nextId.getAndIncrement()
            while (candidate == NO_GROUP_ID || publicIdToUuid.putIfAbsent(candidate, groupUuid) != null) {
                candidate = nextId.getAndIncrement()
            }
            candidate
        }
    }

    fun getUuid(publicId: Int): String? = if (publicId == NO_GROUP_ID) null else publicIdToUuid[publicId]

    fun resolve(input: Any?): String? = when (input) {
        null -> null
        is Number -> getUuid(input.toInt())
        else -> {
            val value = input.toString()
            val numeric = value.toIntOrNull()
            if (numeric != null) getUuid(numeric)
            else value.takeIf { it.isNotBlank() }
        }
    }

}
