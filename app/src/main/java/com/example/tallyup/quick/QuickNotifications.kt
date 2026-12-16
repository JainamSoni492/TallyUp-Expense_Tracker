package com.example.tallyup.quick

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.example.tallyup.R

/**
 * The Quick Expense notification: always there (silent, no sound or vibration), with three actions:
 * Expense and Income open the small entry screen straight away; "Type it" is an inline text box that saves a
 * line like "250 lunch" without opening anything.
 *
 * It carries no financial data, so it is safe to show in full on the lock screen. Android still asks the user to
 * unlock before it runs any action from a secure lock screen; this code never tries to get around that.
 */
object QuickNotifications {
    const val CHANNEL_ID = "quick_expense"
    const val ID_MAIN = 4101
    const val ID_RESULT = 4102

    const val ACTION_REPLY = "com.example.tallyup.quick.REPLY"
    const val ACTION_UNDO = "com.example.tallyup.quick.UNDO"
    const val ACTION_RESTORE = "com.example.tallyup.quick.RESTORE"
    const val KEY_TEXT = "quick_text"
    const val EXTRA_TXN_ID = "txn_id"
    const val EXTRA_TOKEN = "token"

    fun canPost(c: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun ensureChannel(c: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val ch = NotificationChannel(CHANNEL_ID, "Quick Expense", NotificationManager.IMPORTANCE_LOW).apply {
            description = "A quiet shortcut for adding an expense or income from the lock screen or notification shade"
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            enableVibration(false)
            setSound(null, null)
        }
        nm.createNotificationChannel(ch)
    }

    /** RemoteInput needs a MUTABLE intent on Android 12+, and no IMMUTABLE flag at all before it. */
    private fun flags(mutable: Boolean = false): Int = PendingIntent.FLAG_UPDATE_CURRENT or when {
        !mutable -> PendingIntent.FLAG_IMMUTABLE
        Build.VERSION.SDK_INT >= 31 -> PendingIntent.FLAG_MUTABLE
        else -> 0
    }

    private fun openForm(c: Context, income: Boolean, requestCode: Int): PendingIntent =
        PendingIntent.getActivity(c, requestCode, QuickExpenseActivity.intent(c, income), flags())

    private fun receiverIntent(c: Context, action: String): Intent =
        Intent(c, QuickActionReceiver::class.java).setAction(action)

    /** Posts (or refreshes) the always-on notification. Does nothing without notification permission. */
    fun show(c: Context) {
        if (!canPost(c)) return
        ensureChannel(c)

        val remote = RemoteInput.Builder(KEY_TEXT).setLabel("e.g. 250 lunch  (+ for income)").build()
        val replyAction = NotificationCompat.Action.Builder(
            R.drawable.ic_quick_add, "Type it",
            PendingIntent.getBroadcast(c, 3, receiverIntent(c, ACTION_REPLY), flags(mutable = true))
        ).addRemoteInput(remote).setAllowGeneratedReplies(false).build()

        val builder = NotificationCompat.Builder(c, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_quick_add)
            .setContentTitle("Quick Expense")
            .setContentText("Tap to add an expense")
            .setContentIntent(openForm(c, income = false, requestCode = 1))
            .addAction(R.drawable.ic_quick_add, "Expense", openForm(c, income = false, requestCode = 1))
            .addAction(R.drawable.ic_quick_add, "Income", openForm(c, income = true, requestCode = 2))
            .addAction(replyAction)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            // Android 14 lets users swipe away ongoing notifications; this puts it straight back.
            .setDeleteIntent(PendingIntent.getBroadcast(c, 4, receiverIntent(c, ACTION_RESTORE), flags()))
        try {
            NotificationManagerCompat.from(c).notify(ID_MAIN, builder.build())
        } catch (e: SecurityException) {
            // Permission was revoked between the check and the call; nothing to do.
        }
    }

    fun hide(c: Context) {
        NotificationManagerCompat.from(c).cancel(ID_MAIN)
        NotificationManagerCompat.from(c).cancel(ID_RESULT)
    }

    /**
     * A short-lived message after saving from the notification. The amount is only on the private version, so a
     * locked screen shows just "Saved". [undoTxnId] adds an Undo button bound to that exact transaction.
     */
    fun showResult(c: Context, title: String, text: String, undoTxnId: Long? = null, token: String? = null) {
        if (!canPost(c)) return
        ensureChannel(c)
        val public = NotificationCompat.Builder(c, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_quick_add).setContentTitle("Quick Expense").setContentText(title).build()
        val b = NotificationCompat.Builder(c, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_quick_add)
            .setContentTitle(title)
            .setContentText(text)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setAutoCancel(true)
            .setSilent(true)
            .setTimeoutAfter(10_000)
        if (undoTxnId != null && token != null) {
            val undo = receiverIntent(c, ACTION_UNDO).putExtra(EXTRA_TXN_ID, undoTxnId).putExtra(EXTRA_TOKEN, token)
            b.addAction(R.drawable.ic_quick_add, "Undo", PendingIntent.getBroadcast(c, 5, undo, flags()))
        }
        try {
            NotificationManagerCompat.from(c).notify(ID_RESULT, b.build())
        } catch (e: SecurityException) {
        }
    }

    fun clearResult(c: Context) = NotificationManagerCompat.from(c).cancel(ID_RESULT)
}
