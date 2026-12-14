package com.arflix.tv.util

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Test

class SourceTaskCacheTest {
    @Test fun failedPreparationIsNotCachedAndTheNextCallRetries() = runBlocking {
        val scope = CoroutineScope(SupervisorJob())
        val cache = SourceTaskCache<String, List<String>>(scope)
        val titles = listOf("Breaking Bad")
        var runs = 0
        val first = runCatching { cache.get("movies", titles) { runs++; error("decoder crashed") } }
        assertThat(first.exceptionOrNull()).hasMessageThat().contains("decoder crashed")
        assertThat(cache.get("movies", titles) { runs++; listOf("breaking bad") }).containsExactly("breaking bad")
        // Kept now: the same list is not prepared a third time.
        assertThat(cache.get("movies", titles) { runs++; emptyList() }).containsExactly("breaking bad")
        assertThat(runs).isEqualTo(2)
        scope.cancel()
    }

    @Test fun anotherListInstanceIsPreparedAgain() = runBlocking {
        val scope = CoroutineScope(SupervisorJob())
        val cache = SourceTaskCache<String, Int>(scope)
        assertThat(cache.get("series", listOf("a")) { 1 }).isEqualTo(1)
        assertThat(cache.get("series", listOf("a")) { 2 }).isEqualTo(2)
        scope.cancel()
    }
}
