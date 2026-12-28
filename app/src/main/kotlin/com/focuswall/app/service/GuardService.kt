package com.focuswall.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.focuswall.app.core.Blocker
import com.focuswall.app.core.Notifications
import com.focuswall.app.core.Permissions
import com.focuswall.app.core.UsageHistory
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Keeps the process alive while something is blocked. Without the accessibility service it also watches the app in
 * front through usage access, which is slower and cannot see websites.
 */
@AndroidEntryPoint
class GuardService : Service() {
    @Inject lateinit var blocker: Blocker
    @Inject lateinit var history: UsageHistory
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            val power = getSystemService(PowerManager::class.java)
            while (true) {
                val fallback = blocker.controller == null && Permissions.usageAccess(this@GuardService)
                if (fallback && power.isInteractive) {
                    history.foreground(System.currentTimeMillis())?.let { (pkg, cls) -> blocker.onScreen(pkg, cls) }
                }
                delay(if (fallback) 1000 else 5000)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        var type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        if (Build.VERSION.SDK_INT >= 29 && blocker.locationNeeded() && Permissions.backgroundLocation(this)) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        }
        fun promote(types: Int) =
            runCatching { ServiceCompat.startForeground(this, Notifications.STATUS_ID, Notifications.status(this), types) }.isSuccess
        // Android can refuse the location type, for example while location is switched off.
        val promoted = promote(type) || promote(type and ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION.inv())
        // Only now may the service be stopped: stopping it before this point would crash the app.
        if (promoted) running = true else stopSelf()
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile private var running = false
        private var withLocation: Boolean? = null

        /** Starts or stops the service as needed. Android may refuse a start from the background; the next call retries. */
        fun update(context: Context, blocker: Blocker) {
            val needed = blocker.serviceNeeded()
            val intent = Intent(context, GuardService::class.java)
            val location = blocker.locationNeeded() && Permissions.backgroundLocation(context)
            if (needed && (!running || withLocation != location)) {
                runCatching { ContextCompat.startForegroundService(context, intent) }.onSuccess { withLocation = location }
            } else if (!needed && running) {
                context.stopService(intent)
            }
        }
    }
}
