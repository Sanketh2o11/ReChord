package com.music.bitchord.ui.lockscreen

import android.content.ComponentName
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.data.settings.AppSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LockScreenDefaultsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun overlay(mode: String) {
        val output = instrumentation.uiAutomation
            .executeShellCommand("appops set ${context.packageName} SYSTEM_ALERT_WINDOW $mode")
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }

    private fun awaitOverlay(expected: Boolean) {
        val end = SystemClock.uptimeMillis() + 5_000
        while (LockScreenAccess.canDrawOverlays(context) != expected && SystemClock.uptimeMillis() < end) {
            SystemClock.sleep(100)
        }
        assertEquals(expected, LockScreenAccess.canDrawOverlays(context))
    }

    @After fun restore() = overlay("default")

    @Test fun offByDefault() {
        assertFalse(AppSettings.lockScreenPlayer.value)
    }

    @Test fun followsTheOverlayPermission() {
        overlay("deny")
        awaitOverlay(false)
        assertFalse(LockScreenAccess.granted(context))
        overlay("allow")
        awaitOverlay(true)
        // The emulator is not MIUI, so the overlay switch is the only one left.
        assertTrue(LockScreenAccess.granted(context))
    }

    @Test fun activityIsNotExported() {
        val info = context.packageManager.getActivityInfo(
            ComponentName(context, LockScreenActivity::class.java),
            0,
        )
        assertFalse(info.exported)
    }
}
