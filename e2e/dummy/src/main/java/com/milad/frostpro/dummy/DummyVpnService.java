package com.milad.frostpro.dummy;

import android.content.Intent;
import android.net.VpnService;
import android.os.ParcelFileDescriptor;
import android.util.Log;

/** A VPN that only routes a private test subnet (no traffic of the device goes through it). */
public class DummyVpnService extends VpnService {
    private ParcelFileDescriptor tun;

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(2, DummyFgService.note(this, "Dummy VPN"));
        if (tun == null) {
            try {
                tun = new Builder().setSession("FrostDummyVpn").addAddress("10.77.0.2", 32).addRoute("10.77.0.0", 24).establish();
                Log.i(DummyActivity.TAG, "vpn up: " + (tun != null));
            } catch (Exception e) {
                Log.e(DummyActivity.TAG, "vpn failed", e);
            }
        }
        return START_STICKY;
    }

    @Override public void onDestroy() {
        try { if (tun != null) tun.close(); } catch (Exception ignored) {}
        super.onDestroy();
    }
}
