package com.example.tallyup.quick

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tallyup.ui.TallyTheme

/**
 * A small, separate entry screen: it starts in its own task, loads only accounts and categories, and closes
 * back to wherever the user was (lock screen, home screen, another app). It is deliberately NOT marked
 * "show when locked": Android unlocks the device first for every way of reaching it, and this screen never
 * asks to be shown above a secure lock screen.
 */
class QuickExpenseActivity : ComponentActivity() {
    private val vm: QuickExpenseViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        vm.start(wantsIncome(intent))
        setContent {
            val theme by vm.theme.collectAsStateWithLifecycle()
            TallyTheme(themeMode = theme) {
                QuickExpenseScreen(vm = vm, onClose = { finish() }, onOpenApp = {
                    startActivity(Intent(this, com.example.tallyup.MainActivity::class.java))
                    finish()
                })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        vm.start(wantsIncome(intent))
    }

    // Only the entry type is read from the launching intent. Nothing else (amounts, accounts) can be pre-filled by
    // another app, so a foreign intent can open the form but cannot write data.
    private fun wantsIncome(i: Intent?): Boolean =
        i != null && (i.getBooleanExtra(EXTRA_INCOME, false) || i.getStringExtra(EXTRA_INCOME) == "true")

    companion object {
        const val ACTION = "com.example.tallyup.QUICK_EXPENSE"
        const val EXTRA_INCOME = "income"

        fun intent(c: Context, income: Boolean): Intent =
            Intent(c, QuickExpenseActivity::class.java)
                .setAction(ACTION)
                .putExtra(EXTRA_INCOME, income)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
