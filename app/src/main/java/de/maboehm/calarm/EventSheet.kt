package de.maboehm.calarm

import android.content.ContentUris
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventSheet(e: Event, ui: CalendarUi, onLead: (Int) -> Unit) {
    val res = LocalResources.current
    val ctx = LocalContext.current
    val armed = ui.armed(e)
    var custom by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
        Text(e.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        Text(eventTime(ctx, e), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (e.location.isNotBlank()) Text(e.location, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        Spacer(Modifier.height(16.dp))
        when {
            e.allDay -> Text(stringResource(R.string.all_day_no_alarm))
            !ui.canArm(e) -> Text(stringResource(R.string.already_started))
            else -> {
                Row(
                    Modifier.fillMaxWidth().toggleable(armed, role = Role.Switch) { ui.toggle(e) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.alarm), style = MaterialTheme.typography.titleMedium)
                        val next = Planner.planEvent(e, ui.state, ui.now)
                        Text(
                            when {
                                !armed -> stringResource(R.string.off)
                                next.isEmpty() -> stringResource(R.string.already_rang)
                                else -> stringResource(R.string.rings_at, next.joinToString(" + ") { clock(ctx, it.trigger) })
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(armed, null)
                }
                if (armed) FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    val lead = Planner.lead(e, ui.state)
                    Planner.leadChoices(e, ui.state).forEach { m ->
                        FilterChip(m == lead, { onLead(m) }, { Text(if (m == 0) stringResource(R.string.at_start) else minutes(res, m)) })
                    }
                    FilterChip(false, { custom = true }, { Text(stringResource(R.string.other)) })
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
        ) { Text(stringResource(R.string.open_in_calendar)) }
    }
    if (custom) NumberDialog(stringResource(R.string.minutes_before), Planner.lead(e, ui.state), 0..1440, { custom = false }) { onLead(it) }
}
