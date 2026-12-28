package de.maboehm.calarm

import android.Manifest
import android.app.NotificationManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.provider.Settings as SystemSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CalarmTheme { App() } }
    }
}

/** What the views need to show events and react to taps. */
class CalendarUi(
    val state: AppState,
    val now: Long,
    /** Changes whenever events have to be read again. */
    val version: Int,
    val open: (Event) -> Unit,
    val toggle: (Event) -> Unit,
) {
    fun armed(e: Event) = Planner.isArmed(e, state)
    fun canArm(e: Event) = !e.allDay && !e.canceled && e.begin > now
}

/** Loads the events of whole days [from] until (excluding) [to] and keeps them up to date. */
@Composable
fun rememberEvents(ui: CalendarUi, from: LocalDate, to: LocalDate): List<Event> {
    val ctx = LocalContext.current
    val events by produceState(emptyList<Event>(), from, to, ui.version, ui.state.settings.calendars) {
        val zone = ZoneId.systemDefault()
        value = withContext(Dispatchers.IO) {
            runCatching {
                CalendarSource.events(
                    ctx, from.atStartOfDay(zone).toInstant().toEpochMilli(),
                    to.atStartOfDay(zone).toInstant().toEpochMilli(), ui.state.settings,
                )
            }.getOrNull().orEmpty().filter { !it.canceled && it.firstDay(zone) < to && it.lastDay(zone) >= from }
        }
    }
    return events
}

@Composable
private fun App() {
    val ctx = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    var permitted by remember { mutableStateOf(CalendarSource.hasPermission(ctx)) }
    LifecycleResumeEffect(Unit) {
        permitted = CalendarSource.hasPermission(ctx)
        version++
        onPauseOrDispose { }
    }
    if (!permitted) return Welcome { permitted = CalendarSource.hasPermission(ctx) }

    DisposableEffect(Unit) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { version++ }
        }
        ctx.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
        onDispose { ctx.contentResolver.unregisterContentObserver(observer) }
    }
    LaunchedEffect(version) {
        delay(300) // syncs report many changes in a row
        withContext(Dispatchers.IO) { Engine.reconcile(ctx.applicationContext) }
    }

    val state by Engine.state(ctx).collectAsStateWithLifecycle()
    val ringing = state.ringing.isNotEmpty()
    LifecycleResumeEffect(ringing) {
        if (ringing) ctx.startActivity(Intent(ctx, RingActivity::class.java))
        onPauseOrDispose { }
    }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    if (settingsOpen) SettingsScreen(state, version) { settingsOpen = false } else Main(state, version) { settingsOpen = true }
}

@Composable
private fun Welcome(onChange: () -> Unit) {
    val res = LocalResources.current
    val ctx = LocalContext.current
    var denied by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        denied = it[Manifest.permission.READ_CALENDAR] != true
        onChange()
    }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(32.dp),
            Arrangement.Center, Alignment.CenterHorizontally,
        ) {
            Icon(painterResource(R.drawable.ic_alarm), null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(24.dp))
            Text("Calarm", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(12.dp))
            Text(
                res.getString(R.string.welcome),
                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(32.dp))
            Button({ ask.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.POST_NOTIFICATIONS)) }) {
                Text(res.getString(R.string.allow_access))
            }
            if (denied) TextButton({ ctx.startActivity(appSettings(ctx)) }) { Text(res.getString(R.string.open_app_settings)) }
        }
    }
}

fun appSettings(ctx: Context) =
    Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))

/** The first thing that would keep alarms from getting through, with the screen that fixes it. */
fun findProblem(ctx: Context): Pair<String, Intent>? {
    val res = ctx.resources
    val nm = ctx.getSystemService(NotificationManager::class.java)
    val audio = ctx.getSystemService(android.media.AudioManager::class.java)
    val forApp = Uri.fromParts("package", ctx.packageName, null)
    val notificationSettings = Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(SystemSettings.EXTRA_APP_PACKAGE, ctx.packageName)
    return when {
        !nm.areNotificationsEnabled() ||
            nm.getNotificationChannel(Notifications.RING_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE ->
            res.getString(R.string.problem_notifications) to notificationSettings
        !nm.canUseFullScreenIntent() ->
            res.getString(R.string.problem_lock_screen) to
                Intent(SystemSettings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, forApp)
        audio.getStreamVolume(android.media.AudioManager.STREAM_ALARM) == 0 ->
            res.getString(R.string.problem_volume) to Intent(SystemSettings.ACTION_SOUND_SETTINGS)
        else -> null
    }
}

fun CoroutineScope.change(ctx: Context, change: (AppState) -> AppState) {
    launch(Dispatchers.IO) { Engine.update(ctx.applicationContext, change) }
}

private class ScopedChange(val event: Event, val apply: (AppState, Scope) -> AppState)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Main(state: AppState, version: Int, onSettings: () -> Unit) {
    val res = LocalResources.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(MINUTE - value % MINUTE + 50) }
    }
    var month by remember { mutableStateOf(YearMonth.now()) }
    var view by rememberSaveable { mutableIntStateOf(state.settings.view) }
    var toToday by remember { mutableIntStateOf(0) }
    var opened by remember { mutableStateOf<Event?>(null) }
    var pending by remember { mutableStateOf<ScopedChange?>(null) }
    val problem = remember(version) { findProblem(ctx) }

    fun request(event: Event, apply: (AppState, Scope) -> AppState) {
        if (event.recurring) pending = ScopedChange(event, apply)
        else scope.change(ctx) { apply(it, Scope.OCCURRENCE) }
    }
    fun toggle(e: Event) {
        val target = !Planner.isArmed(e, state)
        request(e) { s, sc -> Planner.setArmed(s, e, target, sc) }
    }
    val ui = CalendarUi(state, now, version, { opened = it }, ::toggle)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(month.atDay(1).localized(if (month.year == YearMonth.now().year) "LLLL" else "yyyyLLLL")) },
                actions = {
                    IconButton({ toToday++ }) { Icon(painterResource(R.drawable.ic_today), res.getString(R.string.today)) }
                    IconButton(onSettings) { Icon(painterResource(R.drawable.ic_settings), res.getString(R.string.settings)) }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                listOf(res.getString(R.string.view_list) to R.drawable.ic_list, res.getString(R.string.view_week) to R.drawable.ic_week, res.getString(R.string.view_month) to R.drawable.ic_month)
                    .forEachIndexed { i, (name, icon) ->
                        NavigationBarItem(
                            selected = view == i,
                            onClick = { view = i; scope.change(ctx) { it.copy(settings = it.settings.copy(view = i)) } },
                            icon = { Icon(painterResource(icon), null) },
                            label = { Text(name) },
                        )
                    }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            problem?.let { (text, fix) ->
                Card(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(MaterialTheme.colorScheme.errorContainer),
                ) {
                    Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(text, Modifier.weight(1f).padding(vertical = 12.dp))
                        TextButton({ runCatching { ctx.startActivity(fix) } }) { Text(res.getString(R.string.fix)) }
                    }
                }
            }
            when (view) {
                1 -> WeekView(ui, toToday) { month = it }
                2 -> MonthView(ui, toToday) { month = it }
                else -> ListView(ui, toToday) { month = it }
            }
        }
    }

    opened?.let { e ->
        ModalBottomSheet({ opened = null }) {
            // The sheet misses the Back button (not the gesture) once something inside it has focus.
            val back = Modifier.onPreviewKeyEvent {
                (it.key == Key.Back).also { isBack -> if (isBack && it.type == KeyEventType.KeyUp) opened = null }
            }
            EventSheet(e, ui, back, { lead -> request(e) { s, sc -> Planner.setLead(s, e, lead, sc) } })
        }
    }
    pending?.let { p ->
        fun choose(s: Scope) { pending = null; scope.change(ctx) { p.apply(it, s) } }
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(res.getString(R.string.repeating_event)) },
            text = {
                Column {
                    Text(p.event.title)
                    Spacer(Modifier.height(16.dp))
                    FilledTonalButton({ choose(Scope.OCCURRENCE) }, Modifier.fillMaxWidth()) { Text(res.getString(R.string.only_this)) }
                    FilledTonalButton({ choose(Scope.SERIES) }, Modifier.fillMaxWidth()) { Text(res.getString(R.string.whole_series)) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton({ pending = null }) { Text(res.getString(R.string.cancel)) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EventSheet(e: Event, ui: CalendarUi, modifier: Modifier, onLead: (Int?) -> Unit) {
    val res = LocalResources.current
    val ctx = LocalContext.current
    val zone = ZoneId.systemDefault()
    val multiDay = e.firstDay(zone) != e.lastDay(zone)
    val day = e.firstDay(zone).localized("EEEEdMMMM") +
        if (multiDay && e.allDay) " – " + e.lastDay(zone).localized("EEEEdMMMM") else ""
    val endDay = if (multiDay) e.lastDay(zone).localized("EEEEdMMMM") + ", " else ""
    val armed = ui.armed(e)
    val own = Planner.ownLead(e, ui.state)
    var custom by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
        Text(e.title, style = MaterialTheme.typography.headlineSmall)
        Text(
            if (e.allDay) res.getString(R.string.day_all_day, day) else "$day, ${clock(ctx, e.begin)} – $endDay${clock(ctx, e.end)}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (e.location.isNotBlank()) Text(e.location, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        Spacer(Modifier.height(16.dp))
        when {
            e.allDay -> Text(res.getString(R.string.all_day_no_alarm))
            !ui.canArm(e) -> Text(res.getString(R.string.already_started))
            else -> {
                Row(
                    Modifier.fillMaxWidth().clickable { ui.toggle(e) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(res.getString(R.string.alarm), style = MaterialTheme.typography.titleMedium)
                        val next = Planner.planEvent(e, ui.state, ui.now)
                        Text(
                            when {
                                !armed -> res.getString(R.string.off)
                                next.isEmpty() -> res.getString(R.string.already_rang)
                                else -> res.getString(R.string.rings_at, next.joinToString(" + ") { clock(ctx, it.trigger) })
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(armed, { ui.toggle(e) })
                }
                if (armed) Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(own == null, { onLead(null) }, { Text(res.getString(R.string.default_lead, minutes(res, Planner.inheritedLead(e, ui.state)))) })
                    (listOf(0, 1, 5, 10, 15, 30, 60) + listOfNotNull(own)).distinct().sorted().forEach { m ->
                        FilterChip(own == m, { onLead(m) }, { Text(if (m == 0) res.getString(R.string.at_start) else minutes(res, m)) })
                    }
                    FilterChip(false, { custom = true }, { Text(res.getString(R.string.other)) })
                }
            }
        }
        TextButton(
            {
                val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.eventId)
                runCatching {
                    ctx.startActivity(
                        Intent(Intent.ACTION_VIEW, uri)
                            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin)
                            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end)
                    )
                }
            },
            Modifier.align(Alignment.End),
        ) { Text(res.getString(R.string.open_in_calendar)) }
    }
    if (custom) NumberDialog(res.getString(R.string.minutes_before), own ?: Planner.lead(e, ui.state), 0..1440, { custom = false }) { onLead(it) }
}
