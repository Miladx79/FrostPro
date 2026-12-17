package com.milad.frostpro.dummy;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

/** A foreground service that keeps running (like a music player): Boost must leave it alone by default. */
public class DummyFgService extends Service {
    static Notification note(Context c, String text) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("dummy", "Dummy", NotificationManager.IMPORTANCE_LOW));
        return new Notification.Builder(c, "dummy").setContentTitle(text).setSmallIcon(android.R.drawable.ic_media_play).build();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(1, note(this, "Dummy foreground service"));
        return START_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
