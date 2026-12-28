package com.example.share

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.Socket

enum class ShareErrorKind {
    NETWORK_UNREACHABLE,
    TIMEOUT,
    CONNECTION_REFUSED,
    NO_LOCAL_NETWORK,
    P2P_FAILED,
    SESSION_EXPIRED,
    PORT_BUSY,
    GENERIC
}

object ShareNetworkHelper {

    fun isValidLocalShareIp(rawIp: String?): Boolean {
        val ip = rawIp?.trim().orEmpty()
        if (ip.isEmpty()) return false
        val parts = ip.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        val a = octets[0]
        val b = octets[1]
        // Reject unspecified, loopback, and link-local fallback addresses
        if (a == 0 || a == 127) return false
        if (a == 169 && b == 254) return false
        return true
    }

    fun isPrivateSubnetIp(rawIp: String?): Boolean {
        if (!isValidLocalShareIp(rawIp)) return false
        val parts = rawIp!!.trim().split('.').map { it.toInt() }
        val a = parts[0]
        val b = parts[1]
        return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168)
    }

    fun classifyShareError(rawMessage: String?): ShareErrorKind {
        val msg = rawMessage.orEmpty().lowercase()
        return when {
            msg.contains("no local wi-fi") ||
                msg.contains("no local network") ||
                msg.contains("connect wi-fi or hotspot") -> ShareErrorKind.NO_LOCAL_NETWORK
            msg.contains("enetunreach") ||
                msg.contains("ehostunreach") ||
                msg.contains("network is unreachable") ||
                msg.contains("no route to host") -> ShareErrorKind.NETWORK_UNREACHABLE
            msg.contains("econnrefused") ||
                msg.contains("connection refused") -> ShareErrorKind.CONNECTION_REFUSED
            msg.contains("timed out") ||
                msg.contains("timeout") ||
                msg.contains("did not reconnect in time") -> ShareErrorKind.TIMEOUT
            msg.contains("wi-fi direct") ||
                msg.contains("could not establish") -> ShareErrorKind.P2P_FAILED
            msg.contains("expired") ||
                msg.contains("declined") -> ShareErrorKind.SESSION_EXPIRED
            msg.contains("address already in use") ||
                msg.contains("eaddrinuse") ||
                msg.contains("port busy") -> ShareErrorKind.PORT_BUSY
            else -> ShareErrorKind.GENERIC
        }
    }

    /**
     * Finds the best active non-cellular local network (Wi-Fi / Ethernet) to bind peer-to-peer sockets,
     * preventing Android from routing LAN/hotspot IPs over cellular data when mobile data is enabled.
     */
    @Suppress("DEPRECATION")
    fun findBindableLocalNetwork(context: Context, targetIp: String? = null): Network? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        val targetPrefix = targetIp
            ?.takeIf { isValidLocalShareIp(it) }
            ?.split('.')
            ?.take(3)
            ?.joinToString(".")

        var fallbackWifiOrEth: Network? = null
        return runCatching {
            val networks = cm.allNetworks
            for (net in networks) {
                val caps = cm.getNetworkCapabilities(net) ?: continue
                val isLocalTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI_AWARE)
                if (!isLocalTransport) continue
                if (fallbackWifiOrEth == null) {
                    fallbackWifiOrEth = net
                }
                if (targetPrefix != null) {
                    val linkProps = cm.getLinkProperties(net)
                    val hasMatchingSubnet = linkProps?.linkAddresses?.any { linkAddr ->
                        val addr = linkAddr.address
                        addr is Inet4Address && addr.hostAddress?.startsWith("$targetPrefix.") == true
                    } == true
                    if (hasMatchingSubnet) return@runCatching net
                }
            }
            fallbackWifiOrEth
        }.getOrNull()
    }

    fun bindSocketToLocalNetwork(context: Context, socket: Socket, targetIp: String?) {
        val localNetwork = findBindableLocalNetwork(context, targetIp) ?: return
        runCatching {
            localNetwork.bindSocket(socket)
        }
    }

    fun resolveIsLandscape(
        widthDp: Float,
        heightDp: Float,
        fallbackOrientationLandscape: Boolean
    ): Boolean {
        return if (widthDp > 0f && heightDp > 0f) {
            widthDp > heightDp
        } else {
            fallbackOrientationLandscape
        }
    }
}
