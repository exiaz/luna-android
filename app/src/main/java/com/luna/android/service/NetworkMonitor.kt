package com.luna.android.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class NetworkMonitor(context: Context) {
    private val connectivity = requireNotNull(context.getSystemService(ConnectivityManager::class.java))
    private val _isUnmeteredWifi = MutableStateFlow(
        connectivity.activeNetwork?.let { connectivity.getNetworkCapabilities(it) }.isUnmeteredWifi(),
    )
    val isUnmeteredWifi: StateFlow<Boolean> = _isUnmeteredWifi.asStateFlow()

    init {
        connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                _isUnmeteredWifi.value = capabilities.isUnmeteredWifi()
            }

            override fun onLost(network: Network) {
                _isUnmeteredWifi.value = false
            }
        })
    }

    private fun NetworkCapabilities?.isUnmeteredWifi(): Boolean =
        this != null && hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) &&
            hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
}
