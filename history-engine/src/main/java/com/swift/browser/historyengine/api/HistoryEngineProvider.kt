package com.swift.browser.historyengine.api

import com.swift.browser.historyengine.HistoryDao
import com.swift.browser.historyengine.HistoryEngine
import com.swift.browser.historyengine.HistoryRepository

/** Process-wide owner of the one persistent history repository used by browser and extensions. */
object HistoryEngineProvider {
    @Volatile
    private var instance: HistoryEngine? = null

    /** Initializes the canonical Room-backed history engine. Repeated calls reuse the same instance. */
    fun initialize(historyDao: HistoryDao): HistoryEngine = getEngine(historyDao)

    fun getEngine(historyDao: HistoryDao): HistoryEngine {
        return instance ?: synchronized(this) {
            instance ?: HistoryRepository(historyDao).also { instance = it }
        }
    }

    fun isInitialized(): Boolean = instance != null

    /**
     * Returns only the canonical persistent provider. A temporary in-memory implementation is
     * deliberately forbidden: it can poison the singleton and make extension history appear
     * successful while the browser UI writes to Room. Callers must wait for app initialization.
     */
    val api: HistoryEngine
        get() = instance ?: throw IllegalStateException(
            "HISTORY_ENGINE_NOT_INITIALIZED: BrowserApplication must initialize HistoryEngineProvider with BrowserDatabase.historyDao() before extension APIs are created"
        )
}
