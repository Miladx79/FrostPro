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

    /**
     * 1.3.1: the app(s) whose VPN is connected right now — the ones Boost keeps running ("Keep my VPN running").
     * Android tells only privileged apps who owns a VPN, so this is a careful guess (pure, unit-tested):
     *  1. owner uids Android did report ([ownerPkgs], usually empty for other apps' VPNs);
     *  2. VPN-capable apps with a running foreground service (a connected VPN app keeps one), plus the Always-on app;
     *  3. a VPN is up but nothing matched → every VPN-capable app that is not in the stopped state.
     * Keeping one app too many running is the safe side; stopping the user's VPN is what must not happen.
     * Also works when the VPN excludes FrostPro (split tunnelling) through rule 2.
     */
    fun ownerGuess(vpnUp: Boolean, vpnApps: Set<String>, fgs: Set<String>, notStopped: Set<String>, alwaysOn: String?, ownerPkgs: Set<String> = emptySet()): Set<String> {
        if (ownerPkgs.isNotEmpty()) return ownerPkgs
        val out = LinkedHashSet<String>()
        vpnApps.filterTo(out) { it in fgs && it in notStopped }
        if (vpnUp && alwaysOn != null && alwaysOn in vpnApps) out += alwaysOn
        if (vpnUp && out.isEmpty()) vpnApps.filterTo(out) { it in notStopped }
        return out
    }

    /** Packages Android names as the owner of a connected VPN (only when it tells FrostPro; API 29+). */
    @Suppress("DEPRECATION")
    fun reportedOwners(context: Context): Set<String> = runCatching {
        if (android.os.Build.VERSION.SDK_INT < 29) return emptySet()
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return emptySet()
        cm.allNetworks.mapNotNull { n -> cm.getNetworkCapabilities(n)?.takeIf { it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) }?.ownerUid }
            .filter { it > 0 && it != android.os.Process.myUid() }
            .flatMap { uid -> context.packageManager.getPackagesForUid(uid)?.toList().orEmpty() }.toSet()
    }.getOrDefault(emptySet())

    /** Installed packages that provide a VPN service. */
    fun vpnPackages(context: Context): Set<String> = runCatching {
        context.packageManager.queryIntentServices(Intent(VpnService.SERVICE_INTERFACE), 0)
            .mapNotNull { it.serviceInfo?.packageName }.toSet()
    }.getOrDefault(emptySet())

    /** The Always-on VPN package (Settings.Secure "always_on_vpn_app"), or null when unknown / not readable. */
    fun alwaysOnApp(context: Context): String? = runCatching {
        Settings.Secure.getString(context.contentResolver, "always_on_vpn_app")?.takeIf { it.isNotBlank() }
    }.getOrNull()

    /** How a force-stop of a VPN-capable app ended: [failure] (red row) or a [note] on a success; [retry] = try once more. */
    data class VpnVerdict(val failure: String?, val note: String?, val retry: Boolean = false)

    /**
     * Decides how a force-stop of a VPN-capable app ended (pure, unit-tested). Android hides who owns a VPN, so:
     *  - the VPN went down → it was this app's: "VPN disconnected";
     *  - this app is the Always-on VPN (when readable) → failure, Android restarts it;
     *  - this app had no process before the stop (App info: "was not running" / "already stopped") or Android now
     *    reports it stopped → the VPN that is still up is **another app's** (1.2.0: a note, no longer a failure — the
     *    1.1.0 log had 11 red rows, all apps that were not even running while v2rayNG's VPN was up);
     *  - it was running and is not reported stopped → try once more; still up → success with a warning note
     *    (Always-on VPN or the app restarted itself).
     * @param retried the stop was already repeated once
     */
    fun verdict(stopped: Boolean, wasRunning: Boolean, vpnStillUp: Boolean, isAlwaysOn: Boolean?, retried: Boolean): VpnVerdict = when {
        !vpnStillUp -> VpnVerdict(null, if (wasRunning) RunControl.VPN_DOWN else null)
        isAlwaysOn == true -> VpnVerdict(RunControl.VPN_ALWAYS_ON, null)
        !wasRunning || stopped -> VpnVerdict(null, RunControl.VPN_OTHER_APP)
        !retried -> VpnVerdict(null, null, retry = true)
        else -> VpnVerdict(null, RunControl.VPN_RECONNECTED)
    }
}
