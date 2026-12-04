package com.arflix.tv.ui.screens.setup

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** First-launch QR page: optional DNS servers after the IPTV source fields. */
class RemoteSetupDnsTest {

    private fun values(dns1: String, dns2: String = "") = listOf("", "http://host:8080", "me", "pw", "", dns1, dns2)

    @Test
    fun validServersAreReturned() {
        assertThat(remoteSetupDns(values(" 1.1.1.1 "))).isEqualTo("1.1.1.1" to "")
        assertThat(remoteSetupDns(values("9.9.9.9", "8.8.8.8"))).isEqualTo("9.9.9.9" to "8.8.8.8")
    }

    @Test
    fun blankOrInvalidServersChangeNothing() {
        assertThat(remoteSetupDns(values(""))).isNull()
        assertThat(remoteSetupDns(values("dns.google"))).isNull()
        assertThat(remoteSetupDns(values("1.1.1.1", "999.1.1.1"))).isNull()
        // Pages sent by an older form (no DNS fields) still work.
        assertThat(remoteSetupDns(listOf("", "http://host:8080", "me", "pw", ""))).isNull()
    }
}
