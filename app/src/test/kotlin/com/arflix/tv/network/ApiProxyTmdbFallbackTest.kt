package com.arflix.tv.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiProxyTmdbFallbackTest {

    @Test
    fun `local key and proxy off keeps direct TMDB calls`() {
        assertFalse(ApiProxyInterceptor.shouldProxyTmdb(edgeProxyEnabled = false, localTmdbApiKey = "abc123"))
    }

    @Test
    fun `missing local key falls back to the proxy`() {
        assertTrue(ApiProxyInterceptor.shouldProxyTmdb(edgeProxyEnabled = false, localTmdbApiKey = ""))
        assertTrue(ApiProxyInterceptor.shouldProxyTmdb(edgeProxyEnabled = false, localTmdbApiKey = "  "))
    }

    @Test
    fun `explicit opt-in always uses the proxy`() {
        assertTrue(ApiProxyInterceptor.shouldProxyTmdb(edgeProxyEnabled = true, localTmdbApiKey = "abc123"))
    }
}
