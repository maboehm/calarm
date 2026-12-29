package de.maboehm.calarm

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.YearMonth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyTheme(this, Engine.state(this).value.settings.theme)
        enableEdgeToEdge()
        setContent { CalarmTheme { App() } }
    }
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

fun CoroutineScope.change(ctx: Context, change: (AppState) -> AppState) {
    launch(Dispatchers.IO) { Engine.update(ctx.applicationContext, change) }
}

private class ScopedChange(val event: Event, val apply: (AppState, Scope) -> AppState)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Main(state: AppState, version: Int, onSettings: () -> Unit) {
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
    val problem by produceState<Pair<String, Intent>?>(null, version) {
        value = withContext(Dispatchers.IO) { runCatching { findProblem(ctx) }.getOrNull() }
    }
    val nothingSetUp = state.overrides.isEmpty() && !state.settings.ruleEveryEvent && state.settings.ruleTitles.isEmpty()

    fun request(event: Event, apply: (AppState, Scope) -> AppState) {
        if (event.recurring) pending = ScopedChange(event, apply)
        else scope.change(ctx) { apply(it, Scope.OCCURRENCE) }
    }
    fun toggle(e: Event) {
        val target = !Planner.isArmed(e, state)
        request(e) { s, sc -> Planner.setArmed(s, e, target, sc) }
    }
    fun setFilter(filter: Filter) = scope.change(ctx) { it.copy(settings = it.settings.copy(filter = filter)) }
    val ui = CalendarUi(state, now, version, { opened = it }, ::toggle)

    fun show(tab: Int) {
        view = tab
        scope.change(ctx) { it.copy(settings = it.settings.copy(view = tab)) }
    }
    // In landscape height is scarce, so the tabs go to the side.
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    Row(Modifier.fillMaxSize()) {
        if (landscape) TabRail(view, ::show)
        Scaffold(
            Modifier.weight(1f).consumeWindowInsets(
                if (landscape) WindowInsets.safeDrawing.only(WindowInsetsSides.Start) else WindowInsets(0)
            ),
            topBar = {
                TopAppBar(
                    title = { Text(month.atDay(1).localized(if (month.year == YearMonth.now().year) "LLLL" else "yyyyLLLL")) },
                    actions = {
                        FilterMenu(state.settings.filter) { setFilter(it) }
                        IconButton({ toToday++ }) { Icon(painterResource(R.drawable.ic_today), stringResource(R.string.today)) }
                        IconButton(onSettings) { Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings)) }
                    },
                )
            },
            bottomBar = { if (!landscape) TabBar(view, ::show) },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                val shown = problem
                if (shown != null) {
                    val (text, fix) = shown
                    Banner(text, stringResource(R.string.fix), MaterialTheme.colorScheme.errorContainer) {
                        runCatching { ctx.startActivity(fix) }
                    }
                } else if (nothingSetUp) {
                    Banner(
                        stringResource(R.string.first_steps), stringResource(R.string.settings),
                        MaterialTheme.colorScheme.secondaryContainer, onSettings,
                    )
                }
                // The filter is remembered, so make sure nobody wonders where their events are.
                if (state.settings.filter != Filter.ALL) Banner(
                    filterName(state.settings.filter), stringResource(R.string.show_all),
                    MaterialTheme.colorScheme.secondaryContainer,
                ) { setFilter(Filter.ALL) }
                when (view) {
                    1 -> WeekView(ui, toToday) { month = it }
                    2 -> MonthView(ui, toToday) { month = it }
                    else -> ListView(ui, toToday) { month = it }
                }
            }
        }
    }

    opened?.let { e ->
        // Without the half-open stage, Back always closes the sheet instead of sometimes "shrinking" it first.
        ModalBottomSheet({ opened = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            EventSheet(e, ui, { lead -> request(e) { s, sc -> Planner.setLead(s, e, lead, sc) } })
        }
    }
    pending?.let { p ->
        fun choose(s: Scope) { pending = null; scope.change(ctx) { p.apply(it, s) } }
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(R.string.repeating_event)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(p.event.title)
                    Spacer(Modifier.height(16.dp))
                    FilledTonalButton({ choose(Scope.OCCURRENCE) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.only_this)) }
                    FilledTonalButton({ choose(Scope.SERIES) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.whole_series)) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton({ pending = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private val tabs = listOf(
    R.string.view_list to R.drawable.ic_list,
    R.string.view_week to R.drawable.ic_week,
    R.string.view_month to R.drawable.ic_month,
)

@Composable
private fun TabBar(current: Int, onPick: (Int) -> Unit) = ShortNavigationBar(
    Modifier.heightIn(min = 48.dp), // replaces the default of 64 dp, which has room for labels
) {
    tabs.forEachIndexed { i, (name, icon) ->
        ShortNavigationBarItem(
            selected = current == i, onClick = { onPick(i) },
            icon = { Icon(painterResource(icon), stringResource(name)) }, label = null,
        )
    }
}

@Composable
private fun TabRail(current: Int, onPick: (Int) -> Unit) = NavigationRail(
    containerColor = MaterialTheme.colorScheme.surfaceContainer,
    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start),
) {
    tabs.forEachIndexed { i, (name, icon) ->
        NavigationRailItem(
            selected = current == i, onClick = { onPick(i) },
            icon = { Icon(painterResource(icon), stringResource(name)) }, label = null,
        )
    }
}

@Composable
private fun filterName(filter: Filter) = stringResource(
    when (filter) {
        Filter.ALL -> R.string.filter_all
        Filter.WITH_ALARM -> R.string.filter_with
        Filter.WITHOUT_ALARM -> R.string.filter_without
    }
)

@Composable
private fun FilterMenu(current: Filter, onPick: (Filter) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) {
            Icon(
                painterResource(R.drawable.ic_filter), stringResource(R.string.filter),
                tint = if (current == Filter.ALL) LocalContentColor.current else MaterialTheme.colorScheme.primary,
            )
        }
        DropdownMenu(open, { open = false }) {
            Filter.entries.forEach { filter ->
                DropdownMenuItem(
                    text = { Text(filterName(filter)) },
                    onClick = { open = false; onPick(filter) },
                    modifier = Modifier.semantics { selected = filter == current; role = Role.RadioButton },
                    leadingIcon = { RadioButton(filter == current, null) },
                )
            }
        }
    }
}

@Composable
private fun Banner(text: String, button: String, color: Color, onClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(color),
    ) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f).padding(vertical = 12.dp))
            TextButton(onClick, colors = ButtonDefaults.textButtonColors(contentColor = contentColorFor(color))) { Text(button) }
        }
    }
}
