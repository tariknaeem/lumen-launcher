package com.tarik.lumen

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Notification dots. Only package names are kept, in memory; notification text is never read. */
class Dots : NotificationListenerService() {
    override fun onListenerConnected() = sync()
    override fun onListenerDisconnected() { packages = emptySet(); listener?.invoke() }
    override fun onNotificationPosted(n: StatusBarNotification?) = sync()
    override fun onNotificationRemoved(n: StatusBarNotification?) = sync()

    private fun sync() {
        val now = runCatching { activeNotifications }.getOrNull().orEmpty().filter { it.isClearable }.map { it.packageName + it.user.hashCode() }.toSet()
        if (now != packages) { packages = now; listener?.invoke() }
    }

    companion object {
        @Volatile var packages: Set<String> = emptySet(); private set
        @Volatile var listener: (() -> Unit)? = null
        fun has(act: Main, keys: List<String>) = packages.isNotEmpty() && keys.any { k -> act.repo[k]?.let { it.cn.packageName + it.user.hashCode() in packages } == true }
    }
}
