package de.maboehm.calarm

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings.System as SystemSettings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val RELEASES = "https://github.com/maboehm/calarm/releases"

@Composable
fun SettingsScreen(state: AppState, version: Int, onBack: () -> Unit) {
    val res = LocalResources.current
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
            s.soundUri?.let { runCatching { RingtoneManager.getRingtone(ctx, Uri.parse(it))?.getTitle(ctx) }.getOrNull() } ?: res.getString(R.string.system_default)
        }
    }
    val pickSound = rememberLauncherForActivityResult(StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val uri = r.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            val playable = uri == null ||
                runCatching { ctx.contentResolver.openAssetFileDescriptor(uri, "r")!!.close() }.isSuccess
            if (playable) set { it.copy(soundUri = uri?.takeIf { u -> u != SystemSettings.DEFAULT_ALARM_ALERT_URI }?.toString()) }
            else Toast.makeText(ctx, res.getString(R.string.sound_unreadable), Toast.LENGTH_LONG).show()
        }
    }

    var choicesOpen by rememberSaveable { mutableStateOf(false) }
    if (choicesOpen) LeadChoicesDialog(s.leadChoices, { choicesOpen = false }) { v -> set { it.copy(leadChoices = v) } }
    var calendarsOpen by rememberSaveable { mutableStateOf(false) }
    if (calendarsOpen) return CalendarsScreen(s, calendars, ::set) { calendarsOpen = false }
    val themes = listOf(res.getString(R.string.theme_system), res.getString(R.string.theme_light), res.getString(R.string.theme_dark))

    Page(res.getString(R.string.settings), onBack) {
            Item(res.getString(R.string.calendars), calendars.filter { CalendarSource.isEnabled(it, s) }.joinToString(", ") { it.name }.ifEmpty { null }) { calendarsOpen = true }
            Item(res.getString(R.string.theme), themes[s.theme]) {
                dialog = {
                    ChoiceDialog(res.getString(R.string.theme), themes, s.theme, { dialog = null }) { choice ->
                        applyTheme(ctx, choice)
                        set { it.copy(theme = choice) }
                    }
                }
            }

            Header(res.getString(R.string.when_to_ring))
            Item(res.getString(R.string.default_time), leadText(res, s.leadMin)) {
                number(res.getString(R.string.minutes_before), s.leadMin, 0..1440) { v -> set { it.copy(leadMin = v) } }
            }
            Item(
                res.getString(R.string.lead_choices),
                (s.leadChoices.sortedDescending().map { minutes(res, it) } + res.getString(R.string.at_start) + res.getString(R.string.other))
                    .joinToString(", "),
            ) { choicesOpen = true }
            Toggle(res.getString(R.string.second_alarm), res.getString(R.string.second_alarm_detail), s.finalAlarm) { v -> set { it.copy(finalAlarm = v) } }
            if (s.finalAlarm) Item(res.getString(R.string.second_alarm_time), leadText(res, s.finalLeadMin)) {
                number(res.getString(R.string.minutes_before), s.finalLeadMin, 0..1440) { v -> set { it.copy(finalLeadMin = v) } }
            }

            Header(res.getString(R.string.automatic_alarms))
            Toggle(res.getString(R.string.every_event), res.getString(R.string.every_event_detail), s.ruleEveryEvent) { v -> set { it.copy(ruleEveryEvent = v) } }
            s.ruleTitles.forEach { text ->
                Item(res.getString(R.string.title_contains_text, text), null, trailing = {
                    IconButton({ set { it.copy(ruleTitles = it.ruleTitles - text) } }) {
                        Icon(painterResource(R.drawable.ic_close), res.getString(R.string.remove_rule))
                    }
                }) {}
            }
            Item(res.getString(R.string.add_title_rule), res.getString(R.string.add_title_rule_detail), trailing = {
                Icon(painterResource(R.drawable.ic_add), null)
            }) {
                dialog = {
                    TextDialog(res.getString(R.string.title_contains), { dialog = null }) { t -> set { it.copy(ruleTitles = (it.ruleTitles + t).distinct()) } }
                }
            }
            Toggle(res.getString(R.string.skip_declined), null, s.skipDeclined) { v -> set { it.copy(skipDeclined = v) } }
            Toggle(res.getString(R.string.skip_unanswered), null, s.skipUnanswered) { v -> set { it.copy(skipUnanswered = v) } }
            Toggle(res.getString(R.string.skip_free), null, s.skipFree) { v -> set { it.copy(skipFree = v) } }

            Header(res.getString(R.string.snooze))
            Item(res.getString(R.string.snooze), duration(res, s.snoozeEarlySec * 1000L)) {
                number(res.getString(R.string.seconds_label), s.snoozeEarlySec, 10..3600) { v -> set { it.copy(snoozeEarlySec = v) } }
            }
            Item(res.getString(R.string.snooze_late), duration(res, s.snoozeLateSec * 1000L)) {
                number(res.getString(R.string.seconds_label), s.snoozeLateSec, 10..3600) { v -> set { it.copy(snoozeLateSec = v) } }
            }
            Item(res.getString(R.string.late_threshold), res.getString(R.string.or_less, minutes(res, s.lateThresholdMin))) {
                number(res.getString(R.string.minutes_before), s.lateThresholdMin, 0..120) { v -> set { it.copy(lateThresholdMin = v) } }
            }

            Header(res.getString(R.string.sound))
            Item(res.getString(R.string.alarm_sound), soundName) {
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
            Toggle(res.getString(R.string.fade_in), null, s.fadeIn) { v -> set { it.copy(fadeIn = v) } }
            Toggle(res.getString(R.string.vibrate), null, s.vibrate) { v -> set { it.copy(vibrate = v) } }
            Item(res.getString(R.string.ring_for), res.getString(R.string.ring_for_detail, minutes(res, s.ringMinutes), minutes(res, s.autoSnoozeMin))) {
                number(res.getString(R.string.minutes_label), s.ringMinutes, 1..60) { v -> set { it.copy(ringMinutes = v) } }
            }
            Item(res.getString(R.string.test_alarm), res.getString(R.string.test_alarm_detail)) {
                scope.launch(Dispatchers.IO) { Engine.scheduleTest(ctx.applicationContext) }
                Toast.makeText(ctx, res.getString(R.string.test_alarm_toast), Toast.LENGTH_SHORT).show()
            }

            Header(res.getString(R.string.about))
            val installed = remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }
            // Calarm has no internet permission, so the browser does the looking.
            Item(res.getString(R.string.check_updates), res.getString(R.string.check_updates_detail, installed)) {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES))) }
                    .onFailure { Toast.makeText(ctx, RELEASES, Toast.LENGTH_LONG).show() }
            }
    }
    dialog?.invoke()
}

@Composable
private fun CalendarsScreen(
    s: Settings, calendars: List<CalendarInfo>, set: ((Settings) -> Settings) -> Unit, onBack: () -> Unit,
) {
    val res = LocalResources.current
    var dialog by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    Page(res.getString(R.string.calendars), onBack) {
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
                        if (!enabled) res.getString(R.string.calendar_hidden) else pref.leadMin?.let { leadText(res, it) } ?: res.getString(R.string.default_time),
                        leading = { Box(Modifier.size(14.dp).clip(CircleShape).background(Color(c.color).copy(alpha = 1f))) },
                        trailing = { Switch(enabled, { save(pref.copy(enabled = it)) }) },
                    ) {
                        dialog = {
                            NumberDialog(
                                res.getString(R.string.minutes_before), pref.leadMin ?: s.leadMin, 0..1440, { dialog = null },
                                onReset = { save(pref.copy(leadMin = null)) },
                            ) { save(pref.copy(leadMin = it)) }
                        }
                    }
                }
            }
    }
    dialog?.invoke()
}

/** A scrolling page below the main screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Page(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val res = LocalResources.current
    BackHandler(onBack = onBack)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), res.getString(R.string.back)) } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()), content = content)
    }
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
                maxLines = 3, overflow = TextOverflow.Ellipsis,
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
    val res = LocalResources.current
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
                supportingText = { Text(res.getString(R.string.range, range.first, range.last)) },
            )
        },
        confirmButton = { TextButton({ onSave(number!!); onClose() }, enabled = number != null) { Text(res.getString(R.string.save)) } },
        dismissButton = {
            Row {
                if (onReset != null) TextButton({ onReset(); onClose() }) { Text(res.getString(R.string.use_default)) }
                TextButton(onClose) { Text(res.getString(R.string.cancel)) }
            }
        },
    )
}

@Composable
private fun LeadChoicesDialog(choices: List<Int>, onClose: () -> Unit, onChange: (List<Int>) -> Unit) {
    val res = LocalResources.current
    var adding by remember { mutableStateOf(false) }
    if (adding) return NumberDialog(res.getString(R.string.minutes_before), 15, 1..1440, { adding = false }) {
        onChange((choices + it).distinct())
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(res.getString(R.string.lead_choices)) },
        text = {
            Column {
                Text(res.getString(R.string.lead_choices_detail))
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.sortedDescending().forEach { m ->
                        InputChip(true, { onChange(choices - m) }, { Text(minutes(res, m)) }, trailingIcon = {
                            Icon(painterResource(R.drawable.ic_close), res.getString(R.string.remove), Modifier.size(18.dp))
                        })
                    }
                    AssistChip({ adding = true }, { Text(res.getString(R.string.add)) }, leadingIcon = {
                        Icon(painterResource(R.drawable.ic_add), null, Modifier.size(18.dp))
                    })
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text(res.getString(R.string.done)) } },
    )
}

@Composable
private fun ChoiceDialog(title: String, options: List<String>, selected: Int, onClose: () -> Unit, onPick: (Int) -> Unit) {
    val res = LocalResources.current
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            Column {
                options.forEachIndexed { i, name ->
                    Row(
                        Modifier.fillMaxWidth().selectable(i == selected, role = Role.RadioButton) { onClose(); onPick(i) }
                            .padding(vertical = 12.dp),
                        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
                    ) {
                        RadioButton(i == selected, null)
                        Text(name, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClose) { Text(res.getString(R.string.cancel)) } },
    )
}

@Composable
private fun TextDialog(title: String, onClose: () -> Unit, onSave: (String) -> Unit) {
    val res = LocalResources.current
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, Modifier.focusRequester(autoFocus()), singleLine = true, supportingText = { Text(res.getString(R.string.case_hint)) }) },
        confirmButton = { TextButton({ onSave(text.trim()); onClose() }, enabled = text.isNotBlank()) { Text(res.getString(R.string.add)) } },
        dismissButton = { TextButton(onClose) { Text(res.getString(R.string.cancel)) } },
    )
}

/** Puts the cursor into a dialog's text field and opens the keyboard. */
@Composable
private fun autoFocus(): FocusRequester {
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); requester.requestFocus() }
    return requester
}
