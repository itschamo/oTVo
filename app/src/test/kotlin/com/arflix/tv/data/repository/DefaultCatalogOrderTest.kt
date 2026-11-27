package com.arflix.tv.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultCatalogOrderTest {
    @Test
    fun trendingDefaultsLeadTheCompleteCatalogue() {
        val ids = MediaRepository.buildPreinstalledDefaults().map { it.id }

        assertEquals(listOf("iptv_vod_movies", "iptv_vod_series", "trending_movies", "trending_tv", "trending_anime"), ids.take(5))
        assertEquals(ids.size, ids.distinct().size)
        assertTrue(ids.indexOf("favorite_tv") > ids.indexOf("trending_anime"))
    }
}
