package com.swift.browser.extensionengine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceWorkerThreeLayerReadyTest {

    @Test
    fun threeLayerGateRequiresAllThreeStates() {
        val worker = ServiceWorkerRegistration(
            extensionId = "ext_a",
            scriptPath = "sw.js",
            state = ServiceWorkerState.REGISTERED,
            isMV3 = true,
            enabled = true,
            workerGenerationId = 1,
            nativeRuntimeReady = false
        )

        // Layer 1 only (registered on disk)
        assertTrue(worker.isRegisteredOnDisk())
        assertFalse(worker.isBrowserStarted())
        assertFalse(worker.isRendererReady())
        assertFalse(worker.isThreeLayerReady())

        // Layer 1 + Layer 2 (browser state RUNNING, native renderer not ready yet)
        worker.state = ServiceWorkerState.RUNNING
        assertTrue(worker.isBrowserStarted())
        assertFalse(worker.isRendererReady())
        assertFalse(worker.isThreeLayerReady())

        // All 3 layers ready
        worker.nativeRuntimeReady = true
        assertTrue(worker.isThreeLayerReady())

        // Disabled extension drops Layer 1
        worker.enabled = false
        assertFalse(worker.isRegisteredOnDisk())
        assertFalse(worker.isThreeLayerReady())
    }
}
