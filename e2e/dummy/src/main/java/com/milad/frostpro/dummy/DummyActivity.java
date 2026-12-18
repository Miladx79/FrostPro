package com.milad.frostpro.dummy;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.VpnService;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Random;

/**
 * E2E helper. Extras (am start -n pkg/.DummyActivity ...):
 *   --ei cache_mb N     write N MB of random bytes into cache/ (replaces what is there)
 *   --es svc fg|bg|vpn  start a foreground service, a plain background service, or the VpnService
 *   --ez finish true    finish right after setting up
 *   --es nonce X        write X to files/ready.txt once the setup is done (the test waits for it)
 *   --ez shield true    2.0.1: two big buttons FROST-TOP / FROST-BOTTOM; each click appends "top" / "bottom" to
 *                       files/clicks.txt. FROST-TOP filters touches when obscured, like a security app's sheet.
 * Always writes the data sentinels (files/sentinel.txt, shared_prefs/sentinel.xml, databases/sentinel.db) once;
 * the tests read them back with run-as and fail if a cache clean ever removed them.
 */
public class DummyActivity extends Activity {
    static final String TAG = "FrostDummy";
    public static final String SENTINEL = "FROST-E2E-SENTINEL-DO-NOT-DELETE";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent i = getIntent();
        if (i.getBooleanExtra("shield", false)) shieldUi();
        else {
            TextView tv = new TextView(this);
            tv.setText(getPackageName());
            tv.setTextSize(22);
            setContentView(tv);
        }
        try {
            writeSentinels(this);
            int mb = i.getIntExtra("cache_mb", 0);
            if (mb > 0) writeCache(this, mb);
            String svc = i.getStringExtra("svc");
            if ("fg".equals(svc)) startForegroundService(new Intent(this, DummyFgService.class));
            else if ("bg".equals(svc)) startService(new Intent(this, DummyBgService.class));
            else if ("vpn".equals(svc)) {
                Intent consent = VpnService.prepare(this);
                if (consent == null) startService(new Intent(this, DummyVpnService.class));
                else Log.w(TAG, "VPN consent missing (appops set " + getPackageName() + " ACTIVATE_VPN allow)");
            }
            Log.i(TAG, "ready " + getPackageName() + " cache_mb=" + mb + " svc=" + svc);
            // Tells the test this launch's setup is complete (cache written and synced), so it never races the fill.
            String nonce = i.getStringExtra("nonce");
            if (nonce != null) try (FileOutputStream o = new FileOutputStream(new File(getFilesDir(), "ready.txt"))) {
                o.write(nonce.getBytes("UTF-8")); o.getFD().sync();
            }
        } catch (Exception e) {
            Log.e(TAG, "setup failed", e);
        }
        if (i.getBooleanExtra("finish", false)) finish();
    }

    private void shieldUi() {
        new File(getFilesDir(), "clicks.txt").delete();
        android.widget.LinearLayout col = new android.widget.LinearLayout(this);
        col.setOrientation(android.widget.LinearLayout.VERTICAL);
        for (String which : new String[] {"top", "bottom"}) {
            android.widget.Button b = new android.widget.Button(this);
            b.setText("FROST-" + which.toUpperCase(java.util.Locale.ROOT));
            if (which.equals("top")) b.setFilterTouchesWhenObscured(true);
            b.setOnClickListener(v -> {
                try (FileOutputStream o = new FileOutputStream(new File(getFilesDir(), "clicks.txt"), true)) {
                    o.write((which + "\n").getBytes("UTF-8")); o.getFD().sync();
                } catch (Exception e) { Log.e(TAG, "click log", e); }
                Log.i(TAG, "click " + which);
            });
            col.addView(b, new android.widget.LinearLayout.LayoutParams(-1, 0, 1f));
        }
        setContentView(col);
    }

    static void writeSentinels(Context c) throws Exception {
        File f = new File(c.getFilesDir(), "sentinel.txt");
        if (!f.exists()) try (FileOutputStream o = new FileOutputStream(f)) { o.write(SENTINEL.getBytes("UTF-8")); }
        SharedPreferences p = c.getSharedPreferences("sentinel", MODE_PRIVATE);
        if (!SENTINEL.equals(p.getString("v", null))) p.edit().putString("v", SENTINEL).commit();
        File db = c.getDatabasePath("sentinel.db");
        if (!db.exists()) {
            db.getParentFile().mkdirs();
            try (FileOutputStream o = new FileOutputStream(db)) { o.write(SENTINEL.getBytes("UTF-8")); }
        }
    }

    static void writeCache(Context c, int mb) throws Exception {
        File dir = new File(c.getCacheDir(), "blobs");
        dir.mkdirs();
        Random r = new Random();
        byte[] buf = new byte[1 << 20];
        for (int n = 0; n < mb; n++) {
            r.nextBytes(buf);
            try (FileOutputStream o = new FileOutputStream(new File(dir, "blob" + n + ".bin"))) { o.write(buf); o.getFD().sync(); }
        }
        File code = new File(c.getCodeCacheDir(), "jit-like.bin");
        try (FileOutputStream o = new FileOutputStream(code)) { r.nextBytes(buf); o.write(buf, 0, 256 * 1024); }
    }
}
