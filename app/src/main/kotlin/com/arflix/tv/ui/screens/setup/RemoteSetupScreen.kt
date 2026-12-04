package com.arflix.tv.ui.screens.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.repository.IptvPlaylistEntry
import com.arflix.tv.network.UdpDns
import com.arflix.tv.server.PhoneInputServer
import com.arflix.tv.ui.components.PhoneInputPanel
import com.arflix.tv.ui.screens.settings.SettingsViewModel
import com.arflix.tv.ui.screens.settings.splitSettingsEpgInput
import com.arflix.tv.ui.theme.BackgroundDark
import com.arflix.tv.ui.theme.TextPrimary
import kotlinx.coroutines.delay

/**
 * Sends the IPTV source from a phone or PC: the TV runs the existing local page (QR code and
 * address) and saves what comes back exactly like the manual form does.
 */
@Composable
fun RemoteSetupScreen(
    onDone: () -> Unit,
    onManualSetup: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    var received by remember { mutableStateOf(false) }
    val defaultName = stringResource(R.string.remote_setup_default_name)
    LaunchedEffect(received) {
        if (received) {
            delay(1_500)
            onDone()
        }
    }
    Column(
        Modifier.fillMaxSize().background(BackgroundDark).padding(48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.remote_setup_title), color = TextPrimary, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(
            stringResource(if (received) R.string.remote_setup_received else R.string.remote_setup_hint),
            color = TextPrimary.copy(alpha = 0.7f), fontSize = 15.sp, textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 560.dp).padding(top = 10.dp, bottom = 24.dp),
        )
        if (!received) PhoneInputPanel(
            title = stringResource(R.string.remote_setup_title),
            fields = listOf(
                PhoneInputServer.Field(stringResource(R.string.settings_label_playlist_name), defaultName),
                PhoneInputServer.Field(stringResource(R.string.settings_label_server_url)),
                PhoneInputServer.Field(stringResource(R.string.settings_label_username)),
                PhoneInputServer.Field(stringResource(R.string.settings_label_password), secret = true),
                PhoneInputServer.Field(stringResource(R.string.settings_label_epg_sources), multiline = true),
                // Optional DNS servers (e.g. 1.1.1.1), applied like Settings > Custom DNS before the source loads.
                PhoneInputServer.Field(stringResource(R.string.dns_custom_primary)),
                PhoneInputServer.Field(stringResource(R.string.dns_custom_secondary)),
            ),
            onValues = { values ->
                val dns = remoteSetupDns(values)
                val entry = remoteSetupPlaylist(values, defaultName)
                if (entry != null) {
                    // The DNS is applied first, inside the same job, before the source is saved.
                    viewModel.addRemoteIptvPlaylist(entry, dns)
                    received = true
                } else {
                    dns?.let { (primary, secondary) -> viewModel.setCustomDns(primary, secondary) }
                }
            },
            qrSize = 200.dp,
        )
        val manualFocus = remember { FocusRequester() }
        Row(Modifier.padding(top = 28.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            SetupButton(stringResource(R.string.remote_setup_manual), onManualSetup, Modifier.focusRequester(manualFocus))
            SetupButton(stringResource(R.string.remote_setup_skip), onDone)
        }
        LaunchedEffect(Unit) { runCatching { manualFocus.requestFocus() } }
    }
}

/**
 * The phone page's values (name, server or M3U URL, username, password, EPG) as a source, built
 * the way the manual form builds it. Null without an address.
 */
internal fun remoteSetupPlaylist(values: List<String>, defaultName: String, id: String = "list_${java.util.UUID.randomUUID()}"): IptvPlaylistEntry? {
    val url = values.getOrNull(1)?.trim().orEmpty()
    if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return null
    val user = values.getOrNull(2)?.trim().orEmpty()
    val pass = values.getOrNull(3)?.trim().orEmpty()
    val xtream = user.isNotBlank() && pass.isNotBlank()
    val m3u = if (xtream) "$url $user $pass" else url
    val epg = splitSettingsEpgInput(values.getOrNull(4)?.trim().orEmpty().ifBlank { if (xtream) m3u else "" })
    return IptvPlaylistEntry(
        id = id,
        name = values.getOrNull(0)?.trim().orEmpty().ifBlank { defaultName },
        m3uUrl = m3u,
        epgUrl = epg.firstOrNull().orEmpty(),
        enabled = true,
        epgUrls = epg,
    )
}

/**
 * The DNS servers typed on the phone page (fields 5 and 6), or null when DNS 1 is blank or an
 * address is not a valid IPv4: an invalid entry never replaces the current DNS.
 */
internal fun remoteSetupDns(values: List<String>): Pair<String, String>? {
    val primary = values.getOrNull(5)?.trim().orEmpty()
    val secondary = values.getOrNull(6)?.trim().orEmpty()
    if (!UdpDns.isValidIpv4(primary)) return null
    if (secondary.isNotEmpty() && !UdpDns.isValidIpv4(secondary)) return null
    return primary to secondary
}

@Composable
private fun SetupButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    Text(
        label,
        color = if (focused) Color.Black else TextPrimary,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) Color.White else Color.Transparent, RoundedCornerShape(50))
            .border(1.dp, TextPrimary.copy(alpha = if (focused) 0f else 0.4f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
    )
}
