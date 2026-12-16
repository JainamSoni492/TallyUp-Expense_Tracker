@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.tallyup.quick

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.R
import com.example.tallyup.TallyApp
import kotlinx.coroutines.launch

/** Settings block for the lock-screen / notification / tile / shortcut ways of adding an expense. */
@Composable
fun QuickExpenseSettings() {
    val context = LocalContext.current
    val app = context.applicationContext as TallyApp
    val scope = rememberCoroutineScope()
    val enabled by app.settings.quickNotification.collectAsStateWithLifecycle(initialValue = false)
    var blocked by remember { mutableStateOf(false) }

    fun turnOn() {
        scope.launch {
            app.settings.setQuickNotification(true)
            QuickNotifications.show(context)
            blocked = !NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) turnOn() else {
            blocked = true
            Toast.makeText(context, "Allow notifications to use the lock-screen shortcut.", Toast.LENGTH_LONG).show()
        }
    }

    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = { Text("Quick Expense notification") },
        supportingContent = { Text("A silent notification with Expense, Income and a type-it box. Works from the lock screen after you unlock.") },
        trailingContent = {
            Switch(checked = enabled, onCheckedChange = { on ->
                if (!on) {
                    scope.launch { app.settings.setQuickNotification(false); QuickNotifications.hide(context) }
                } else if (!QuickNotifications.canPost(context)) {
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else turnOn()
            })
        }
    )
    if (enabled && (blocked || !NotificationManagerCompat.from(context).areNotificationsEnabled())) {
        Text(
            "Notifications are turned off for TallyUp in system settings, so nothing is shown.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { context.startActivity(QuickExpenseActivity.intent(context, income = false)) }, modifier = Modifier.weight(1f)) {
                Text("Try it now")
            }
            OutlinedButton(onClick = {
                val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try { context.startActivity(i) } catch (e: Exception) { }
            }, modifier = Modifier.weight(1f)) { Text("Notification settings") }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            OutlinedButton(onClick = {
                val sbm = context.getSystemService(StatusBarManager::class.java)
                sbm.requestAddTileService(
                    ComponentName(context, QuickTileService::class.java), "Quick expense",
                    Icon.createWithResource(context, R.drawable.ic_quick_add), context.mainExecutor
                ) { result ->
                    val ok = result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                        result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                    if (!ok) Toast.makeText(context, "Tile not added. Add it from the Quick Settings edit screen.", Toast.LENGTH_LONG).show()
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Add Quick Settings tile") }
        }
        Text(
            "On the lock screen: pull down the notification shade, tap Expense, unlock, and the entry screen opens directly. " +
                "Android does not allow any app to save or show its own screen above a locked phone without unlocking.\n" +
                "Also: long-press the app icon for Add expense / Add income" +
                (if (Build.VERSION.SDK_INT < 33) ", and edit your Quick Settings to add the \"Quick expense\" tile." else "."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
