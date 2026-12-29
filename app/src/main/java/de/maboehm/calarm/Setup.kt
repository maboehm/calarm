package de.maboehm.calarm

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun Welcome(onChange: () -> Unit) {
    val ctx = LocalContext.current
    var denied by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        denied = it[Manifest.permission.READ_CALENDAR] != true
        onChange()
    }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(32.dp),
            Arrangement.Center, Alignment.CenterHorizontally,
        ) {
            Icon(painterResource(R.drawable.ic_alarm), null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(24.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.welcome),
                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(32.dp))
            Button({ ask.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.POST_NOTIFICATIONS)) }) {
                Text(stringResource(R.string.allow_access))
            }
            if (denied) TextButton({ ctx.startActivity(appSettings(ctx)) }) { Text(stringResource(R.string.open_app_settings)) }
        }
    }
}

fun appSettings(ctx: Context) =
    Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))

/** The first thing that would keep alarms from getting through, with the screen that fixes it. Call off the main thread. */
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
        // "Display over other apps" also works (see RingService), so don't nag anyone who chose that.
        !nm.canUseFullScreenIntent() && !SystemSettings.canDrawOverlays(ctx) ->
            res.getString(R.string.problem_lock_screen) to
                Intent(SystemSettings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, forApp)
        audio.getStreamVolume(android.media.AudioManager.STREAM_ALARM) == 0 ->
            res.getString(R.string.problem_volume) to Intent(SystemSettings.ACTION_SOUND_SETTINGS)
        CalendarSource.canRead(ctx) && CalendarSource.calendars(ctx).isEmpty() ->
            res.getString(R.string.problem_no_calendars) to Intent(SystemSettings.ACTION_SYNC_SETTINGS)
        else -> null
    }
}
