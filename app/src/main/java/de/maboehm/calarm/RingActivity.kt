package de.maboehm.calarm

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Full-screen alarm, shown over the lock screen. */
class RingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val state by Engine.state(this).collectAsStateWithLifecycle()
            if (state.ringing.isEmpty()) LaunchedEffect(Unit) { finishAndRemoveTask() }
            else CalarmTheme { RingScreen(state, { run { Engine.snooze(it) } }, { run { Engine.dismiss(it) } }) }
        }
    }

    private fun run(work: (android.content.Context) -> Unit) {
        lifecycleScope.launch(Dispatchers.IO) { work(applicationContext) }
    }
}

@Composable
private fun RingScreen(state: AppState, onSnooze: () -> Unit, onDismiss: () -> Unit) {
    val res = LocalResources.current
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(1000); value = System.currentTimeMillis() } }
    val alarms = state.ringing.map { it.alarm }.sortedBy { it.begin }
    Surface(Modifier.fillMaxSize()) {
        val details: @Composable (Modifier) -> Unit = { modifier -> AlarmDetails(alarms, now, modifier) }
        val controls: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier, Arrangement.spacedBy(24.dp, Alignment.CenterVertically)) {
                BigButton(stringResource(R.string.snooze_for, duration(res, Planner.snoozeMillis(state, now))), onSnooze)
                if (state.settings.tapToDismiss) BigButton(stringResource(R.string.dismiss), onDismiss, ButtonDefaults.buttonColors())
                else SlideToDismiss(onDismiss)
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
            // The controls always get their full size. The text scrolls if large fonts leave too little room for it.
            if (maxWidth > maxHeight) Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                details(Modifier.weight(1f).fillMaxHeight())
                controls(Modifier.weight(1f).fillMaxHeight())
            } else Column {
                details(Modifier.weight(1f).fillMaxWidth())
                controls(Modifier.fillMaxWidth().padding(vertical = 16.dp))
            }
        }
    }
}

@Composable
private fun AlarmDetails(alarms: List<Planned>, now: Long, modifier: Modifier) {
    val ctx = LocalContext.current
    val res = LocalResources.current
    Column(modifier.verticalScroll(rememberScrollState()), Arrangement.Center, Alignment.CenterHorizontally) {
        Text(clock(ctx, now), style = MaterialTheme.typography.displayLarge)
        Spacer(Modifier.height(32.dp))
        alarms.take(3).forEach { a ->
            Text(
                alarmTitle(res, a), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center,
                maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(R.string.starts_in_at, startsIn(res, a.begin, now), clock(ctx, a.begin)),
                style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.primary,
            )
            if (a.location.isNotBlank()) Text(
                a.location, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(20.dp))
        }
        if (alarms.size > 3) Text(stringResource(R.string.and_more, alarms.size - 3))
    }
}

@Composable
private fun BigButton(text: String, onClick: () -> Unit, colors: ButtonColors = ButtonDefaults.filledTonalButtonColors()) =
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 72.dp), colors = colors) {
        Text(text, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    }

@Composable
private fun SlideToDismiss(onDismiss: () -> Unit) {
    val res = LocalResources.current
    val scope = rememberCoroutineScope()
    val x = remember { Animatable(0f) }
    var width by remember { mutableIntStateOf(0) }
    val thumb = 72.dp
    val max = (width - with(LocalDensity.current) { thumb.toPx() }).coerceAtLeast(1f)
    Box(
        Modifier.fillMaxWidth().height(thumb).clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .onSizeChanged { width = it.width }
            // Screen readers can't slide, so they get a regular button.
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = res.getString(R.string.dismiss_alarm)
                onClick(res.getString(R.string.dismiss)) { onDismiss(); true }
            },
    ) {
        Text(
            stringResource(R.string.slide_to_dismiss), Modifier.align(Alignment.Center),
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 1f - x.value / max),
            style = MaterialTheme.typography.titleMedium,
        )
        Box(
            Modifier.offset { IntOffset(x.value.roundToInt(), 0) }.size(thumb).padding(6.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .draggable(
                    rememberDraggableState { d -> scope.launch { x.snapTo((x.value + d).coerceIn(0f, max)) } },
                    Orientation.Horizontal,
                    reverseDirection = LocalLayoutDirection.current == LayoutDirection.Rtl,
                    onDragStopped = { if (x.value > max * 0.85f) onDismiss() else x.animateTo(0f) },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_close), null, tint = MaterialTheme.colorScheme.onPrimary)
        }
    }
}
