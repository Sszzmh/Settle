package com.settle.focus.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.settle.focus.SettleApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class FocusAlarmReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_FOCUS_END = "com.settle.focus.action.FOCUS_END"
        const val EXTRA_SESSION_ID = "extra_session_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FOCUS_END) return
        val app = context.applicationContext as? SettleApplication ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.sessionManager.completeIfExpiredOrForce(forceComplete = false)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
