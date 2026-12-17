package com.swift.browser.extensionengine

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.swift.browser.extensionv8.V8WorkerBootstrap
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KiwiRealChromeAndVpnParityTest {

    private lateinit var context: Context
    private lateinit var registry: ExtensionRegistryImpl
    private lateinit var permissionAdapter: ExtensionPermissionAdapter
    private lateinit var permissionManager: PermissionManager
    private lateinit var eventManager: EventManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("swift_extension_proxy_settings", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("extension_privacy_settings", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("swift_extension_font_settings", Context.MODE_PRIVATE).edit().clear().commit()

        registry = ExtensionRegistryImpl()
        permissionAdapter = ExtensionPermissionAdapter(context)
        permissionAdapter.setRegistry(registry)
        permissionManager = PermissionManager(context, permissionAdapter)
        permissionManager.setRegistry(registry)
        eventManager = EventManager(MessageBus(), context)
    }

    private fun registerExtension(id: String, permissions: List<String>): ExtensionSender {
        val parsed = ParsedExtension(
            id = id,
            name = "Test $id",
            version = "1.0.0",
            manifestVersion = 3,
            permissions = permissions,
            hostPermissions = emptyList(),
            manifestJson = """{"manifest_version":3,"name":"Test $id","version":"1.0.0"}"""
        )
        registry.register(parsed, ExtensionState.INSTALLED_ENABLED)
        return ExtensionSender(
            extensionId = id,
            contextType = ExtensionContextType.SERVICE_WORKER
        )
    }

    @Test
    fun pacScript_dynamicJsVars_multiHop_and_bypassExtraction_workEndToEnd() {
        val sender = registerExtension("vpn_pac_ext", listOf("proxy", "webRequest", "webRequestAuthProvider"))
        val proxyAdapter = ExtensionProxyAdapter(context, permissionManager, registry, eventManager)

        val observedSnapshots = mutableListOf<ActiveProxySnapshot>()
        val listener: (ActiveProxySnapshot) -> Unit = { observedSnapshots.add(it) }
        ExtensionProxyAdapter.addProxyStateListener(listener)
        try {
            val pacScript = """
                var primaryHost = "us-east.vpn.example";
                var primaryPort = 443;
                var backupHost = "eu-west.vpn.example";
                function FindProxyForURL(url, host) {
                    if (shExpMatch(host, "*.vpn-api.example") || dnsDomainIs(host, ".auth.example")) {
                        return "DIRECT";
                    }
                    return "HTTPS " + primaryHost + ":" + primaryPort + "; PROXY " + backupHost + ":8080; DIRECT";
                }
            """.trimIndent()

            val setResult = proxyAdapter.setSettings(
                sender,
                JSONObject().put(
                    "value",
                    JSONObject()
                        .put("mode", "pac_script")
                        .put("pacScript", JSONObject().put("data", pacScript))
                )
            )
            assertEquals("success", setResult.optString("status"))
            assertEquals(2, setResult.optInt("activeProxyCount"))
            assertTrue(proxyAdapter.isProxyActive())

            val endpoints = proxyAdapter.getActiveProxyEndpoints()
            assertEquals(2, endpoints.size)
            assertEquals("https", endpoints[0].scheme)
            assertEquals("us-east.vpn.example", endpoints[0].host)
            assertEquals(443, endpoints[0].port)
            assertEquals("http", endpoints[1].scheme)
            assertEquals("eu-west.vpn.example", endpoints[1].host)
            assertEquals(8080, endpoints[1].port)

            // Bypass rules extracted from PAC shExpMatch/dnsDomainIs must protect VPN control plane
            assertTrue(proxyAdapter.shouldBypassProxy("nodes.vpn-api.example"))
            assertTrue(proxyAdapter.shouldBypassProxy("login.auth.example"))
            assertFalse(proxyAdapter.shouldBypassProxy("example.org"))

            // Android WebView onReceivedHttpAuthRequest omits port -> resolveProxyChallenge fills exact port
            val challenge = proxyAdapter.resolveProxyChallenge("us-east.vpn.example", 0)
            assertTrue(challenge.isProxy)
            assertEquals("us-east.vpn.example", challenge.host)
            assertEquals(443, challenge.port)
            assertEquals("vpn_pac_ext", challenge.ownerExtensionId)

            // Clearing settings resets state cleanly
            proxyAdapter.clearSettings(sender, JSONObject())
            assertFalse(proxyAdapter.isProxyActive())
            assertTrue(proxyAdapter.getActiveProxyEndpoints().isEmpty())
            assertTrue(observedSnapshots.any { it.active && it.endpoints.size == 2 })
            assertFalse(observedSnapshots.last().active)
        } finally {
            ExtensionProxyAdapter.removeProxyStateListener(listener)
        }
    }

    @Test
    fun fixedServers_schemeScopedRules_and_embeddedCredentials_resolveCorrectly() {
        val sender = registerExtension("vpn_fixed_ext", listOf("proxy"))
        val proxyAdapter = ExtensionProxyAdapter(context, permissionManager, registry, eventManager)

        val rules = JSONObject()
            .put(
                "proxyForHttps",
                JSONObject()
                    .put("scheme", "https")
                    .put("host", "edge.securevpn.test")
                    .put("port", 8443)
                    .put("username", "user123")
                    .put("password", "secret456")
            )
            .put(
                "proxyForHttp",
                JSONObject()
                    .put("scheme", "http")
                    .put("host", "http.securevpn.test")
                    .put("port", 8080)
            )
            .put("bypassList", JSONArray().put("*.intranet.local"))

        proxyAdapter.setSettings(
            sender,
            JSONObject().put("value", JSONObject().put("mode", "fixed_servers").put("rules", rules))
        )

        val endpoints = proxyAdapter.getActiveProxyEndpoints()
        assertEquals(2, endpoints.size)
        assertTrue(proxyAdapter.shouldBypassProxy("portal.intranet.local"))

        val challenge = proxyAdapter.resolveProxyChallenge("edge.securevpn.test", 0)
        assertTrue(challenge.isProxy)
        assertEquals(8443, challenge.port)
        assertEquals("user123", challenge.fallbackUsername)
        assertEquals("secret456", challenge.fallbackPassword)
    }

    @Test
    fun fontSettings_and_systemDisplay_workWithRealAndroidBackends() {
        val sender = registerExtension("ui_ext", listOf("fontSettings", "system.display"))
        val fontAdapter = ExtensionFontSettingsAdapter(context, permissionManager, registry, eventManager)
        val systemAdapter = ExtensionSystemAdapter(permissionManager, registry)

        val systemFonts = ExtensionFontSettingsRuntime.availableFontFamilies()
        if (systemFonts.isNotEmpty()) {
            val installedFont = systemFonts.first()
            fontAdapter.setFont(
                sender,
                JSONObject().put("genericFamily", "serif").put("fontId", installedFont)
            )
            val fontRes = fontAdapter.getFont(sender, JSONObject().put("genericFamily", "serif"))
            assertEquals(installedFont, fontRes.optString("fontId"))
            assertEquals("controlled_by_this_extension", fontRes.optString("levelOfControl"))
            assertTrue(fontAdapter.getFontList(sender).length() > 0)
        } else {
            org.junit.Assert.assertThrows(IllegalStateException::class.java) {
                fontAdapter.getFontList(sender)
            }
        }

        fontAdapter.setDefaultFontSize(sender, JSONObject().put("pixelSize", 20))
        assertEquals(20, fontAdapter.getDefaultFontSize(sender).optInt("pixelSize"))
        val displays = systemAdapter.getDisplayInfo(sender, context)
        assertEquals(1, displays.length())
        val primary = displays.getJSONObject(0)
        assertTrue(primary.optBoolean("isPrimary"))
        assertNotNull(primary.optJSONObject("bounds"))
        assertTrue(primary.optJSONObject("bounds")!!.optInt("width") >= 320)
    }

    @Test
    fun v8WorkerBootstrap_exposesFullChromeVpnWebSocketAndFontApis() {
        val script = V8WorkerBootstrap.buildDefaultBootstrapScript(
            extensionId = "test_vpn_worker",
            manifestJson = """{"manifest_version":3,"name":"Test VPN","version":"2.0.0"}""",
            messagesJson = "{}"
        )
        assertTrue(script.contains("global.chrome.proxy"))
        assertTrue(script.contains("webRTCIPHandlingPolicy"))
        assertTrue(script.contains("fontSettings:"))
        assertTrue(script.contains("display: { getInfo:"))
        assertTrue(script.contains("managed: {"))
        assertTrue(script.contains("global.WebSocket = function WebSocket"))
        assertTrue(script.contains("eventName === 'runtime.wsEvent'"))
        assertTrue(script.contains("eventName === 'webRequest.onAuthRequired'"))
        assertTrue(script.contains("global.browser = global.chrome"))
    }
}
