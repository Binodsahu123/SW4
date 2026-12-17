package com.swift.browser.extensionengine

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CrashAndDnrResilienceTest {

    @Test
    fun rustDnrAcceleratorNeverDereferencesDestroyedHandleUnderConcurrentRebuildAndTeardown() {
        val nextHandle = AtomicLong(1L)
        val liveHandles = ConcurrentHashMap.newKeySet<Long>()
        val useAfterFreeViolations = AtomicInteger(0)
        val successfulChecks = AtomicInteger(0)

        val accelerator = ExtensionRustDnrAccelerator(
            isNativeBridgeLoaded = { true },
            createEngine = {
                val h = nextHandle.getAndIncrement()
                liveHandles.add(h)
                h
            },
            checkRequest = { handle, _, _, _, _ ->
                if (!liveHandles.contains(handle)) {
                    useAfterFreeViolations.incrementAndGet()
                }
                // Simulate brief native Rust FFI traversal time
                Thread.yield()
                if (!liveHandles.contains(handle)) {
                    useAfterFreeViolations.incrementAndGet()
                }
                successfulChecks.incrementAndGet()
                arrayOf("1")
            },
            destroyEngine = { handle ->
                liveHandles.remove(handle)
            },
            isUnderSevereMemoryPressure = { false }
        )

        val rule = DnrRule(
            id = 1,
            priority = 1,
            action = DnrAction(type = "block"),
            condition = DnrCondition(urlFilter = "||doubleclick.net^")
        )
        val snapshot = DnrRuleSnapshot(
            extensionId = "pie_adblock_test_id",
            compiledRules = listOf(
                CompiledDnrRule(
                    rule = rule,
                    source = DnrRuleSource.STATIC,
                    extensionId = "pie_adblock_test_id",
                    isRustOffloadableBlock = true
                )
            )
        )

        val currentGen = AtomicLong(1L)
        accelerator.rebuildAsync(listOf(snapshot), 1L)
        Thread.sleep(60)

        val stop = AtomicBoolean(false)
        val readerCount = 6
        val readersDone = CountDownLatch(readerCount)
        val pool = Executors.newFixedThreadPool(readerCount)

        for (i in 0 until readerCount) {
            pool.execute {
                try {
                    while (!stop.get()) {
                        val gen = currentGen.get()
                        accelerator.checkOffloadedBlockCandidate(
                            aggregateGeneration = gen,
                            url = "https://doubleclick.net/ad.js",
                            resourceType = "script",
                            initiator = "https://m.youtube.com",
                            method = "GET"
                        )
                    }
                } finally {
                    readersDone.countDown()
                }
            }
        }

        // Rapidly rebuild & tear down while 6 reader threads hammer checkOffloadedBlockCandidate
        for (round in 2L..35L) {
            currentGen.set(round)
            accelerator.rebuildAsync(listOf(snapshot), round)
            Thread.sleep(8)
            if (round % 7L == 0L) {
                accelerator.teardown()
                Thread.sleep(5)
            }
        }

        stop.set(true)
        assertTrue(readersDone.await(5, TimeUnit.SECONDS))
        pool.shutdownNow()
        accelerator.teardown()

        assertEquals(
            "Detected Rust FFI Use-After-Free on destroyed handle!",
            0,
            useAfterFreeViolations.get()
        )
        assertTrue("Expected concurrent reader checks to run", successfulChecks.get() > 0)
        assertTrue("All native handles should be destroyed after teardown", liveHandles.isEmpty())
    }

    @Test
    fun proxyAdapterClearsStaleProxyStateWhenOwnerExtensionIsDisabledOrUninstalled() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val registry = ExtensionRegistryImpl()
        val permAdapter = ExtensionPermissionAdapter(context).apply { setRegistry(registry) }
        val permManager = PermissionManager(context, permAdapter).apply { setRegistry(registry) }
        val proxyAdapter = ExtensionProxyAdapter(context, permManager, registry, null)

        val extId = "vpnproxyextabcdefghijklmnopqrstu"
        val ext = ParsedExtension(
            id = extId,
            name = "Test VPN",
            version = "1.0",
            manifestVersion = 3,
            permissions = listOf("proxy"),
            hostPermissions = listOf("<all_urls>"),
            manifestJson = """{"name":"Test VPN","version":"1.0","manifest_version":3,"permissions":["proxy"]}"""
        )
        registry.register(ext, ExtensionState.INSTALLED_ENABLED)

        val prefs = context.getSharedPreferences("swift_extension_proxy_settings", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("active_owner", extId)
            .putString("active_config", """{"mode":"fixed_servers"}""")
            .putString("config_$extId", """{"mode":"fixed_servers"}""")
            .commit()

        assertTrue(proxyAdapter.isProxyActive())

        // Disabling extension clears active proxy override so WebView never stays stuck offline
        proxyAdapter.clearSettingsIfOwnedBy(extId, removeSavedConfig = false)
        assertFalse(proxyAdapter.isProxyActive())

        // Stale owner cleanup on startup when extension is disabled
        prefs.edit()
            .putString("active_owner", extId)
            .putString("active_config", """{"mode":"fixed_servers"}""")
            .commit()
        registry.transitionState(extId, ExtensionState.INSTALLED_DISABLED)
        proxyAdapter.clearStaleProxyOverrideIfOwnerDisabled()
        assertFalse(proxyAdapter.isProxyActive())
    }
}
