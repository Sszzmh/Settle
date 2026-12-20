package com.settle.focus.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.settle.focus.SettleApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootAndTimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val fromBoot = action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED
        val fromTime = action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        if (!fromBoot && !fromTime) return

        val app = context.applicationContext as? SettleApplication ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.sessionManager.recoverAfterBootOrTimeChange(fromBoot = fromBoot)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
