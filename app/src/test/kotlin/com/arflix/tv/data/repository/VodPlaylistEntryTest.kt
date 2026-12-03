package com.arflix.tv.data.repository

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VodPlaylistEntryTest {

    @Test
    fun xtreamVodIsNotALiveChannel() {
        assertThat(isVodPlaylistEntry("http://h:8080/movie/u/p/123.mkv", null)).isTrue()
        assertThat(isVodPlaylistEntry("http://h:8080/series/u/p/456.mp4", null)).isTrue()
        assertThat(isVodPlaylistEntry("http://h/x/film.MP4?token=1", null)).isTrue()
        assertThat(isVodPlaylistEntry("http://h/live/abc", "movie")).isTrue()
    }

    @Test
    fun liveStreamsAreKept() {
        assertThat(isVodPlaylistEntry("http://h:8080/u/p/789", null)).isFalse()
        assertThat(isVodPlaylistEntry("http://h:8080/live/u/p/789.ts", null)).isFalse()
        assertThat(isVodPlaylistEntry("https://cdn/tf1/index.m3u8?a=/movie/", null)).isFalse()
        assertThat(isVodPlaylistEntry("http://h/stream", "live")).isFalse()
    }
}
