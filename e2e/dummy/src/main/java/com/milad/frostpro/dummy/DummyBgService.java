package com.milad.frostpro.dummy;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** A plain started service (keeps the process alive for a while after the activity is left). */
public class DummyBgService extends Service {
    @Override public int onStartCommand(Intent intent, int flags, int startId) { return START_STICKY; }
    @Override public IBinder onBind(Intent intent) { return null; }
}
