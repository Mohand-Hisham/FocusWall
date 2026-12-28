package com.focuswall.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.focuswall.app.core.Blocker
import com.focuswall.app.core.Notifications
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Restart, app update, clock or language change, and the alarm for the next timer end. */
@AndroidEntryPoint
class EventReceiver : BroadcastReceiver() {
    @Inject lateinit var blocker: Blocker

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                withTimeoutOrNull(8000) {
                    blocker.ready()
                    if (intent.action == Intent.ACTION_TIME_CHANGED) blocker.clock.sync()
                    if (intent.action == Intent.ACTION_LOCALE_CHANGED) Notifications.createChannels(context)
                    blocker.refresh()
                    GuardService.update(context, blocker)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_TICK = "com.focuswall.app.TICK"
    }
}
