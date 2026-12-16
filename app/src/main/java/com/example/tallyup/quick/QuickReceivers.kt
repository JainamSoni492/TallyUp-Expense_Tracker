package com.example.tallyup.quick

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.example.tallyup.TallyApp
import com.example.tallyup.data.QuickSaver
import com.example.tallyup.util.Fmt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.example.tallyup.util.AutoPlace
import java.util.UUID

/** Runs [block] off the main thread while keeping the broadcast alive (goAsync gives about ten seconds). */
private fun BroadcastReceiver.async(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
        try {
            block()
        } catch (e: Exception) {
            // Reported to the user by the caller where it matters; never crash a receiver.
        } finally {
            pending.finish()
        }
    }
}

/** Handles the notification's inline reply, Undo, and "put me back" when the notification is swiped away. */
class QuickActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as TallyApp
        when (intent.action) {
            QuickNotifications.ACTION_REPLY -> {
                val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(QuickNotifications.KEY_TEXT)?.toString().orEmpty()
                async { handleReply(app, text) }
            }
            QuickNotifications.ACTION_UNDO -> {
                val id = intent.getLongExtra(QuickNotifications.EXTRA_TXN_ID, -1L)
                val token = intent.getStringExtra(QuickNotifications.EXTRA_TOKEN).orEmpty()
                async {
                    val ok = id > 0 && token.isNotEmpty() && QuickSaver(app.realDb, app.settings).undo(id, token)
                    QuickNotifications.clearResult(app)
                    if (ok) QuickNotifications.showResult(app, "Removed", "The entry was deleted")
                    restoreIfOn(app)
                }
            }
            QuickNotifications.ACTION_RESTORE -> async { restoreIfOn(app) }
        }
    }

    private suspend fun restoreIfOn(app: TallyApp) {
        if (app.settings.quickNotification.first()) QuickNotifications.show(app)
    }

    private suspend fun handleReply(app: TallyApp, text: String) {
        val saver = QuickSaver(app.realDb, app.settings)
        val cats = app.realDb.categories().all()
        val parsed = com.example.tallyup.util.QuickEntry.parse(text, cats)
        val amount = parsed.amount
        if (amount == null) {
            QuickNotifications.showResult(app, "Not saved", "Start with an amount, e.g. \"250 lunch\"")
            restoreIfOn(app)
            return
        }
        val d = saver.defaults()
        val income = parsed.income ?: false
        val categoryId = parsed.categoryId ?: if (income) d.incomeCategoryId else d.expenseCategoryId
        val token = "qe-" + UUID.randomUUID().toString()
        val place = withTimeoutOrNull(6_000) { runCatching { AutoPlace.resolve(app, fast = true) }.getOrNull() }
        val result = saver.save(
            QuickSaver.Draft(
                token = token, amount = amount, isIncome = income, accountId = d.accountId,
                categoryId = categoryId, title = parsed.title,
                locationName = place?.name, latitude = place?.lat, longitude = place?.lon
            )
        )
        if (place != null && result is QuickSaver.Result.Saved) AutoPlace.remember(app, place)
        val symbol = app.settings.currency.first()
        when (result) {
            is QuickSaver.Result.Saved -> QuickNotifications.showResult(
                app,
                (if (income) "Income saved " else "Expense saved ") + Fmt.money(symbol, result.txn.amount),
                result.categoryName + " · " + result.accountName,
                undoTxnId = result.txn.id, token = token
            )
            is QuickSaver.Result.Duplicate -> Unit
            is QuickSaver.Result.Invalid -> QuickNotifications.showResult(
                app, "Not saved",
                if (d.accountId < 0) "Open TallyUp once to set up an account" else result.message
            )
        }
        // Re-posting the main notification also ends the "sending" spinner Android shows after a reply.
        restoreIfOn(app)
    }
}

/** Puts the notification back after a reboot or an app update. */
class QuickBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as TallyApp
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (app.settings.quickNotification.first()) QuickNotifications.show(app)
            } catch (e: Exception) {
            } finally {
                pending.finish()
            }
        }
    }
}
