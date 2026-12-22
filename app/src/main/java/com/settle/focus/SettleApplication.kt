package com.settle.focus

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.room.Room
import com.settle.focus.data.AppIconCache
import com.settle.focus.data.BackdropImageLoader
import com.settle.focus.data.InstalledAppsRepository
import com.settle.focus.data.SessionPreferences
import com.settle.focus.data.SettleDatabase
import com.settle.focus.domain.FocusSessionManager
import com.settle.focus.domain.WhitelistPolicy

/**
 * 延迟按需初始化容器（v2.0）：
 * 全部重型单例均使用 by lazy，冷启动与后台广播唤醒不触碰 Room/图标缓存/包列表。
 */
class SettleApplication : Application() {

    val database: SettleDatabase by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Room.databaseBuilder(
            applicationContext,
            SettleDatabase::class.java,
            "settle_focus.db"
        )
            .addMigrations(SettleDatabase.MIGRATION_1_2)
            .build()
    }

    val preferences: SessionPreferences by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SessionPreferences(applicationContext)
    }

    val installedAppsRepository: InstalledAppsRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        InstalledAppsRepository(applicationContext)
    }

    val appIconCache: AppIconCache by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        AppIconCache(applicationContext)
    }

    val backdropImageLoader: BackdropImageLoader by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        BackdropImageLoader(applicationContext)
    }

    val whitelistPolicy: WhitelistPolicy by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        WhitelistPolicy(applicationContext)
    }

    val sessionManager: FocusSessionManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        FocusSessionManager(
            context = applicationContext,
            preferences = preferences,
            historyDaoProvider = { database.focusHistoryDao() },
            onPrepareFocusRuntime = { whitelistPolicy.refreshDynamicExemptionsAsync(force = true) }
        )
    }

    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            installedAppsRepository.invalidateCache()
            whitelistPolicy.refreshDynamicExemptionsAsync(force = true)
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerPackageChangeReceiver()
    }

    private fun registerPackageChangeReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(packageChangeReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(packageChangeReceiver, filter)
        }
    }
}
