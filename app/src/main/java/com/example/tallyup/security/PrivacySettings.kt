package com.example.tallyup.security

import android.widget.Toast
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.TallyApp
import kotlinx.coroutines.launch

/**
 * The switch for "real data only when the phone was unlocked with your fingerprint". Not drawn while the demo
 * is showing, so whoever sees the demo cannot find or switch off the setting.
 */
@Composable
fun PrivacySettings() {
    if (Vault.showingDemo) return
    val context = LocalContext.current
    val app = context.applicationContext as TallyApp
    val scope = rememberCoroutineScope()
    val on by app.settings.biometricGate.collectAsStateWithLifecycle(initialValue = false)

    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = { Text("Fingerprint unlock privacy") },
        supportingContent = {
            Text(
                "Phone unlocked with your fingerprint: real data. Unlocked with PIN, pattern or password: " +
                    "a small demo account. Needs Android 11+ and a screen lock."
            )
        },
        trailingContent = {
            Switch(checked = on, onCheckedChange = { target ->
                if (target && !UnlockDetector.canEnable(context)) {
                    Toast.makeText(context, "Needs Android 11 or newer and a screen lock with a fingerprint.", Toast.LENGTH_LONG).show()
                } else {
                    scope.launch { app.settings.setBiometricGate(target) }
                }
            })
        }
    )
}
