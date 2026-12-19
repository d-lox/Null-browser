package com.nullbrowser.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.BadConfigException
import com.wireguard.config.Config
import java.io.File

/**
 * WireGuard VPN support.
 *
 * Null ships no VPN servers. Instead it runs a standard WireGuard tunnel from a
 * configuration file the user imports once (for example Proton VPN's free plan,
 * which explicitly supports third-party WireGuard clients). No account is stored
 * in the app, and no traffic goes through us.
 */
object VpnManager {

    private const val TUNNEL_NAME = "nullvpn"
    private const val CONFIG_FILE = "null_vpn.conf"

    private var backend: GoBackend? = null
    private var tunnel: Tunnel? = null

    fun configFile(context: Context): File = File(context.filesDir, CONFIG_FILE)

    fun hasConfig(context: Context): Boolean {
        val file = configFile(context)
        return file.exists() && file.length() > 0L
    }

    fun configPreview(context: Context): String {
        if (!hasConfig(context)) return "No config"
        return try {
            val text = configFile(context).readText()
            val endpoint = Regex("""Endpoint\s*=\s*(\S+)""").find(text)?.groupValues?.getOrNull(1)
            val address = Regex("""Address\s*=\s*([^,\n]+)""").find(text)?.groupValues?.getOrNull(1)?.trim()
            buildString {
                if (endpoint != null) append(endpoint)
                if (address != null) {
                    if (isNotEmpty()) append(" · ")
                    append(address)
                }
                if (isEmpty()) append("Imported")
            }
        } catch (_: Exception) {
            "Imported"
        }
    }

    /** Returns null on success, or a human-readable error. */
    fun importConfig(context: Context, uri: Uri): String? {
        return try {
            val text = context.contentResolver.openInputStream(uri)?.use { input ->
                input.readBytes().toString(Charsets.UTF_8)
            } ?: return "Could not read that file"

            if (!text.contains("[Interface]", ignoreCase = true)) {
                return "That does not look like a WireGuard config"
            }
            // Validate before saving so a broken file can never wedge the app.
            Config.parse(text.byteInputStream())
            configFile(context).writeText(text)
            null
        } catch (e: BadConfigException) {
            "Invalid config: ${e.message}"
        } catch (e: Exception) {
            "Import failed: ${e.message ?: "unknown error"}"
        }
    }

    fun deleteConfig(context: Context) {
        runCatching { configFile(context).delete() }
    }

    /** Non-null when the user still has to approve the system VPN prompt. */
    fun consentIntent(context: Context): Intent? = VpnService.prepare(context)

    fun isUp(context: Context): Boolean {
        val b = backend
        val t = tunnel
        if (b != null && t != null) {
            try {
                return b.getState(t) == Tunnel.State.UP
            } catch (_: Exception) {
                // Fall through to the service check below.
            }
        }
        // The tunnel survives app restarts via its VpnService, so ask the backend.
        return try {
            GoBackend(context.applicationContext).getRunningTunnelNames().contains(TUNNEL_NAME)
        } catch (_: Exception) {
            false
        }
    }

    fun connect(context: Context, callback: (Boolean, String) -> Unit) {
        val appContext = context.applicationContext
        Thread {
            try {
                if (!hasConfig(appContext)) {
                    callback(false, "Import a WireGuard config first")
                    return@Thread
                }
                val config = Config.parse(configFile(appContext).inputStream())
                val newBackend = GoBackend(appContext)
                val newTunnel = object : Tunnel {
                    override fun getName(): String = TUNNEL_NAME
                    override fun onStateChange(newState: Tunnel.State) {}
                }
                newBackend.setState(newTunnel, Tunnel.State.UP, config)
                backend = newBackend
                tunnel = newTunnel
                callback(true, "VPN connected")
            } catch (e: Exception) {
                callback(false, "VPN failed: ${e.message ?: "unknown error"}")
            }
        }.start()
    }

    fun disconnect(context: Context, callback: (Boolean, String) -> Unit) {
        val appContext = context.applicationContext
        Thread {
            try {
                val b = backend ?: GoBackend(appContext)
                val t = tunnel ?: object : Tunnel {
                    override fun getName(): String = TUNNEL_NAME
                    override fun onStateChange(newState: Tunnel.State) {}
                }
                b.setState(t, Tunnel.State.DOWN, null)
                callback(true, "VPN disconnected")
            } catch (e: Exception) {
                callback(false, "Disconnect failed: ${e.message ?: "unknown error"}")
            }
        }.start()
    }
}
