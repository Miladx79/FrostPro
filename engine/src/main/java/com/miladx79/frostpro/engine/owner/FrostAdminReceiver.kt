package com.miladx79.frostpro.engine.owner

import android.app.admin.DeviceAdminReceiver

/** Device-admin receiver for the Device Owner backend (set with `adb shell dpm set-device-owner …`). */
class FrostAdminReceiver : DeviceAdminReceiver()
