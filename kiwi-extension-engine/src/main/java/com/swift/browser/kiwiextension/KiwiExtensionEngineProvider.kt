package com.swift.browser.kiwiextension

import android.content.Context

object KiwiExtensionEngineProvider {
    @Volatile
    private var instance: KiwiExtensionEngine? = null

    fun getInstance(context: Context): KiwiExtensionEngine {
        return instance ?: synchronized(this) {
            instance ?: KiwiExtensionEngine(context.applicationContext).also { instance = it }
        }
    }
}
