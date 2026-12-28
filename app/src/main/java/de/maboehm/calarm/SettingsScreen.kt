package de.maboehm.calarm

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings.System as SystemSettings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(state: AppState, version: Int, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = state.settings
    fun set(change: (Settings) -> Settings) = scope.change(ctx) { it.copy(settings = change(it.settings)) }
    var dialog by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    fun number(title: String, value: Int, range: IntRange, save: (Int) -> Unit) {
        dialog = { NumberDialog(title, value, range, { dialog = null }, onSave = save) }
    }
    val calendars by produceState(emptyList<CalendarInfo>(), version) {
        value = withContext(Dispatchers.IO) { runCatching { CalendarSource.calendars(ctx) }.getOrDefault(emptyList()) }
    }
    val soundName by produceState("", s.soundUri) {
        value = withContext(Dispatchers.IO) {
            s.soundUri?.let { runCatching { RingtoneManager.getRingtone(ctx, Uri.parse(it))?.getTitle(ctx) }.getOrNull() } ?: "System default"
        }
    }
    val pickSound = rememberLauncherForActivityResult(StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val uri = r.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            val playable = uri == null ||
                runCatching { ctx.contentResolver.openAssetFileDescriptor(uri, "r")!!.close() }.isSuccess
            if (playable) set { it.copy(soundUri = uri?.takeIf { u -> u != SystemSettings.DEFAULT_ALARM_ALERT_URI }?.toString()) }
            else Toast.makeText(ctx, "Calarm can't access this file. Please pick another sound.", Toast.LENGTH_LONG).show()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), "Back") } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            Header("When to ring")
            Item("Default time", leadText(s.leadMin)) {
                number("Minutes before start", s.leadMin, 0..1440) { v -> set { it.copy(leadMin = v) } }
            }
            Toggle("Second alarm", "Rings again shortly before the start", s.finalAlarm) { v -> set { it.copy(finalAlarm = v) } }
            if (s.finalAlarm) Item("Second alarm time", leadText(s.finalLeadMin)) {
                number("Minutes before start", s.finalLeadMin, 0..1440) { v -> set { it.copy(finalLeadMin = v) } }
            }

            Header("Automatic alarms")
            Toggle("Every event", "Turn on alarms for all events", s.ruleEveryEvent) { v -> set { it.copy(ruleEveryEvent = v) } }
            s.ruleTitles.forEach { text ->
                Item("Title contains “$text”", null, trailing = {
                    IconButton({ set { it.copy(ruleTitles = it.ruleTitles - text) } }) {
                        Icon(painterResource(R.drawable.ic_close), "Remove rule")
                    }
                }) {}
            }
            Item("Add title rule", "Turn on alarms for events with a certain text in the title", trailing = {
                Icon(painterResource(R.drawable.ic_add), null)
            }) {
                dialog = {
                    TextDialog("Title contains", { dialog = null }) { t -> set { it.copy(ruleTitles = (it.ruleTitles + t).distinct()) } }
                }
            }
            Toggle("Skip declined events", null, s.skipDeclined) { v -> set { it.copy(skipDeclined = v) } }
            Toggle("Skip unanswered invitations", null, s.skipUnanswered) { v -> set { it.copy(skipUnanswered = v) } }
            Toggle("Skip events marked as free", null, s.skipFree) { v -> set { it.copy(skipFree = v) } }

            Header("Snooze")
            Item("Snooze", duration(s.snoozeEarlySec * 1000L)) {
                number("Seconds", s.snoozeEarlySec, 10..3600) { v -> set { it.copy(snoozeEarlySec = v) } }
            }
            Item("Snooze close to the start", duration(s.snoozeLateSec * 1000L)) {
                number("Seconds", s.snoozeLateSec, 10..3600) { v -> set { it.copy(snoozeLateSec = v) } }
            }
            Item("Close to the start means", "${minutes(s.lateThresholdMin)} or less") {
                number("Minutes before start", s.lateThresholdMin, 0..120) { v -> set { it.copy(lateThresholdMin = v) } }
            }

            Header("Sound")
            Item("Alarm sound", soundName) {
                pickSound.launch(
                    Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, SystemSettings.DEFAULT_ALARM_ALERT_URI)
                        .putExtra(
                            RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                            s.soundUri?.let(Uri::parse) ?: SystemSettings.DEFAULT_ALARM_ALERT_URI,
                        )
                )
            }
            Toggle("Gradually increase volume", null, s.fadeIn) { v -> set { it.copy(fadeIn = v) } }
            Toggle("Vibrate", null, s.vibrate) { v -> set { it.copy(vibrate = v) } }
            Item("Ring for", "${minutes(s.ringMinutes)}, then pause for ${minutes(s.autoSnoozeMin)} and ring again") {
                number("Minutes", s.ringMinutes, 1..60) { v -> set { it.copy(ringMinutes = v) } }
            }
            Item("Test alarm", "Rings in 5 seconds. Lock the phone to see the full screen") {
                scope.launch(Dispatchers.IO) { Engine.scheduleTest(ctx.applicationContext) }
                Toast.makeText(ctx, "Ringing in 5 seconds", Toast.LENGTH_SHORT).show()
            }

            Header("Calendars")
            calendars.groupBy { it.account }.forEach { (account, list) ->
                Text(
                    account, Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                list.forEach { c ->
                    val pref = s.calendars[c.key] ?: CalendarPref()
                    fun save(p: CalendarPref) = set { it.copy(calendars = it.calendars + (c.key to p)) }
                    val enabled = CalendarSource.isEnabled(c, s)
                    Item(
                        c.name,
                        if (!enabled) "Hidden, never rings" else pref.leadMin?.let(::leadText) ?: "Default time",
                        leading = { Box(Modifier.size(14.dp).clip(CircleShape).background(Color(c.color).copy(alpha = 1f))) },
                        trailing = { Switch(enabled, { save(pref.copy(enabled = it)) }) },
                    ) {
                        dialog = {
                            NumberDialog(
                                "Minutes before start", pref.leadMin ?: s.leadMin, 0..1440, { dialog = null },
                                onReset = { save(pref.copy(leadMin = null)) },
                            ) { save(pref.copy(leadMin = it)) }
                        }
                    }
                }
            }
            Text(
                "Calarm ${ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName}", Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    dialog?.invoke()
}

@Composable
private fun Header(text: String) = Text(
    text, Modifier.padding(start = 16.dp, top = 24.dp, bottom = 4.dp),
    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
)

@Composable
private fun Item(
    title: String, detail: String?,
    leading: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) Text(
                detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        trailing?.invoke()
    }
}

@Composable
private fun Toggle(title: String, detail: String?, value: Boolean, onChange: (Boolean) -> Unit) =
    Item(title, detail, trailing = { Switch(value, onChange) }) { onChange(!value) }

@Composable
fun NumberDialog(
    title: String, value: Int, range: IntRange, onClose: () -> Unit, onReset: (() -> Unit)? = null, onSave: (Int) -> Unit,
) {
    // Opens with the old value selected, so typing replaces it.
    var text by remember { mutableStateOf(TextFieldValue("$value", TextRange(0, "$value".length))) }
    val number = text.text.toIntOrNull()?.takeIf { it in range }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                text, { text = it }, Modifier.focusRequester(autoFocus()), singleLine = true, isError = number == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                supportingText = { Text("${range.first} to ${range.last}") },
            )
        },
        confirmButton = { TextButton({ onSave(number!!); onClose() }, enabled = number != null) { Text("Save") } },
        dismissButton = {
            Row {
                if (onReset != null) TextButton({ onReset(); onClose() }) { Text("Use default") }
                TextButton(onClose) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun TextDialog(title: String, onClose: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, Modifier.focusRequester(autoFocus()), singleLine = true, supportingText = { Text("Upper and lower case don't matter") }) },
        confirmButton = { TextButton({ onSave(text.trim()); onClose() }, enabled = text.isNotBlank()) { Text("Add") } },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}

/** Puts the cursor into a dialog's text field and opens the keyboard. */
@Composable
private fun autoFocus(): FocusRequester {
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); requester.requestFocus() }
    return requester
}
