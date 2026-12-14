package com.arflix.tv.util

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * One shared computation per [key], kept while callers pass the same [source] instance
 * (e.g. a provider catalogue list cached in memory). It runs in [scope], so a cancelled caller
 * only stops waiting; a computation that failed is dropped and the next call starts again.
 */
internal class SourceTaskCache<K : Any, V>(
    private val scope: CoroutineScope,
    private val context: CoroutineContext = EmptyCoroutineContext,
) {
    private class Entry<V>(val source: Any, val value: Deferred<V>)
    private val entries = ConcurrentHashMap<K, Entry<V>>()

    suspend fun get(key: K, source: Any, compute: () -> V): V {
        val entry = entries[key]?.takeIf { it.source === source }
            ?: Entry(source, scope.async(context) { compute() }).also { entries[key] = it }
        try {
            return entry.value.await()
        } catch (e: Throwable) {
            // Completed means the computation itself failed (not just this caller cancelled): never keep it.
            if (entry.value.isCompleted) entries.remove(key, entry)
            throw e
        }
    }
}
