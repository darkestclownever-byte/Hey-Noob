package com.ultrahacker.heynoob.download

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

/**
 * Listens for connectivity changes; signals the download manager when the
 * network drops so it can pause and resume later.
 */
class NetworkStateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ConnectivityManager.CONNECTIVITY_ACTION) return
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val active = cm.activeNetwork
        val caps = active?.let { cm.getNetworkCapabilities(it) }
        val ok = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        // Forward to DownloadManager via app container.
        val app = context.applicationContext
        if (app is com.ultrahacker.heynoob.HeyNoobApp) {
            app.downloads.onNetworkStateChanged(ok)
        }
    }
}