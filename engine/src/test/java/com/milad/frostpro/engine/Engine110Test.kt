package com.milad.frostpro.engine

import com.milad.frostpro.engine.BoostTargets.Candidate
import com.milad.frostpro.engine.BoostTargets.Policy
import com.milad.frostpro.engine.a11y.StopVerdict
import com.milad.frostpro.engine.a11y.StopVerdict.Button
import com.milad.frostpro.engine.a11y.StopVerdict.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.1.0: verification state machine, target filtering, idle memo, picker bulk actions. */
class Engine110Test {

    // ---- verification (HyperOS log: 266 false "greyed but still running") -----------------------------------

    @Test fun greyedButtonIsSuccessOnceStable() {
        // HyperOS: no process → greyed, FLAG_STOPPED still clear. First sight: look again.
        assertEquals(Step.Wait, StopVerdict.onButton(Button.DISABLED, 0, stoppedFlag = false))
        assertEquals(Step.Wait, StopVerdict.onButton(Button.DISABLED, StopVerdict.GREY_STABLE_MS - 1, false))
        assertEquals(Step.Ok(RunControl.NOT_RUNNING), StopVerdict.onButton(Button.DISABLED, StopVerdict.GREY_STABLE_MS, false))
    }

    @Test fun greyedAndStoppedFlagIsAlreadyStopped() {
        assertEquals(Step.Ok(RunControl.ALREADY_STOPPED), StopVerdict.onButton(Button.DISABLED, 0, stoppedFlag = true))
    }

    @Test fun enabledButtonIsClickedMissingWaits() {
        assertEquals(Step.Click, StopVerdict.onButton(Button.ENABLED, 0, false))
        assertEquals(Step.Click, StopVerdict.onButton(Button.ENABLED, 5_000, true))
        assertEquals(Step.Wait, StopVerdict.onButton(Button.MISSING, 5_000, false))
    }

    @Test fun afterConfirmButtonTurningGreyIsSuccessWithoutStoppedFlag() {
        val s = StopVerdict.afterConfirm(stoppedFlag = false, button = Button.DISABLED, dialogVisible = false, elapsedMs = 200, verifyMs = 1800, pressedAgain = false)
        assertEquals(Step.Ok(null), s)
    }

    @Test fun afterConfirmStoppedFlagIsSuccess() {
        assertEquals(Step.Ok(null), StopVerdict.afterConfirm(true, Button.ENABLED, true, 100, 1800, false))
    }

    @Test fun afterConfirmPressesOkAgainHalfwayOnce() {
        assertEquals(Step.Wait, StopVerdict.afterConfirm(false, Button.ENABLED, true, 500, 1800, false))
        assertEquals(Step.PressAgain, StopVerdict.afterConfirm(false, Button.ENABLED, true, 900, 1800, false))
        assertEquals(Step.Wait, StopVerdict.afterConfirm(false, Button.ENABLED, true, 1200, 1800, true))
    }

    @Test fun afterConfirmTimeoutDependsOnDialog() {
        assertEquals(Step.Fail(RunControl.DIALOG_STUCK), StopVerdict.afterConfirm(false, Button.ENABLED, true, 1800, 1800, true))
        assertEquals(Step.Ok(RunControl.UNVERIFIED), StopVerdict.afterConfirm(false, Button.ENABLED, false, 1800, 1800, true))
        assertEquals(Step.Ok(RunControl.UNVERIFIED), StopVerdict.afterConfirm(false, Button.MISSING, false, 2500, 1800, false))
    }

    @Test fun noDialogAfterTap() {
        assertEquals(Step.Ok(null), StopVerdict.noDialog(true, Button.ENABLED))
        assertEquals(Step.Ok(RunControl.NOT_RUNNING), StopVerdict.noDialog(false, Button.DISABLED))
        assertEquals(Step.Fail(RunControl.DIALOG_NOT_FOUND), StopVerdict.noDialog(false, Button.ENABLED))
        assertEquals(Step.Fail(RunControl.DIALOG_NOT_FOUND), StopVerdict.noDialog(false, Button.MISSING))
    }

    // ---- target filtering (overlays picked under "All" in the user's log) ---------------------------------

    private fun f(pkg: String, hasCode: Boolean = true, overlay: Boolean = false, lib: Boolean = false, system: Boolean = false, launchable: Boolean = true) =
        TargetFilter.Facts(pkg, hasCode, overlay, lib, system, launchable)

    @Test fun overlaysAndCodelessPackagesAreNeverTargets() {
        val self = "com.milad.frostpro"
        assertEquals(TargetFilter.Verdict.OVERLAY, TargetFilter.verdict(f("com.google.android.overlay.modules.documentsui", hasCode = false, overlay = true, system = true, launchable = false), self))
        assertEquals(TargetFilter.Verdict.NO_CODE, TargetFilter.verdict(f("com.android.wifi.resources.xiaomi", hasCode = false, system = true, launchable = false), self))
        assertEquals(TargetFilter.Verdict.LIBRARY, TargetFilter.verdict(f("com.google.android.trichromelibrary_672816433", lib = true, system = true, launchable = false), self))
        assertEquals(TargetFilter.Verdict.SELF, TargetFilter.verdict(f(self), self))
        assertEquals(TargetFilter.Verdict.OK, TargetFilter.verdict(f("com.v2ray.ang"), self))
        assertEquals(TargetFilter.Verdict.OK, TargetFilter.verdict(f("com.android.chrome", system = true), self))
    }

    @Test fun overlayAndLibraryNameRules() {
        assertTrue(TargetFilter.looksLikeOverlay("com.google.android.overlay.gmsconfig.common"))
        assertTrue(TargetFilter.looksLikeOverlay("android.aosp.overlay"))
        assertTrue(TargetFilter.looksLikeOverlay("com.android.wifi.resources.overlay.target"))
        assertTrue(TargetFilter.looksLikeOverlay("com.google.android.cellbroadcastreceiver.overlay.miui"))
        assertFalse(TargetFilter.looksLikeOverlay("com.overlayapp.player"))
        assertFalse(TargetFilter.looksLikeOverlay("org.telegram.messenger"))
        assertTrue(TargetFilter.looksLikeStaticLibrary("com.google.android.trichromelibrary_672816433"))
        assertFalse(TargetFilter.looksLikeStaticLibrary("com.example.library"))
    }

    @Test fun pickerVisibility() {
        val self = "com.milad.frostpro"
        val sys = f("com.miui.weather2", system = true)
        val overlay = f("com.google.android.overlay.x", hasCode = false, overlay = true, system = true, launchable = false)
        assertFalse(TargetFilter.visibleInPicker(sys, self, includeSystem = false, selected = false))
        assertTrue(TargetFilter.visibleInPicker(sys, self, includeSystem = true, selected = false))
        assertFalse(TargetFilter.visibleInPicker(overlay, self, includeSystem = true, selected = false))
        // an overlay picked in 1.0.2 stays visible so it can be unticked
        assertTrue(TargetFilter.visibleInPicker(overlay, self, includeSystem = false, selected = true))
        assertFalse(TargetFilter.visibleInPicker(f(self), self, includeSystem = true, selected = true))
    }

    // ---- idle memo -------------------------------------------------------------------------------------

    @Test fun idleMemoRules() {
        val now = 10_000_000L
        assertFalse(IdleMemo.shouldSkip(null, now, null))
        assertTrue(IdleMemo.shouldSkip(now - 60_000, now, null))
        // used again since → not skipped
        assertFalse(IdleMemo.shouldSkip(now - 60_000, now, now - 30_000))
        // used before it went idle → still skipped
        assertTrue(IdleMemo.shouldSkip(now - 60_000, now, now - 90_000))
        // too old → look again
        assertFalse(IdleMemo.shouldSkip(now - IdleMemo.MAX_AGE_MS - 1, now, null))
    }

    @Test fun boostSkipsIdleAppsOnlyWithoutExactList() {
        val apps = listOf(Candidate("a.app", false, false, true, 1), Candidate("b.app", false, false, true, 1))
        val p = Policy(self = "me", idle = setOf("a.app"))
        assertEquals(listOf("b.app"), BoostTargets.select(apps, p))
        // Shizuku/root exact list wins over the memo
        assertEquals(listOf("a.app"), BoostTargets.select(apps, p.copy(running = setOf("a.app"))))
    }

    // ---- picker bulk actions ---------------------------------------------------------------------------

    @Test fun selectAllAndDeselectAllActOnVisibleOnly() {
        val sel = setOf("hidden.selected", "v1")
        val visible = listOf("v1", "v2", "v3")
        assertEquals(setOf("hidden.selected", "v1", "v2", "v3"), PickerSelection.selectAll(sel, visible))
        assertEquals(setOf("hidden.selected"), PickerSelection.deselectAll(sel, visible))
        assertEquals(setOf("hidden.selected", "v2", "v3"), PickerSelection.invert(sel, visible))
        assertEquals(1, PickerSelection.countIn(sel, visible))
        assertEquals(sel, PickerSelection.selectAll(sel, emptyList()))
    }

    @Test fun systemSelectedCount() {
        assertEquals(2, PickerSelection.systemSelected(setOf("a", "s1", "s2")) { it.startsWith("s") })
    }
}
