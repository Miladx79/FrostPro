package com.milad.frostpro.engine

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.provider.Settings

/**
 * What an unprivileged app can learn about VPNs (1.0.2).
 *
 * Android hides the owner of a VPN from other apps, so FrostPro combines three public facts:
 *  - is a VPN network up (as seen by FrostPro — a VPN that excludes FrostPro through split tunnelling is invisible);
 *  - which installed apps can be a VPN (they declare a service for [VpnService.SERVICE_INTERFACE]);
 *  - the Always-on VPN app, when the system lets FrostPro read that setting (best effort, may be null).
 */
object VpnFacts {

    @Suppress("DEPRECATION")
    fun vpnActive(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        cm.allNetworks.any { n -> cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
    }.getOrDefault(false)

    /** Installed packages that provide a VPN service. */
    fun vpnPackages(context: Context): Set<String> = runCatching {
        context.packageManager.queryIntentServices(Intent(VpnService.SERVICE_INTERFACE), 0)
            .mapNotNull { it.serviceInfo?.packageName }.toSet()
    }.getOrDefault(emptySet())

    /** The Always-on VPN package (Settings.Secure "always_on_vpn_app"), or null when unknown / not readable. */
    fun alwaysOnApp(context: Context): String? = runCatching {
        Settings.Secure.getString(context.contentResolver, "always_on_vpn_app")?.takeIf { it.isNotBlank() }
    }.getOrNull()

    /**
     * Decides how a force-stop of a VPN-capable app ended (pure, unit-tested).
     * Force stop kills the VPN service process, so a VPN that is still up afterwards either belongs to another app /
     * the built-in VPN (the target is in the stopped state) or the target came straight back (Always-on VPN).
     * @param stopped FLAG_STOPPED of the target after the stop
     * @param vpnStillUp a VPN network is still visible after waiting
     * @param isAlwaysOn the target is the Always-on VPN (null = unknown)
     * @return null = fine, else a reason from [RunControl]
     */
    fun verdict(stopped: Boolean, vpnStillUp: Boolean, isAlwaysOn: Boolean?): String? = when {
        !vpnStillUp -> null
        isAlwaysOn == true -> RunControl.VPN_ALWAYS_ON
        stopped -> null
        else -> RunControl.VPN_STILL_ON
    }
}
