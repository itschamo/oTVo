package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.data.model.IptvProgram
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LiveNowSectionsTest {

    private val now = 1_700_000_000_000L

    // ── Classification ──────────────────────────────────────────────────

    @Test
    fun epgGenreWinsOverTitleAndChannel() {
        assertThat(classifyLiveNowProgramme("Les Experts", null, "Film policier", channelName = "TF1 FHD"))
            .isEqualTo(LiveNowSection.Cinema)
        assertThat(classifyLiveNowProgramme("Le Roi Lion", null, "Film d'animation"))
            .isEqualTo(LiveNowSection.Anime)
        assertThat(classifyLiveNowProgramme("Planète Terre", null, "Série documentaire"))
            .isEqualTo(LiveNowSection.Documentary)
        assertThat(classifyLiveNowProgramme("Stade 2", null, "Magazine sportif"))
            .isEqualTo(LiveNowSection.Sport)
        assertThat(classifyLiveNowProgramme("Le 20h", null, "Journal"))
            .isEqualTo(LiveNowSection.News)
        assertThat(classifyLiveNowProgramme("Koh-Lanta", null, "Divertissement"))
            .isEqualTo(LiveNowSection.Entertainment)
    }

    @Test
    fun talkShowsGoToEntertainment() {
        assertThat(classifyLiveNowProgramme("Quotidien", null, "Talk-show")).isEqualTo(LiveNowSection.Entertainment)
        assertThat(classifyLiveNowProgramme("C ce soir", null, "Débat")).isEqualTo(LiveNowSection.Entertainment)
        assertThat(classifyLiveNowProgramme("The Tonight Show", null, null)).isEqualTo(LiveNowSection.Entertainment)
        assertThat(classifyLiveNowProgramme("Le grand direct", "Émission de plateau avec des invités.", null))
            .isEqualTo(LiveNowSection.Entertainment)
        // A plain "talk" in a news summary is not a talk show.
        assertThat(classifyLiveNowProgramme("Le 20h", "Leaders talk about the budget.", "Journal"))
            .isEqualTo(LiveNowSection.News)
    }

    @Test
    fun englishGenresAreRecognised() {
        assertThat(classifyLiveNowProgramme("Heat", null, "Movie / Drama")).isEqualTo(LiveNowSection.Cinema)
        assertThat(classifyLiveNowProgramme("Bluey", null, "Children")).isEqualTo(LiveNowSection.Anime)
        assertThat(classifyLiveNowProgramme("Evening update", null, "News")).isEqualTo(LiveNowSection.News)
    }

    @Test
    fun titleKeywordsClassifyWhenTheGuideHasNoGenre() {
        assertThat(classifyLiveNowProgramme("Ligue 1 : PSG - OM", null, null)).isEqualTo(LiveNowSection.Sport)
        assertThat(classifyLiveNowProgramme("Journal du sport", null, null)).isEqualTo(LiveNowSection.Sport)
        assertThat(classifyLiveNowProgramme("One Piece - Épisode 1071", null, null)).isEqualTo(LiveNowSection.Anime)
        assertThat(classifyLiveNowProgramme("Le journal de 13h", null, null)).isEqualTo(LiveNowSection.News)
        assertThat(classifyLiveNowProgramme("Friends S05E12", null, null)).isEqualTo(LiveNowSection.Entertainment)
    }

    @Test
    fun descriptionLeadClassifiesFrenchGuides() {
        assertThat(classifyLiveNowProgramme("Le Grand Bleu", "Film. Drame. 1988. Réalisé par Luc Besson.", null))
            .isEqualTo(LiveNowSection.Cinema)
        assertThat(classifyLiveNowProgramme("Les Mystères du Nil", "Documentaire. Une plongée dans l'Égypte ancienne.", null))
            .isEqualTo(LiveNowSection.Documentary)
    }

    @Test
    fun channelIsOnlyAWeakFallback() {
        assertThat(classifyLiveNowProgramme("Ben 10", null, null, channelName = "Cartoon Network FHD"))
            .isEqualTo(LiveNowSection.Anime)
        assertThat(classifyLiveNowProgramme("PSG vs Lyon", null, null, channelName = "beIN Sports 1 FHD"))
            .isEqualTo(LiveNowSection.Sport)
        // Studio filler on a sports channel is not a live event.
        assertThat(classifyLiveNowProgramme("Highlights of the week", null, null, channelName = "Eurosport 1 FHD"))
            .isNull()
        assertThat(classifyLiveNowProgramme("Untitled", null, null, channelName = "Generic One")).isNull()
    }

    @Test
    fun fillerNeverFillsASection() {
        assertThat(classifyLiveNowProgramme("Fin des programmes", null, "Divertissement")).isNull()
        assertThat(classifyLiveNowProgramme("", null, "Film")).isNull()
    }

    // ── Channel selection ───────────────────────────────────────────────

    @Test
    fun variantsOfOneChannelShareAKey() {
        val key = liveNowChannelKey("TF1 FHD")
        assertThat(liveNowChannelKey("FR| TF1 FHD")).isEqualTo(key)
        assertThat(liveNowChannelKey("[FR] TF1 4K")).isEqualTo(key)
        assertThat(liveNowChannelKey("TF1 HEVC (backup)")).isEqualTo(key)
        assertThat(liveNowChannelKey("France 2 FHD")).isNotEqualTo(liveNowChannelKey("France 3 FHD"))
    }

    @Test
    fun onlyFhdAndUhdAreKeptAndDuplicatesCollapse() {
        val selected = selectLiveNowCandidates(listOf(
            LiveNowCandidate("1", "TF1 SD", "FR", Quality.SD),
            LiveNowCandidate("2", "TF1 FHD", "FR", Quality.FHD),
            LiveNowCandidate("3", "FR| TF1 FHD", "FR", Quality.FHD),
            LiveNowCandidate("4", "M6 HD", "FR", Quality.HD),
            LiveNowCandidate("5", "Arte 4K", "FR", Quality.K4),
            LiveNowCandidate("6", "Arte FHD", "FR", Quality.FHD),
        ))
        // SD/HD dropped; one TF1; Arte keeps its best (4K) variant.
        assertThat(selected.map { it.id }).containsExactly("2", "5").inOrder()
    }

    @Test
    fun untaggedPlaylistFallsBackToBestVariant() {
        val selected = selectLiveNowCandidates(listOf(
            LiveNowCandidate("1", "TF1", "FR", Quality.UNKNOWN),
            LiveNowCandidate("2", "TF1 HD", "FR", Quality.HD),
            LiveNowCandidate("3", "M6", "FR", Quality.UNKNOWN),
        ))
        assertThat(selected.map { it.id }).containsExactly("2", "3").inOrder()
    }

    // ── Scan ────────────────────────────────────────────────────────────

    @Test
    fun scanKeepsOnlyLiveProgrammesAndRespectsHiddenSections() {
        val candidates = listOf(
            LiveNowCandidate("a", "Canal+ Sport FHD", "Sport", Quality.FHD),
            LiveNowCandidate("b", "Ciné+ FHD", "Cinema", Quality.FHD),
            LiveNowCandidate("c", "France Info FHD", "News", Quality.FHD),
            LiveNowCandidate("d", "Gulli FHD", "Kids", Quality.FHD),
        )
        val guide = mapOf(
            "a" to listOf(programme("Top 14 : Toulouse - Racing", "Rugby", -10, 50)),
            "b" to listOf(
                programme("Ended movie", "Film", -120, -5),
                programme("Inception", "Film", -5, 120),
            ),
            "c" to listOf(programme("Le journal", "Journal", -2, 5)),
            // Starts in the future: not on air.
            "d" to listOf(programme("Pokémon", "Dessin animé", 15, 40)),
        )
        val outcome = scanLiveNowSections(
            candidates = candidates,
            nowMs = now,
            hiddenSections = setOf(LiveNowSection.News),
            visitLive = { ids, visitor -> ids.forEach { id -> guide[id].orEmpty().forEach { visitor(id, it) } } },
        )
        assertThat(outcome.sections[LiveNowSection.Sport]).containsExactly("a")
        assertThat(outcome.sections[LiveNowSection.Cinema]).containsExactly("b")
        assertThat(outcome.sections).doesNotContainKey(LiveNowSection.News)
        assertThat(outcome.sections).doesNotContainKey(LiveNowSection.Anime)
        // Next rescan when the first live programme ends (the news, at +5 min).
        assertThat(outcome.nextChangeAtMs).isEqualTo(now + 5 * 60_000L)
    }

    @Test
    fun sameProgrammeOnTwoChannelsIsListedOnce() {
        val shared = programme("Ligue des champions : Real - City", "Football", -30, 90)
        val outcome = scanLiveNowSections(
            candidates = listOf(
                LiveNowCandidate("x", "beIN Sports 1 FHD", "Sport", Quality.FHD),
                LiveNowCandidate("y", "beIN Sports Max FHD", "Sport", Quality.FHD),
            ),
            nowMs = now,
            hiddenSections = emptySet(),
            visitLive = { ids, visitor -> ids.forEach { visitor(it, shared) } },
        )
        assertThat(outcome.sections[LiveNowSection.Sport]).containsExactly("x")
    }

    @Test
    fun rescanDelayIsClamped() {
        val outcome = scanLiveNowSections(
            candidates = listOf(LiveNowCandidate("a", "TF1 FHD", "FR", Quality.FHD)),
            nowMs = now,
            hiddenSections = emptySet(),
            visitLive = { ids, visitor -> ids.forEach { visitor(it, programme("Le 13h", "Journal", -50, 0)) } },
        )
        // Ends this very millisecond -> isLive is false, nothing scanned, default delay.
        assertThat(outcome.scannedChannels).isEqualTo(0)
        assertThat(outcome.nextChangeAtMs).isEqualTo(now + LIVE_NOW_MAX_RESCAN_MS)

        val soon = scanLiveNowSections(
            candidates = listOf(LiveNowCandidate("a", "TF1 FHD", "FR", Quality.FHD)),
            nowMs = now,
            hiddenSections = emptySet(),
            visitLive = { ids, visitor ->
                ids.forEach { visitor(it, IptvProgram("Le 13h", null, now - 1_000, now + 5_000, category = "Journal")) }
            },
        )
        assertThat(soon.nextChangeAtMs).isEqualTo(now + LIVE_NOW_MIN_RESCAN_MS)
    }

    // ── Sidebar ─────────────────────────────────────────────────────────

    @Test
    fun sectionsSitBeforeAllChannelsAndHideWhenEmptyOrTurnedOff() {
        val tree = LiveCategoryTree(
            top = listOf(
                LiveCategory("fav", "Favorites", 1, CategoryIcon.Favorite),
                LiveCategory("recent", "Recently Watched", 1, CategoryIcon.Recent),
                LiveCategory("all", "All Channels", 10, CategoryIcon.All),
            ),
            global = LiveSection("playlist", "PLAYLIST", emptyList()),
            countries = LiveSection("matched", "MATCHED", emptyList()),
            adult = LiveSection("adult", "ADULT", emptyList()),
        )
        val channel = com.arflix.tv.data.model.IptvChannel("1", "TF1 FHD", "http://x", "FR").enrich(1)
        val rows = mapOf(
            LiveNowSection.Sport.id to listOf(channel),
            LiveNowSection.News.id to listOf(channel),
            LiveNowSection.Cinema.id to listOf(channel),
        )
        val categories = liveNowCategories(rows, hiddenSections = setOf(LiveNowSection.Cinema))
        val result = tree.withLiveNowSections(categories)
        // Sport is never a sidebar row: the native Sports view covers it.
        assertThat(result.top.map { it.id }).containsExactly("fav", "recent", "live:news", "all").inOrder()

        // A selected section stays visible while it is momentarily empty.
        val selected = liveNowCategories(emptyMap(), emptySet(), selectedId = "live:news")
        assertThat(selected.map { it.id }).containsExactly("live:news")
    }

    private fun programme(title: String, category: String?, startMin: Long, endMin: Long) = IptvProgram(
        title = title,
        description = null,
        startUtcMillis = now + startMin * 60_000L,
        endUtcMillis = now + endMin * 60_000L,
        category = category,
    )
}
