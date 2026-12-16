package com.example.tallyup.quick

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import androidx.room.withTransaction
import com.example.tallyup.TallyApp
import com.example.tallyup.data.PendingRepo
import com.example.tallyup.data.QuickSaver
import com.example.tallyup.data.Seed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import com.example.tallyup.util.AutoPlace

/**
 * Bridge for the Expressive Cutout (dynamic island) app. It exposes exactly two calls over
 * [android.content.ContentResolver.call]:
 *
 *  * [METHOD_SNAPSHOT]: the live accounts and categories (plus the last used choices and the currency
 *    symbol), read from the same Room database the tracker itself uses. Add or rename a category in the
 *    tracker and the island shows it the next time it asks, because there is no second copy to sync.
 *  * [METHOD_SAVE]: saves one transaction through [QuickSaver], the same path the Quick Expense screen uses,
 *    so balances, budgets, analytics and exports see it like any other transaction. The save token makes a
 *    repeated call harmless (reported as ok + duplicate, never inserted twice).
 *
 * No table is exposed: query/insert/update/delete are inert. Only the island app's package may call.
 */
class QuickTxnProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val ctx = context ?: return failure("Not ready")
        val caller = callingPackage
        if (caller == null || (caller != ctx.packageName && caller !in ALLOWED_CALLERS)) {
            return failure("Caller not allowed")
        }
        val app = ctx.applicationContext as? TallyApp ?: return failure("Not ready")
        return try {
            when (method) {
                METHOD_SNAPSHOT -> snapshot(app)
                // A "save" that names a destination account is a transfer.
                METHOD_SAVE -> (extras ?: Bundle()).let { if (it.containsKey(KEY_TO_ACCOUNT_ID)) transfer(app, it) else save(app, it) }
                METHOD_TRANSFER -> transfer(app, extras ?: Bundle())
                METHOD_PENDING -> pending(app, extras ?: Bundle())
                else -> failure("Unknown method: $method")
            }
        } catch (t: Throwable) {
            failure(t.message ?: "Something went wrong")
        }
    }

    private fun snapshot(app: TallyApp): Bundle = runBlocking(Dispatchers.IO) {
        val db = app.realDb
        if (db.accounts().count() == 0 || db.categories().count() == 0) {
            // The tracker was never opened: create the starter account and categories, once.
            db.withTransaction { Seed.ensure(db) }
        }
        val accounts = db.accounts().all()
        // Most used first (last 90 days, then all time, then most recent), so the island shows what you actually use at the top.
        val use = db.txns().categoryUsage(System.currentTimeMillis() - 90L * 24 * 60 * 60 * 1000).associateBy { it.categoryId }
        val categories = db.categories().all()
            .withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<com.example.tallyup.data.Category>> { use[it.value.id]?.recent ?: 0 }
                    .thenByDescending { use[it.value.id]?.total ?: 0 }
                    .thenByDescending { use[it.value.id]?.lastUsed ?: 0L }
                    .thenBy { it.index }
            ).map { it.value }
        val defaults = QuickSaver(db, app.settings).defaults()
        Bundle().apply {
            putBoolean(KEY_OK, true)
            putStringArray(KEY_FEATURES, arrayOf(METHOD_TRANSFER, METHOD_PENDING))
            putString(KEY_CURRENCY, app.settings.currency.first())
            putLongArray(KEY_ACCOUNT_IDS, LongArray(accounts.size) { accounts[it].id })
            putStringArray(KEY_ACCOUNT_NAMES, Array(accounts.size) { accounts[it].name })
            putLongArray(KEY_ACCOUNT_COLORS, LongArray(accounts.size) { accounts[it].color })
            putLongArray(KEY_CATEGORY_IDS, LongArray(categories.size) { categories[it].id })
            putStringArray(KEY_CATEGORY_NAMES, Array(categories.size) { categories[it].name })
            putLongArray(KEY_CATEGORY_COLORS, LongArray(categories.size) { categories[it].color })
            putBooleanArray(KEY_CATEGORY_INCOME, BooleanArray(categories.size) { categories[it].isIncome })
            putLong(KEY_DEFAULT_ACCOUNT, defaults.accountId)
            putLong(KEY_DEFAULT_EXPENSE_CATEGORY, defaults.expenseCategoryId)
            putLong(KEY_DEFAULT_INCOME_CATEGORY, defaults.incomeCategoryId)
        }
    }

    private fun save(app: TallyApp, extras: Bundle): Bundle = runBlocking(Dispatchers.IO) {
        // Where you are right now, found here because the island has no location screen. Never blocks the save for long.
        val place = withTimeoutOrNull(6_000) { runCatching { AutoPlace.resolve(app, fast = true) }.getOrNull() }
        val draft = QuickSaver.Draft(
            token = extras.getString(KEY_TOKEN).orEmpty(),
            amount = extras.getDouble(KEY_AMOUNT, 0.0),
            isIncome = extras.getBoolean(KEY_IS_INCOME, false),
            accountId = extras.getLong(KEY_ACCOUNT_ID, -1L),
            categoryId = extras.getLong(KEY_CATEGORY_ID, -1L),
            title = extras.getString(KEY_TITLE).orEmpty(),
            pendingName = extras.getString(KEY_PENDING_NAME).orEmpty(),
            pendingAmount = extras.getDouble(KEY_PENDING_AMOUNT, 0.0),
            locationName = place?.name, latitude = place?.lat, longitude = place?.lon
            // date defaults to "now" inside the Draft.
        )
        val result = QuickSaver(app.realDb, app.settings).save(draft)
        if (place != null && result is QuickSaver.Result.Saved) AutoPlace.remember(app, place)
        reply(result)
    }

    private fun transfer(app: TallyApp, extras: Bundle): Bundle = runBlocking(Dispatchers.IO) {
        reply(
            QuickSaver(app.realDb, app.settings).transfer(
                token = extras.getString(KEY_TOKEN).orEmpty(),
                rawAmount = extras.getDouble(KEY_AMOUNT, 0.0),
                fromId = extras.getLong(KEY_FROM_ACCOUNT_ID, extras.getLong(KEY_ACCOUNT_ID, -1L)),
                toId = extras.getLong(KEY_TO_ACCOUNT_ID, -1L),
                title = extras.getString(KEY_TITLE).orEmpty()
            )
        )
    }

    /** A pending on its own (no transaction yet). The token makes a retry harmless. */
    private fun pending(app: TallyApp, extras: Bundle): Bundle = runBlocking(Dispatchers.IO) {
        val token = extras.getString(KEY_TOKEN).orEmpty()
        if (token.isBlank()) return@runBlocking failure("Missing save token")
        app.realDb.withTransaction {
            val duplicate = app.realDb.pendings().countUid(token) > 0
            if (!duplicate) PendingRepo(app.realDb).add(
                name = extras.getString(KEY_PENDING_NAME).orEmpty(),
                amount = extras.getDouble(KEY_AMOUNT, 0.0),
                toGive = extras.getBoolean(KEY_TO_GIVE, false),
                accountId = extras.getLong(KEY_ACCOUNT_ID, -1L),
                note = "",
                uid = token
            )
            Bundle().apply {
                putBoolean(KEY_OK, true)
                if (duplicate) putBoolean(KEY_DUPLICATE, true)
            }
        }
    }

    private fun reply(r: QuickSaver.Result): Bundle =
        when (r) {
            is QuickSaver.Result.Saved -> Bundle().apply {
                putBoolean(KEY_OK, true)
                putLong(KEY_TXN_ID, r.txn.id)
                putString(KEY_ACCOUNT_NAME, r.accountName)
                putString(KEY_CATEGORY_NAME, r.categoryName)
                putString(KEY_TITLE, r.txn.title)
            }
            is QuickSaver.Result.Duplicate -> Bundle().apply {
                putBoolean(KEY_OK, true)
                putBoolean(KEY_DUPLICATE, true)
            }
            is QuickSaver.Result.Invalid -> failure(r.message)
        }

    private fun failure(message: String) = Bundle().apply {
        putBoolean(KEY_OK, false)
        putString(KEY_ERROR, message)
    }

    // The provider carries no table data.
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        const val METHOD_SNAPSHOT = "snapshot"
        const val METHOD_SAVE = "save"
        const val METHOD_TRANSFER = "transfer"
        const val KEY_FROM_ACCOUNT_ID = "fromAccountId"
        const val KEY_TO_ACCOUNT_ID = "toAccountId"
        const val KEY_FEATURES = "features"
        const val METHOD_PENDING = "pending"
        const val KEY_PENDING_NAME = "pendingName"
        const val KEY_PENDING_AMOUNT = "pendingAmount"
        const val KEY_TO_GIVE = "toGive"

        /** Packages allowed to call. Package names are unique per device, so another app cannot pose as these. */
        val ALLOWED_CALLERS = setOf("com.ekoehler.expressivecutout")

        const val KEY_OK = "ok"
        const val KEY_ERROR = "error"
        const val KEY_DUPLICATE = "duplicate"
        const val KEY_CURRENCY = "currency"
        const val KEY_ACCOUNT_IDS = "accountIds"
        const val KEY_ACCOUNT_NAMES = "accountNames"
        const val KEY_ACCOUNT_COLORS = "accountColors"
        const val KEY_CATEGORY_IDS = "categoryIds"
        const val KEY_CATEGORY_NAMES = "categoryNames"
        const val KEY_CATEGORY_COLORS = "categoryColors"
        const val KEY_CATEGORY_INCOME = "categoryIncome"
        const val KEY_DEFAULT_ACCOUNT = "defaultAccountId"
        const val KEY_DEFAULT_EXPENSE_CATEGORY = "defaultExpenseCategoryId"
        const val KEY_DEFAULT_INCOME_CATEGORY = "defaultIncomeCategoryId"
        const val KEY_TOKEN = "token"
        const val KEY_AMOUNT = "amount"
        const val KEY_IS_INCOME = "isIncome"
        const val KEY_ACCOUNT_ID = "accountId"
        const val KEY_CATEGORY_ID = "categoryId"
        const val KEY_TITLE = "title"
        const val KEY_TXN_ID = "txnId"
        const val KEY_ACCOUNT_NAME = "accountName"
        const val KEY_CATEGORY_NAME = "categoryName"
    }
}
