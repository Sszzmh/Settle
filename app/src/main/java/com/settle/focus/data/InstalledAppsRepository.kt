package com.settle.focus.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.settle.focus.domain.InstalledAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale

class InstalledAppsRepository(private val context: Context) {

    @Volatile
    private var cachedApps: List<InstalledAppInfo> = emptyList()

    suspend fun loadLaunchableApps(forceRefresh: Boolean = false): List<InstalledAppInfo> =
        withContext(Dispatchers.IO) {
            if (!forceRefresh && cachedApps.isNotEmpty()) {
                return@withContext cachedApps
            }

            val pm = context.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }

            val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }

            val collator = Collator.getInstance(Locale.CHINA)
            val seenPackages = HashSet<String>()
            val apps = resolveInfos
                .mapNotNull { resolveInfo ->
                    val pkg = resolveInfo.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == context.packageName || !seenPackages.add(pkg)) return@mapNotNull null
                    val label = runCatching { resolveInfo.loadLabel(pm)?.toString() }.getOrNull()
                        ?.takeIf { it.isNotBlank() } ?: pkg
                    val icon = runCatching { resolveInfo.loadIcon(pm) }.getOrNull()
                    InstalledAppInfo(
                        packageName = pkg,
                        label = label,
                        icon = icon
                    )
                }
                .sortedWith { a, b -> collator.compare(a.label, b.label) }

            cachedApps = apps
            apps
        }

    fun getAppLabel(packageName: String): String {
        cachedApps.firstOrNull { it.packageName == packageName }?.let { return it.label }
        return runCatching {
            val pm = context.packageManager
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(appInfo).toString()
        }.getOrDefault(packageName)
    }

    fun launchApp(packageName: String): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return runCatching {
            context.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }
}
