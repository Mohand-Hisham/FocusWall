package com.focuswall.app.service

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.focuswall.app.R
import com.focuswall.app.core.localized

/** Requests no policies at all. An active admin simply cannot be uninstalled until it is deactivated. */
class AdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        context.localized().getString(R.string.admin_disable_warning)

    companion object {
        fun component(context: Context) = ComponentName(context, AdminReceiver::class.java)

        fun deactivate(context: Context) {
            val manager = context.getSystemService(DevicePolicyManager::class.java)
            if (manager.isAdminActive(component(context))) manager.removeActiveAdmin(component(context))
        }
    }
}
