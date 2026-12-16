package com.example.tallyup.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import com.example.tallyup.util.IconLists
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsStore(private val context: Context) {
    private val themeKey = intPreferencesKey("theme")
    private val currencyKey = stringPreferencesKey("currency")
    private val lastAccountKey = longPreferencesKey("last_account")
    private val dashboardKey = stringPreferencesKey("dashboard_layout")
    private val accountOrderKey = stringPreferencesKey("account_order")
    private val iconRecentsKey = stringPreferencesKey("icon_recents")
    private val iconFavouritesKey = stringPreferencesKey("icon_favourites")
    private val quickNotificationKey = booleanPreferencesKey("quick_notification")
    private val quickExpenseCategoryKey = longPreferencesKey("quick_expense_category")
    private val quickIncomeCategoryKey = longPreferencesKey("quick_income_category")
    private val quickLastWasIncomeKey = booleanPreferencesKey("quick_last_was_income")
    private val biometricGateKey = booleanPreferencesKey("biometric_gate")
    private val fixLatKey = doublePreferencesKey("last_fix_lat")
    private val fixLonKey = doublePreferencesKey("last_fix_lon")
    private val fixTimeKey = longPreferencesKey("last_fix_time")

    /** 0 = system, 1 = light, 2 = dark */
    val theme: Flow<Int> = context.dataStore.data.map { it[themeKey] ?: 0 }
    val currency: Flow<String> = context.dataStore.data.map { it[currencyKey] ?: "₹" }
    val lastAccount: Flow<Long> = context.dataStore.data.map { it[lastAccountKey] ?: -1L }

    /** Home dashboard card order and visibility, see util/DashboardLayout. Empty = default layout. */
    val dashboardLayout: Flow<String> = context.dataStore.data.map { it[dashboardKey] ?: "" }

    /** Account card order as comma separated ids. Accounts missing from it (new ones) go last. */
    val accountOrder: Flow<String> = context.dataStore.data.map { it[accountOrderKey] ?: "" }

    suspend fun setAccountOrder(value: String) {
        context.dataStore.edit { it[accountOrderKey] = value }
    }

    suspend fun setTheme(value: Int) {
        context.dataStore.edit { it[themeKey] = value }
    }

    suspend fun setCurrency(value: String) {
        context.dataStore.edit { it[currencyKey] = value }
    }

    suspend fun setLastAccount(value: Long) {
        context.dataStore.edit { it[lastAccountKey] = value }
    }

    suspend fun setDashboardLayout(value: String) {
        context.dataStore.edit { it[dashboardKey] = value }
    }

    // ---- Quick Expense (lock-screen / tile / shortcut entry) ----
    /** Whether the persistent Quick Expense notification is switched on. */
    val quickNotification: Flow<Boolean> = context.dataStore.data.map { it[quickNotificationKey] ?: false }
    val quickExpenseCategory: Flow<Long> = context.dataStore.data.map { it[quickExpenseCategoryKey] ?: -1L }
    val quickIncomeCategory: Flow<Long> = context.dataStore.data.map { it[quickIncomeCategoryKey] ?: -1L }
    val quickLastWasIncome: Flow<Boolean> = context.dataStore.data.map { it[quickLastWasIncomeKey] ?: false }

    suspend fun setQuickNotification(value: Boolean) {
        context.dataStore.edit { it[quickNotificationKey] = value }
    }

    /** Remembers what was used last so the next quick entry starts with the same account/category/type. */
    suspend fun rememberQuickChoice(accountId: Long, categoryId: Long, income: Boolean) {
        context.dataStore.edit {
            it[lastAccountKey] = accountId
            if (income) it[quickIncomeCategoryKey] = categoryId else it[quickExpenseCategoryKey] = categoryId
            it[quickLastWasIncomeKey] = income
        }
    }

    // ---- privacy: real data only after a fingerprint, otherwise a small demo ----
    val biometricGate: Flow<Boolean> = context.dataStore.data.map { it[biometricGateKey] ?: false }

    suspend fun setBiometricGate(value: Boolean) {
        context.dataStore.edit { it[biometricGateKey] = value }
    }

    // ---- last known position, used when a fresh fix is not possible (background, indoors) ----
    data class Fix(val lat: Double, val lon: Double, val time: Long)

    suspend fun lastFix(): Fix? {
        val p = context.dataStore.data.first()
        val lat = p[fixLatKey] ?: return null
        val lon = p[fixLonKey] ?: return null
        return Fix(lat, lon, p[fixTimeKey] ?: return null)
    }

    suspend fun rememberFix(lat: Double, lon: Double) {
        context.dataStore.edit {
            it[fixLatKey] = lat
            it[fixLonKey] = lon
            it[fixTimeKey] = System.currentTimeMillis()
        }
    }

    // ---- icon picker: recently used and favourite icons ----
    val iconRecents: Flow<List<String>> = context.dataStore.data.map { IconLists.decode(it[iconRecentsKey]) }
    val iconFavourites: Flow<List<String>> = context.dataStore.data.map { IconLists.decode(it[iconFavouritesKey]) }

    suspend fun addRecentIcon(key: String) {
        context.dataStore.edit { it[iconRecentsKey] = IconLists.encode(IconLists.pushRecent(IconLists.decode(it[iconRecentsKey]), key)) }
    }

    suspend fun toggleFavouriteIcon(key: String) {
        context.dataStore.edit { it[iconFavouritesKey] = IconLists.encode(IconLists.toggle(IconLists.decode(it[iconFavouritesKey]), key)) }
    }
}
