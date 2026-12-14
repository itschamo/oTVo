package com.arflix.tv.ui.screens.tv.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.arflix.tv.R
import com.arflix.tv.data.repository.SportsReminder
import com.arflix.tv.data.repository.SportsReminders

private val ReminderPanel = Color(0xFF0D0F14).copy(alpha = 0.96f)
private val ReminderShape = RoundedCornerShape(12.dp)
private const val OSD_TIMEOUT_MS = 15_000L
private val OK_KEYS = setOf(Key.Enter, Key.DirectionCenter, Key.NumPadEnter)

/** Small bell on a card or the Sports Hero when the match has an active reminder. */
@Composable
internal fun ReminderBell(modifier: Modifier = Modifier) {
    Icon(Icons.Default.NotificationsActive, stringResource(R.string.sports_reminder_active), tint = Color.White,
        modifier = modifier.background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(50)).padding(3.dp).size(12.dp))
}

/** One focusable line of the reminder dialog / OSD; white when focused, like the Sports picker. */
@Composable
private fun ReminderOption(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, accent: Boolean = false) {
    var focused by remember { mutableStateOf(false) }
    Text(label, color = if (focused) Color.Black else if (accent) LiveColors.LiveRed else LiveColors.Fg, fontSize = 14.sp,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = modifier.onFocusChanged { focused = it.isFocused }
            .background(if (focused) Color.White else Color.Transparent, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp))
}

@Composable
private fun offsetLabel(minutes: Int, source: String): String = when {
    minutes == 0 -> stringResource(if (source == SportsReminders.SOURCE_EPG) R.string.epg_reminder_at_start else R.string.sports_reminder_at_start)
    minutes % 60 == 0 -> stringResource(R.string.sports_reminder_hours_before, minutes / 60)
    else -> stringResource(R.string.sports_reminder_minutes_before, minutes)
}

/** Long OK on an upcoming match: quick delays, D-pad only, plus cancel when one is already set. */
@Composable
internal fun SportsReminderDialog(event: SportsGuideEvent, onDismiss: () -> Unit) {
    val channel = (event.channels + event.possibleChannels).firstOrNull()
    ReminderDialog(SportsReminder(event.id, event.title, event.programme.startUtcMillis, 0, channel?.id, channel?.name), onDismiss)
}

/** OK on an upcoming programme of the TV guide: same dialog, the reminder opens its channel. */
@Composable
internal fun EpgReminderDialog(channel: EnrichedChannel, program: com.arflix.tv.data.model.IptvProgram, onDismiss: () -> Unit) {
    ReminderDialog(SportsReminder(SportsReminders.epgId(channel.id, program.startUtcMillis), program.title,
        program.startUtcMillis, 0, channel.id, channel.name, SportsReminders.SOURCE_EPG), onDismiss)
}

/** Quick delays for [target] (its offset is replaced by the chosen one), plus cancel when one is already set. */
@Composable
private fun ReminderDialog(target: SportsReminder, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val existing = SportsReminders.active.collectAsState().value[target.id]
    val now = System.currentTimeMillis()
    // A delay whose moment is already past is not offered.
    val offsets = SportsReminders.OFFSETS_MIN.filter { target.startMs - it * 60_000L > now }
    Dialog(onDismissRequest = onDismiss) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
        // The long press that opened the dialog is still held: its repeats and its release must not pick a delay.
        var armed by remember { mutableStateOf(false) }
        Column(Modifier.onPreviewKeyEvent { key ->
            if (armed || key.key !in OK_KEYS) false
            else if (key.type == KeyEventType.KeyDown && key.nativeKeyEvent.repeatCount == 0) { armed = true; false }
            else true
        }.width(300.dp).background(ReminderPanel, ReminderShape).border(1.dp, LiveColors.DividerStrong, ReminderShape).padding(12.dp)) {
            Text(stringResource(R.string.sports_reminder_title), color = LiveColors.FgDim, fontSize = 12.sp, modifier = Modifier.padding(start = 12.dp))
            Text(target.title, color = LiveColors.Fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = if (target.channelName == null) 8.dp else 0.dp))
            target.channelName?.let {
                Text(it, color = LiveColors.FgDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp))
            }
            offsets.forEachIndexed { index, minutes ->
                ReminderOption(offsetLabel(minutes, target.source) + if (existing?.offsetMin == minutes) "  ✓" else "", onClick = {
                    requestNotificationPermission(context)
                    SportsReminders.set(context, target.copy(offsetMin = minutes))
                    onDismiss()
                }, modifier = Modifier.fillMaxWidth().then(if (index == 0) Modifier.focusRequester(first) else Modifier))
            }
            if (existing != null) ReminderOption(stringResource(R.string.sports_reminder_cancel), accent = true, onClick = {
                SportsReminders.cancel(context, target.id)
                onDismiss()
            }, modifier = Modifier.fillMaxWidth().then(if (offsets.isEmpty()) Modifier.focusRequester(first) else Modifier))
        }
    }
}

/** Android 13+: notifications need consent; asked once, when the first reminder is set. */
private fun requestNotificationPermission(context: android.content.Context) {
    if (android.os.Build.VERSION.SDK_INT < 33) return
    val activity = context as? android.app.Activity ?: (context as? android.content.ContextWrapper)?.baseContext as? android.app.Activity ?: return
    if (activity.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
        activity.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 0)
    }
}

/**
 * The reminder that fired while oTVo is on screen: a floating panel at the top right with Watch
 * and Dismiss, closed after 15 s. A focusable popup: the screen under it keeps its focus.
 */
@Composable
fun SportsReminderOsd(onWatch: (String) -> Unit) {
    val reminder by SportsReminders.due.collectAsState()
    val current = reminder ?: return
    fun close() { SportsReminders.due.value = null }
    LaunchedEffect(current) {
        kotlinx.coroutines.delay(OSD_TIMEOUT_MS)
        if (SportsReminders.due.value == current) close()
    }
    val context = LocalContext.current
    val time = remember(current) { android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(current.startMs)) }
    Popup(alignment = Alignment.TopEnd, onDismissRequest = ::close, properties = PopupProperties(focusable = true)) {
        val first = remember { FocusRequester() }
        LaunchedEffect(current) { withFrameNanos { }; runCatching { first.requestFocus() } }
        Column(Modifier.padding(24.dp).width(340.dp).background(ReminderPanel, ReminderShape)
            .border(1.dp, LiveColors.DividerStrong, ReminderShape).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ReminderBell()
                Text(listOfNotNull(current.channelName, stringResource(R.string.sports_reminder_starts_at, time)).joinToString(" · "),
                    color = LiveColors.FgDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp))
            }
            Text(current.title, color = LiveColors.Fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                current.channelId?.let { channel ->
                    ReminderOption(stringResource(R.string.sports_reminder_watch), onClick = { close(); onWatch(channel) },
                        modifier = Modifier.focusRequester(first))
                }
                ReminderOption(stringResource(R.string.sports_reminder_dismiss), onClick = ::close,
                    modifier = if (current.channelId == null) Modifier.focusRequester(first) else Modifier)
            }
        }
    }
}
