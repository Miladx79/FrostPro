package com.milad.frostpro.e2e

import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.milad.frostpro.e2e.E2E.CACHE
import com.milad.frostpro.e2e.E2E.assertSentinels
import com.milad.frostpro.e2e.E2E.device
import com.milad.frostpro.e2e.E2E.home
import com.milad.frostpro.e2e.E2E.launch
import com.milad.frostpro.e2e.E2E.sh
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.regex.Pattern

/**
 * Records AOSP's App info, storage page and "Delete app data?" dialog as window dumps (recorded_api<N>_*.xml in the
 * artifact) — fixtures for the JVM tests of the clear-cache screen readers. The dialog is closed with Cancel and the
 * dummy's data sentinels are checked afterwards.
 */
@RunWith(AndroidJUnit4::class)
class RecordScreensTest {
    @get:Rule val shots = FailureShots()

    @Before fun setUp() { E2E.prepare() }

    private fun dump(name: String) {
        SystemClock.sleep(800)
        device.waitForIdle(2_000)
        val f = File(E2E.ctx.getExternalFilesDir(null), "recorded_api${Build.VERSION.SDK_INT}_$name.xml")
        device.dumpWindowHierarchy(f)
        sh("cp ${f.absolutePath} ${E2E.OUT_DIR}/${f.name}")
        sh("screencap -p ${E2E.OUT_DIR}/recorded_api${Build.VERSION.SDK_INT}_$name.png")
    }

    @Test fun recordAospClearCacheScreens() {
        launch(CACHE, "--ei cache_mb 3", finish = true); home()
        sh("am start -W -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:$CACHE")
        assertNotNull(device.wait(Until.findObject(By.text("Frost Dummy Cache")), 8_000))
        dump("app_info")
        val storage = device.wait(Until.findObject(By.text(Pattern.compile("Storage( & cache| and cache| usage)?"))), 5_000)
            ?: device.findObject(By.scrollable(true))?.let { it.scroll(androidx.test.uiautomator.Direction.DOWN, 0.6f); device.wait(Until.findObject(By.text(Pattern.compile("Storage.*"))), 3_000) }
        assertNotNull("storage entry", storage)
        storage!!.click()
        assertNotNull(device.wait(Until.findObject(By.text("Clear cache")), 8_000))
        SystemClock.sleep(1500) // sizes are computed asynchronously
        dump("storage")
        val clearStorage = device.findObject(By.text(Pattern.compile("Clear (storage|data)")))
        if (clearStorage != null) {
            clearStorage.click()
            val cancel = device.wait(Until.findObject(By.res("android:id/button2")), 5_000)
            dump("delete_app_data_dialog")
            assertNotNull("Cancel on the delete dialog", cancel)
            cancel.click()
            SystemClock.sleep(800)
        }
        sh("input keyevent KEYCODE_BACK"); sh("input keyevent KEYCODE_BACK"); home()
        assertSentinels(CACHE, "recording the AOSP screens (dialog cancelled)")
    }
}
