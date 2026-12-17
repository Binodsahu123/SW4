package com.swift.browser.cookieengine

import android.content.Context

/** Thread-safe process singleton shared by browser cookie UI and extension adapters. */
object CookieEngineApi {
    @Volatile
    private var instance: CookieEngine? = null

    fun getInstance(context: Context): CookieEngine {
        return instance ?: synchronized(this) {
            instance ?: CookieEngineImpl(context.applicationContext).also { instance = it }
        }
    }
}
