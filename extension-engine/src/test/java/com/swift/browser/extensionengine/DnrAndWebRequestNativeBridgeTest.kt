package com.swift.browser.extensionengine

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnrAndWebRequestNativeBridgeTest {

    @Test
    fun webRequestRegistryUsesNativeMatchAndEnforcesIncognito() {
        val fakeNative = JSONObject().put(
            "extraInfoSpec", 0
        ).put(
            "listeners",
            JSONArray()
                .put(JSONObject().put("extensionId", "ext-b").put("listenerId", "l2").put("extraInfoSpec", 0))
                .put(JSONObject().put("extensionId", "ext-a").put("listenerId", "l1").put("extraInfoSpec", 0))
        )
        val registry = WebRequestSubscriptionRegistry(
            nativeMatchProvider = { _, _, _, _, _ -> fakeNative }
        )
        registry.addSubscription(
            extensionId = "ext-a",
            eventName = "onBeforeRequest",
            filter = WebRequestFilter(urls = listOf("<all_urls>"), incognito = false),
            listenerId = "l1"
        )
        registry.addSubscription(
            extensionId = "ext-b",
            eventName = "onBeforeRequest",
            filter = WebRequestFilter(urls = listOf("<all_urls>"), incognito = true),
            listenerId = "l2"
        )

        val privateReq = ExtensionNetworkRequestContext(
            requestId = "r1",
            url = "https://example.com/ad.js",
            resourceType = "script",
            method = "GET",
            initiator = null,
            tabId = 1,
            windowId = 1,
            isPrivate = true
        )
        val privateMatches = registry.getMatchingSubscriptions("onBeforeRequest", privateReq)
        assertEquals(listOf("ext-b"), privateMatches.map { it.extensionId })

        val normalMatches = registry.getMatchingSubscriptions("onBeforeRequest", privateReq.copy(isPrivate = false))
        assertEquals(listOf("ext-a"), normalMatches.map { it.extensionId })
    }

    @Test
    fun webRequestRegistryFallsBackToKotlinWhenNativeReturnsNull() {
        val registry = WebRequestSubscriptionRegistry(
            nativeMatchProvider = { _, _, _, _, _ -> null }
        )
        registry.addSubscription(
            extensionId = "ext-a",
            eventName = "onBeforeRequest",
            filter = WebRequestFilter(urls = listOf("*://example.com/*"), types = listOf("script")),
            listenerId = "l1"
        )

        val matchingReq = ExtensionNetworkRequestContext(
            requestId = "r1",
            url = "https://example.com/app.js",
            resourceType = "script",
            method = "GET",
            initiator = null,
            tabId = 1,
            windowId = 1,
            isPrivate = false
        )
        val nonMatchingReq = matchingReq.copy(url = "https://other.org/app.js")

        assertEquals(1, registry.getMatchingSubscriptions("onBeforeRequest", matchingReq).size)
        assertTrue(registry.getMatchingSubscriptions("onBeforeRequest", nonMatchingReq).isEmpty())
    }

    @Test
    fun rustDnrExpandsRequestDomainsSafelyAndKeepsAllowInKotlin() {
        val domainRule = DnrRule(
            id = 1,
            priority = 1,
            action = DnrAction(type = "block"),
            condition = DnrCondition(
                requestDomains = listOf("ads.example.com", ".tracker.net"),
                resourceTypes = listOf("script", "xmlhttprequest"),
                domainType = "thirdParty"
            )
        )
        assertEquals(
            listOf(
                "||ads.example.com^\$third-party,script,xmlhttprequest",
                "||tracker.net^\$third-party,script,xmlhttprequest"
            ),
            ExtensionRustDnrAccelerator.toAbpBlockFilters(domainRule)
        )
        assertNull(ExtensionRustDnrAccelerator.toAbpBlockFilterOrNull(domainRule))

        val excludedDomainRule = domainRule.copy(
            condition = domainRule.condition.copy(excludedRequestDomains = listOf("ok.ads.example.com"))
        )
        assertNull(ExtensionRustDnrAccelerator.toAbpBlockFilters(excludedDomainRule))

        val allowRule = domainRule.copy(action = DnrAction(type = "allow"))
        assertNull(ExtensionRustDnrAccelerator.toAbpBlockFilters(allowRule))

        val combinedPatternAndDomain = domainRule.copy(
            condition = domainRule.condition.copy(urlFilter = "/banner")
        )
        assertNull(ExtensionRustDnrAccelerator.toAbpBlockFilters(combinedPatternAndDomain))
    }
}
