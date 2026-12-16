package com.example.tallyup

import android.app.Application
import androidx.room.Room
import com.example.tallyup.data.AppDatabase
import com.example.tallyup.data.MIGRATION_1_2
import com.example.tallyup.data.MIGRATION_2_3
import com.example.tallyup.data.MIGRATION_3_4
import com.example.tallyup.data.MIGRATION_4_5
import com.example.tallyup.data.MIGRATION_5_6
import com.example.tallyup.data.MIGRATION_6_7
import com.example.tallyup.data.MIGRATION_7_8
import com.example.tallyup.ui.IconLibrary
import com.example.tallyup.data.SettingsStore
import com.example.tallyup.security.Vault
import com.example.tallyup.util.PlaceRefiner

class TallyApp : Application() {
    /** Your real data. The island bridge and every quick entry always use this one, whatever the screen shows. */
    val realDb: AppDatabase by lazy { build("tallyup.db") }

    /** The small "just started using it" database shown when the app was not opened with a fingerprint. */
    val demoDb: AppDatabase by lazy { build("tallyup_demo.db") }

    /** What the app screens read: the demo data until a fingerprint has unlocked the real data (see [Vault]). */
    val db: AppDatabase get() = if (Vault.showingDemo) demoDb else realDb

    private fun build(name: String): AppDatabase =
        Room.databaseBuilder(this, AppDatabase::class.java, name)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
            .build()

    val settings: SettingsStore by lazy { SettingsStore(this) }

    override fun onCreate() {
        super.onCreate()
        // Bundled icon library: read from assets on a background thread so icons are ready when screens need them.
        IconLibrary.install(this)
        IconLibrary.preload()
        // Transactions saved without internet carry a temporary place (coordinates); name them once a network is back.
        PlaceRefiner.watchNetwork(this)
    }
}
