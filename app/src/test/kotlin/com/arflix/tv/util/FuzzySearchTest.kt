package com.arflix.tv.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FuzzySearchTest {
    private fun matches(query: String, title: String) = FuzzySearch.score(FuzzySearch.key(query), FuzzySearch.key(title)) > 0

    @Test fun keyDropsIptvPrefixQualityAndAccents() {
        assertThat(FuzzySearch.key("|FR| TF1 FHD")).isEqualTo("tf1")
        assertThat(FuzzySearch.key("Canal+ Séries")).isEqualTo("canal plus series")
    }

    @Test fun exactThenPrefixThenWordStart() {
        val keys = listOf("mega star", "starwars", "star", "start").map(FuzzySearch::key)
        assertThat(FuzzySearch.rank("star", keys)).containsExactly(2, 3, 1, 0).inOrder()
    }

    @Test fun toleratesTyposSwapsMissingLettersAndUnfinishedWords() {
        assertThat(matches("braking bad", "Breaking Bad")).isTrue()
        assertThat(matches("breakign", "Breaking Bad")).isTrue()
        assertThat(matches("harry pottr", "Harry Potter")).isTrue()
        assertThat(matches("harr pot", "Harry Potter à l'école des sorciers")).isTrue()
        assertThat(matches("filosofie", "La philosophie")).isTrue()
        assertThat(matches("kanal", "|FR| CANAL+ HD")).isTrue()
    }

    @Test fun numbersAndUnrelatedWordsDoNotMatch() {
        assertThat(matches("tf1", "TF2")).isFalse()
        assertThat(matches("zzz", "TF1")).isFalse()
        val keys = listOf("tf1 series films", "tf1", "tf2").map(FuzzySearch::key)
        assertThat(FuzzySearch.rank("tf1", keys)).containsExactly(1, 0).inOrder()
    }

    @Test fun shortWordsAndSoundAlikesStayStrict() {
        // Seen on device: "dune" listed these channels.
        assertThat(matches("dune", "Un gars une fille")).isFalse()
        assertThat(matches("dune", "Toute une histoire")).isFalse()
        assertThat(matches("dune", "Duck TV")).isFalse()
        assertThat(matches("dune", "Vantage Dance")).isFalse()
        assertThat(matches("dune", "Dune : deuxième partie")).isTrue()
        // A typo never replaces the first letter.
        assertThat(matches("matrix", "Patrix")).isFalse()
    }

    @Test fun typoMatchesRankBelowDirectMatches() {
        val keys = listOf("brakes", "breaking bad", "breaking").map(FuzzySearch::key)
        assertThat(FuzzySearch.rank("breaking", keys).first()).isEqualTo(2)
        assertThat(FuzzySearch.score("breaking", "breaking bad")).isGreaterThan(FuzzySearch.score("brekaing", "breaking bad"))
    }

    @Test fun rankStopsAsSoonAsTheSearchIsCancelled() {
        val keys = List(5000) { "title $it" }
        var checks = 0
        val stopped = runCatching {
            FuzzySearch.rank("title", keys) { if (++checks == 2) throw kotlinx.coroutines.CancellationException("new keystroke") }
        }
        assertThat(stopped.exceptionOrNull()).isInstanceOf(kotlinx.coroutines.CancellationException::class.java)
        // Checked every 1024 keys: stopped on the 2nd check, long before the 5th.
        assertThat(checks).isEqualTo(2)
        assertThat(FuzzySearch.rank("title 4999", keys)).contains(4999)
    }
}
