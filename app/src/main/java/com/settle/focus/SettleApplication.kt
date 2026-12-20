package com.settle.focus

import android.app.Application
import androidx.room.Room
import com.settle.focus.data.InstalledAppsRepository
import com.settle.focus.data.SessionPreferences
import com.settle.focus.data.SettleDatabase
import com.settle.focus.domain.FocusSessionManager
import com.settle.focus.domain.WhitelistPolicy

class SettleApplication : Application() {

    lateinit var database: SettleDatabase
        private set
    lateinit var preferences: SessionPreferences
        private set
    lateinit var installedAppsRepository: InstalledAppsRepository
        private set
    lateinit var whitelistPolicy: WhitelistPolicy
        private set
    lateinit var sessionManager: FocusSessionManager
        private set

    override fun onCreate() {
        super.onCreate()
        database = Room.databaseBuilder(
            applicationContext,
            SettleDatabase::class.java,
            "settle_focus.db"
        ).build()
        preferences = SessionPreferences(applicationContext)
        installedAppsRepository = InstalledAppsRepository(applicationContext)
        whitelistPolicy = WhitelistPolicy(applicationContext)
        sessionManager = FocusSessionManager(
            context = applicationContext,
            preferences = preferences,
            historyDao = database.focusHistoryDao()
        )
    }
}
