package com.example.tallyup

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.tallyup.data.DemoData
import com.example.tallyup.quick.QuickNotifications
import com.example.tallyup.security.UnlockDetector
import com.example.tallyup.security.Vault
import com.example.tallyup.ui.MainViewModel
import com.example.tallyup.ui.TallyRoot
import com.example.tallyup.ui.TallyTheme
import com.example.tallyup.util.PlaceRefiner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // If the user turned the Quick Expense notification on, make sure it is actually showing.
        lifecycleScope.launch {
            val app = application as TallyApp
            if (app.settings.quickNotification.first()) QuickNotifications.show(app)
        }
        if (!Vault.decided) Vault.set(Vault.State.CHECKING)
        setContent {
            val state by Vault.state.collectAsStateWithLifecycle()
            if (state == Vault.State.CHECKING) {
                // Blank for a split second until the unlock method is known; no prompt, nothing to touch.
                TallyTheme(themeMode = 0) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {}
                }
            } else {
                // One view model per mode, so the real and the demo data never share state.
                key(state) {
                    val vm: MainViewModel = viewModel(key = state.name)
                    val theme by vm.theme.collectAsStateWithLifecycle()
                    TallyTheme(themeMode = theme) {
                        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            TallyRoot(vm)
                        }
                    }
                }
            }
        }
    }

    /** Every time the app comes to the front: real data if the phone was unlocked with a fingerprint, else the demo. */
    override fun onStart() {
        super.onStart()
        UnlockDetector.register(this)
        val app = application as TallyApp
        lifecycleScope.launch {
            val target = if (!app.settings.biometricGate.first()) {
                Vault.State.REAL // privacy mode off (the default): nothing changes
            } else if (withContext(Dispatchers.IO) { UnlockDetector.unlockedWithFingerprint() }) {
                Vault.State.REAL
            } else {
                Vault.State.DEMO
            }
            if (target == Vault.State.DEMO) runCatching { withContext(Dispatchers.IO) { DemoData.ensure(app.demoDb) } }
            if (Vault.state.value != target) Vault.set(target)
            if (target == Vault.State.REAL) PlaceRefiner.refineSoon(app)
        }
    }
}
