package co.fallsoft.vipi.transport

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.io.Closeable

/** Abstraction over OS default-network callbacks for deterministic JVM unit testing. */
internal interface NetworkCallbackRegistry {
    fun register(onLost: (Network?) -> Unit, onValidatedAvailable: (Network?) -> Unit): Closeable
}

/**
 * Lifecycle-safe connectivity observer that fires [onReconnected] once per offline→online (or
 * lost→new-validated-network) transition so queued DM and group outboxes drain immediately when
 * connectivity returns. Never fires a spurious reconnect burst when registered while already
 * online, and cleanly unregisters on [close].
 */
internal class OutboxNetworkMonitor(
    private val registry: NetworkCallbackRegistry,
    private val initiallyConnected: Boolean,
    private val onReconnected: () -> Unit,
) : Closeable {
    private val lock = Any()
    private var closed = false
    private var wasOffline = !initiallyConnected
    private var lastNetwork: Any? = null
    private var handle: Closeable? = null

    fun start() {
        synchronized(lock) {
            if (closed || handle != null) return
            handle =
                registry.register(
                    onLost = { network -> handleLost(network) },
                    onValidatedAvailable = { network -> handleValidatedAvailable(network) },
                )
        }
    }

    internal fun onNetworkLost(network: Any? = null) = handleLost(network)

    internal fun onNetworkValidated(network: Any? = null) = handleValidatedAvailable(network)

    private fun handleLost(network: Any?) {
        synchronized(lock) {
            if (closed) return
            if (network == null || lastNetwork == null || network == lastNetwork) {
                wasOffline = true
                lastNetwork = null
            }
        }
    }

    private fun handleValidatedAvailable(network: Any?) {
        val shouldTrigger =
            synchronized(lock) {
                if (closed) return
                val reconnected =
                    wasOffline || (lastNetwork != null && network != null && network != lastNetwork)
                wasOffline = false
                lastNetwork = network
                reconnected
            }
        if (shouldTrigger) onReconnected()
    }

    override fun close() {
        val toClose =
            synchronized(lock) {
                if (closed) return
                closed = true
                handle.also { handle = null }
            }
        runCatching { toClose?.close() }
    }

    companion object {
        fun create(context: Context, onReconnected: () -> Unit): OutboxNetworkMonitor? {
            val cm =
                runCatching { context.getSystemService(ConnectivityManager::class.java) }
                    .getOrNull() ?: return null
            val activeCaps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
            val initiallyOnline =
                activeCaps != null &&
                    activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            val registry =
                object : NetworkCallbackRegistry {
                    override fun register(
                        onLost: (Network?) -> Unit,
                        onValidatedAvailable: (Network?) -> Unit,
                    ): Closeable {
                        val callback =
                            object : ConnectivityManager.NetworkCallback() {
                                override fun onLost(network: Network) {
                                    onLost(network)
                                }

                                override fun onCapabilitiesChanged(
                                    network: Network,
                                    networkCapabilities: NetworkCapabilities,
                                ) {
                                    if (
                                        networkCapabilities.hasCapability(
                                            NetworkCapabilities.NET_CAPABILITY_INTERNET
                                        ) &&
                                            networkCapabilities.hasCapability(
                                                NetworkCapabilities.NET_CAPABILITY_VALIDATED
                                            )
                                    ) {
                                        onValidatedAvailable(network)
                                    } else {
                                        onLost(network)
                                    }
                                }
                            }
                        runCatching { cm.registerDefaultNetworkCallback(callback) }
                        return Closeable {
                            runCatching { cm.unregisterNetworkCallback(callback) }
                        }
                    }
                }
            return OutboxNetworkMonitor(
                registry = registry,
                initiallyConnected = initiallyOnline,
                onReconnected = onReconnected,
            )
        }
    }
}
