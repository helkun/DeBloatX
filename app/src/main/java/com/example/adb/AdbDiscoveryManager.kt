package com.example.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

class AdbDiscoveryManager(context: Context) {
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager

    private val _discoveredServices = MutableStateFlow<List<DiscoveredAdbService>>(emptyList())
    val discoveredServices: StateFlow<List<DiscoveredAdbService>> = _discoveredServices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val activeListeners = ConcurrentHashMap<DiscoveredServiceType, NsdManager.DiscoveryListener>()
    private val resolvingNames = ConcurrentHashMap.newKeySet<String>()

    fun startDiscovery() {
        val manager = nsdManager ?: return
        stopDiscovery()
        _discoveredServices.value = emptyList()
        _isScanning.value = true

        DiscoveredServiceType.entries.forEach { type ->
            val listener = createDiscoveryListener(manager, type)
            try {
                manager.discoverServices(type.serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
                activeListeners[type] = listener
            } catch (_: Exception) {
                // Ignore if NSD is unavailable on current environment/emulator
            }
        }
    }

    fun stopDiscovery() {
        val manager = nsdManager
        if (manager != null) {
            activeListeners.values.forEach { listener ->
                try {
                    manager.stopServiceDiscovery(listener)
                } catch (_: Exception) {
                    // Already stopped
                }
            }
        }
        activeListeners.clear()
        resolvingNames.clear()
        _isScanning.value = false
    }

    private fun createDiscoveryListener(
        manager: NsdManager,
        type: DiscoveredServiceType
    ): NsdManager.DiscoveryListener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(regType: String?) {
            _isScanning.value = true
        }

        override fun onServiceFound(service: NsdServiceInfo?) {
            val info = service ?: return
            val name = info.serviceName ?: return
            if (!resolvingNames.add("${type.name}:$name")) return
            resolveService(manager, type, info)
        }

        override fun onServiceLost(service: NsdServiceInfo?) {
            val name = service?.serviceName ?: return
            resolvingNames.remove("${type.name}:$name")
            _discoveredServices.update { list ->
                list.filterNot { it.serviceName == name && it.type == type }
            }
        }

        override fun onDiscoveryStopped(serviceType: String?) {
            if (activeListeners.isEmpty()) {
                _isScanning.value = false
            }
        }

        override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {
            activeListeners.remove(type)
            if (activeListeners.isEmpty()) {
                _isScanning.value = false
            }
        }

        override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {
            activeListeners.remove(type)
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveService(
        manager: NsdManager,
        type: DiscoveredServiceType,
        serviceInfo: NsdServiceInfo
    ) {
        try {
            val resolveListener = object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo?, errorCode: Int) {
                    info?.serviceName?.let { resolvingNames.remove("${type.name}:$it") }
                }

                override fun onServiceResolved(info: NsdServiceInfo?) {
                    val resolved = info ?: return
                    val name = resolved.serviceName ?: return
                    resolvingNames.remove("${type.name}:$name")
                    val hostAddress = resolved.host?.hostAddress ?: "127.0.0.1"
                    val port = resolved.port
                    if (port in 1..65535) {
                        val item = DiscoveredAdbService(
                            serviceName = name,
                            type = type,
                            host = if (hostAddress.contains(":")) "127.0.0.1" else hostAddress,
                            port = port
                        )
                        _discoveredServices.update { current ->
                            (current.filterNot { it.type == item.type && it.port == item.port } + item)
                                .sortedBy { it.type.ordinal }
                        }
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                manager.registerServiceInfoCallback(
                    serviceInfo,
                    Runnable::run,
                    object : NsdManager.ServiceInfoCallback {
                        override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                            resolvingNames.remove("${type.name}:${serviceInfo.serviceName}")
                        }

                        override fun onServiceUpdated(updated: NsdServiceInfo) {
                            resolvingNames.remove("${type.name}:${updated.serviceName}")
                            val addr = updated.hostAddresses.firstOrNull()?.hostAddress ?: "127.0.0.1"
                            val port = updated.port
                            if (port in 1..65535) {
                                val item = DiscoveredAdbService(
                                    serviceName = updated.serviceName ?: type.label,
                                    type = type,
                                    host = if (addr.contains(":")) "127.0.0.1" else addr,
                                    port = port
                                )
                                _discoveredServices.update { current ->
                                    (current.filterNot { it.type == item.type && it.port == item.port } + item)
                                        .sortedBy { it.type.ordinal }
                                }
                            }
                        }

                        override fun onServiceLost() {
                            resolvingNames.remove("${type.name}:${serviceInfo.serviceName}")
                        }

                        override fun onServiceInfoCallbackUnregistered() = Unit
                    }
                )
            } else {
                manager.resolveService(serviceInfo, resolveListener)
            }
        } catch (_: Exception) {
            resolvingNames.remove("${type.name}:${serviceInfo.serviceName}")
        }
    }
}
