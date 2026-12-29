package com.saurlax.a13ngo.hui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HuiEndpointTest {
    @Test
    fun loginUrlRoundTripsApiKey() {
        val endpoint = HuiEndpoint("http://127.0.0.1:43123", "key with/slash")

        assertEquals("Bearer key with/slash", endpoint.authorization)
        assertEquals(
            endpoint,
            HuiEndpoint.fromLoginUrl(endpoint.browserUrl),
        )
    }

    @Test
    fun endpointWithoutKeyIsUnauthenticated() {
        val endpoint = HuiEndpoint.fromLoginUrl("https://hui.example.test/")

        assertEquals("https://hui.example.test", endpoint.origin)
        assertNull(endpoint.apiKey)
        assertNull(endpoint.authorization)
        assertEquals("https://hui.example.test", endpoint.browserUrl)
    }
}
