package com.arflix.tv.ui.screens.tv.live

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LiveAutoSortTest {

    @Test
    fun classifiesByNameThenGroup() {
        assertThat(classifyAutoSort("TF1 FHD", "FR| TNT", Quality.FHD)).isEqualTo(AutoSortGroup.General)
        assertThat(classifyAutoSort("Canal+ FHD", "FR| CANAL+", Quality.FHD)).isEqualTo(AutoSortGroup.General)
        assertThat(classifyAutoSort("Canal+ Sport 360", "FR| CANAL+", Quality.FHD)).isEqualTo(AutoSortGroup.Sports)
        assertThat(classifyAutoSort("Ciné+ Frisson", "FR| CINEMA", Quality.HD)).isEqualTo(AutoSortGroup.Cinema)
        assertThat(classifyAutoSort("TF1 Séries Films", "FR| TNT", Quality.HD)).isEqualTo(AutoSortGroup.Series)
        assertThat(classifyAutoSort("RMC Découverte", "FR| TNT", Quality.HD)).isEqualTo(AutoSortGroup.Discovery)
        assertThat(classifyAutoSort("Gulli", "FR| TNT", Quality.HD)).isEqualTo(AutoSortGroup.Anime)
        assertThat(classifyAutoSort("BFM TV", "FR| TNT", Quality.HD)).isEqualTo(AutoSortGroup.News)
        assertThat(classifyAutoSort("MCM", "FR| DIVERS", Quality.HD)).isEqualTo(AutoSortGroup.Music)
        assertThat(classifyAutoSort("Chaîne X", "FR| DIVERS", Quality.HD)).isEqualTo(AutoSortGroup.Other)
        assertThat(classifyAutoSort("TF1 4K", "FR| UHD", Quality.K4)).isEqualTo(AutoSortGroup.UltraHd)
    }

    @Test
    fun explicitRulesSplitCanalPlusAndPayChannels() {
        assertThat(classifyAutoSort("|FR| Canal+ Cinéma FHD", "FR| CANAL+", Quality.FHD)).isEqualTo(AutoSortGroup.Cinema)
        assertThat(classifyAutoSort("|FR| Canal+ Box Office", "FR| CANAL+", Quality.FHD)).isEqualTo(AutoSortGroup.Cinema)
        assertThat(classifyAutoSort("|FR| Canal+ Séries", "FR| CANAL+", Quality.FHD)).isEqualTo(AutoSortGroup.Series)
        assertThat(classifyAutoSort("|FR| Canal+ Foot", "FR| CANAL+", Quality.FHD)).isEqualTo(AutoSortGroup.Sports)
        assertThat(classifyAutoSort("|FR| Canal+ UHD", "FR| CANAL+", Quality.K4)).isEqualTo(AutoSortGroup.UltraHd)
        assertThat(classifyAutoSort("|FR| Paris Première", "FR| DIVERS", Quality.HD)).isEqualTo(AutoSortGroup.General)
        assertThat(classifyAutoSort("|FR| Téva", "FR| SERIES", Quality.HD)).isEqualTo(AutoSortGroup.General)
        assertThat(classifyAutoSort("|FR| Nat Geo Wild", "FR| DIVERS", Quality.HD)).isEqualTo(AutoSortGroup.Discovery)
        assertThat(classifyAutoSort("|FR| Cartoonito", "FR| DIVERS", Quality.HD)).isEqualTo(AutoSortGroup.Anime)
        assertThat(classifyAutoSort("X", "FR| DIVERS", Quality.HD, tvgId = "BFMTV.fr")).isEqualTo(AutoSortGroup.News)
    }

    @Test
    fun titleKeywordsWinAndKeepTheirExceptions() {
        assertThat(classifyAutoSort("|FR| DAZN 1", "FR| DIVERS", Quality.HD)).isEqualTo(AutoSortGroup.Sports)
        assertThat(classifyAutoSort("FR: Canal+ Live 3", "FR| CANAL+", Quality.FHD)).isEqualTo(AutoSortGroup.Sports)
        assertThat(classifyAutoSort("[FR] Prime Video Ligue 1", "FR| DIVERS", Quality.FHD)).isEqualTo(AutoSortGroup.Sports)
        assertThat(classifyAutoSort("FR | MotoGP", "FR| DIVERS", Quality.HD)).isEqualTo(AutoSortGroup.Sports)
        assertThat(classifyAutoSort("|FR| Action", "FR| DIVERS", Quality.HD)).isEqualTo(AutoSortGroup.Cinema)
        assertThat(classifyAutoSort("|FR| Ciné+ Comédie", "FR| DIVERS", Quality.HD)).isEqualTo(AutoSortGroup.Cinema)
        assertThat(classifyAutoSort("|FR| Comédie+", "FR| DIVERS", Quality.HD)).isEqualTo(AutoSortGroup.General)
        assertThat(classifyAutoSort("|FR| Série Club", "FR| DIVERS", Quality.HD)).isEqualTo(AutoSortGroup.Series)
        assertThat(classifyAutoSort("|FR| Arte", "FR| TNT", Quality.HD)).isEqualTo(AutoSortGroup.Discovery)
        assertThat(classifyAutoSort("|FR| RMC Story", "FR| TNT", Quality.HD)).isEqualTo(AutoSortGroup.Discovery)
        assertThat(classifyAutoSort("|FR| Toute l'Histoire", "FR| DIVERS", Quality.HD)).isEqualTo(AutoSortGroup.Discovery)
        // "TF1" never reads as F1.
        assertThat(classifyAutoSort("|FR| TF1", "FR| DIVERS", Quality.HD)).isEqualTo(AutoSortGroup.General)
    }

    @Test
    fun countryPrefixIsReadForLanguageAndIgnoredForTheKey() {
        val fr = autoSortLanguageCodes("fr")
        assertThat(autoSortMatchesLanguage("[FR] TF1", "", fr)).isTrue()
        assertThat(autoSortMatchesLanguage("|FR| TF1", "", fr)).isTrue()
        assertThat(autoSortMatchesLanguage("TF1", "", fr)).isFalse()
        val key = liveNowChannelKey("TF1")
        listOf("|FR| TF1", "[FR] TF1", "FR: TF1", "FR | TF1 HD").forEach { assertThat(liveNowChannelKey(it)).isEqualTo(key) }
    }

    @Test
    fun laterSignalsOnlyWhenEarlierOnesAreSilent() {
        // Signal 2: provider group, then EPG category.
        assertThat(classifyAutoSort("Chaîne Y", "FR| DOCUMENTAIRES", Quality.HD, epgCategory = "Film"))
            .isEqualTo(AutoSortGroup.Discovery)
        assertThat(classifyAutoSort("Chaîne Y", "FRANCE FHD | TV", Quality.HD, epgCategory = "Film"))
            .isEqualTo(AutoSortGroup.Cinema)
        // Signal 3: iptv-org.
        assertThat(classifyAutoSort("Chaîne Y", "FRANCE FHD | TV", Quality.HD, iptvOrgCategory = "news"))
            .isEqualTo(AutoSortGroup.News)
        // Signal 1 wins over the others.
        assertThat(classifyAutoSort("TF1", "FR| CINEMA", Quality.HD, epgCategory = "Sport", iptvOrgCategory = "news"))
            .isEqualTo(AutoSortGroup.General)
    }

    @Test
    fun iptvOrgParserKeepsOnlyOpenChannelsOfTheCountries() {
        val json = """[
            {"id":"TF1.fr","name":"TF1","alt_names":["TF 1"],"country":"FR","categories":["general"],"closed":null},
            {"id":"Old.fr","name":"Old","alt_names":[],"country":"FR","categories":["news"],"closed":"2020-01-01"},
            {"id":"BBC1.uk","name":"BBC One","alt_names":[],"country":"GB","categories":["general"],"closed":null,"is_nsfw":false}
        ]"""
        val map = com.arflix.tv.data.repository.IptvOrgCatalog.parse(json.byteInputStream(), setOf("FR"))
        assertThat(map["id:tf1.fr"]).isEqualTo("general")
        assertThat(map["tf1"]).isEqualTo("general")
        assertThat(map.keys).doesNotContain("id:old.fr")
        assertThat(map.keys).doesNotContain("id:bbc1.uk")
    }

    @Test
    fun keepsOnlyTheDeviceLanguage() {
        val fr = autoSortLanguageCodes("fr")
        assertThat(autoSortMatchesLanguage("TF1", "FR| TNT", fr)).isTrue()
        assertThat(autoSortMatchesLanguage("BBC One", "UK| GENERAL", fr)).isFalse()
        assertThat(autoSortMatchesLanguage("BBC One", "UK| GENERAL", autoSortLanguageCodes("en"))).isTrue()
    }

    @Test
    fun mergesVariantsBestFirstAndKeepsUhdApart() {
        val grouping = groupAutoSortCandidates(
            listOf(
                AutoSortCandidate("sd", "FR| TF1 SD", "FR| TNT", Quality.SD),
                AutoSortCandidate("fhd", "FR| TF1 FHD", "FR| TNT", Quality.FHD),
                AutoSortCandidate("hd", "FR| TF1 HD", "FR| TNT", Quality.HD),
                AutoSortCandidate("uhd", "FR| TF1 4K", "FR| UHD", Quality.K4),
            )
        )
        assertThat(grouping.groups[AutoSortGroup.General]).containsExactly("fhd")
        assertThat(grouping.groups[AutoSortGroup.UltraHd]).containsExactly("uhd")
        assertThat(grouping.variants["sd"]).containsExactly("fhd", "hd", "sd").inOrder()
        assertThat(grouping.groups.keys.toList()).containsExactly(AutoSortGroup.General, AutoSortGroup.UltraHd).inOrder()

        val rows = AutoSortRows("", emptyMap(), grouping.variants)
        assertThat(rows.nextVariant("fhd")).isEqualTo("hd")
        assertThat(rows.nextVariant("hd")).isEqualTo("sd")
        assertThat(rows.nextVariant("sd")).isNull()
        assertThat(rows.nextVariant("uhd")).isNull()
        assertThat(rows.representativeId("sd")).isEqualTo("fhd")
        assertThat(rows.representativeId("uhd")).isEqualTo("uhd")
    }

    @Test
    fun frozenSortIgnoresProvisionalChannelCounts() {
        val frozen = AutoSortRows("p1|all", mapOf("auto:general" to listOf("tf1")), emptyMap(), inputKey = "p1|all|1200")
        // Same inputs: never computed again.
        assertThat(autoSortNeedsPass(frozen, "p1|all", "p1|all|1200", manual = false, playlistSettled = true)).isFalse()
        // Another count while the playlist still loads: provisional, the frozen sort stays.
        assertThat(autoSortNeedsPass(frozen, "p1|all", "p1|all|350", manual = false, playlistSettled = false)).isFalse()
        // The load has finished with another count: the playlist changed.
        assertThat(autoSortNeedsPass(frozen, "p1|all", "p1|all|1250", manual = false, playlistSettled = true)).isTrue()
        // "Actualiser EPG", or nothing frozen for this profile/source.
        assertThat(autoSortNeedsPass(frozen, "p1|all", "p1|all|350", manual = true, playlistSettled = false)).isTrue()
        assertThat(autoSortNeedsPass(AutoSortRows.Empty, "p1|all", "p1|all|350", manual = false, playlistSettled = false)).isTrue()
        assertThat(autoSortNeedsPass(frozen, "p2|all", "p2|all|1200", manual = false, playlistSettled = false)).isTrue()
    }

    @Test
    fun frozenSortRoundTripsIdsOnlyAndRejectsAnotherScope() {
        val rows = AutoSortRows(
            scopeKey = "p1|all",
            ids = linkedMapOf("auto:general" to listOf("tf1", "m6"), "auto:sports" to listOf("bein1")),
            variants = mapOf("tf1" to listOf("tf1", "tf1hd")),
            inputKey = "p1|all|0|0|0|1200|false|fr",
        )
        val restored = AutoSortFrozen.decode(AutoSortFrozen.encode(rows), "p1|all")
        assertThat(restored).isEqualTo(rows)
        assertThat(restored!!.ids.keys).containsExactly("auto:general", "auto:sports").inOrder()
        assertThat(AutoSortFrozen.decode(AutoSortFrozen.encode(rows), "p2|all")).isNull()
        assertThat(AutoSortFrozen.decode("not json", "p1|all")).isNull()
    }
}
