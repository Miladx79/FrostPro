/*
 * FrostPro — Copyright (C) 2026 Miladx79
 * Portions adapted from SD Maid SE — Copyright (C) darken (d4rken-org) and contributors
 * (https://github.com/d4rken-org/sdmaid-se), licensed under the GNU General Public License v3.0.
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public
 * License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later
 * version. This program is distributed WITHOUT ANY WARRANTY; see <https://www.gnu.org/licenses/>.
 */
package com.milad.frostpro.engine.a11y

import com.milad.frostpro.engine.RunControl

/**
 * The verification rules of one accessibility force-stop (1.1.0). Pure, unit-tested; the service feeds it what it sees.
 *
 * Why it changed: 1.0.2 trusted only ApplicationInfo.FLAG_STOPPED. That flag means "force-stopped and not launched
 * since", not "not running". On HyperOS / MIUI the App-info button is greyed whenever the app has **no process** — also
 * for apps the system killed earlier, which keep FLAG_STOPPED = false — so 1.0.2 reported hundreds of false
 * "greyed out but still running" failures. AOSP enables the button iff FLAG_STOPPED is clear
 * (AppButtonsPreferenceController.updateForceStopButton), so on AOSP greyed means "already stopped".
 * Either way there is nothing left to stop. SD Maid SE (GPL-3.0, d4rken-org) treats a disabled button as success on
 * AOSP, MIUI and HyperOS; FrostPro now does the same, after a short re-read so a transient state is not trusted.
 *
 * After Force stop → OK, the reliable signal on every ROM is the page's button turning disabled (AOSP: FLAG_STOPPED is
 * now set; HyperOS: the process is gone), or FLAG_STOPPED itself.
 */
object StopVerdict {

    enum class Button { ENABLED, DISABLED, MISSING }

    sealed interface Step {
        /** Finished successfully; [note] = remark for History (null = plain success). */
        data class Ok(val note: String?) : Step
        data class Fail(val reason: String) : Step
        /** Tap the Force-stop button. */
        data object Click : Step
        /** Look again a moment later. */
        data object Wait : Step
        /** Press the dialog's OK once more (the first press may not have landed). */
        data object PressAgain : Step
    }

    /** How long a greyed button must stay greyed before it is believed (ms). */
    const val GREY_STABLE_MS = 350L

    /**
     * The button was found on the App-info page.
     * @param greyedForMs how long it has been seen greyed in a row (0 on first sight)
     * @param stoppedFlag ApplicationInfo.FLAG_STOPPED right now
     */
    fun onButton(button: Button, greyedForMs: Long, stoppedFlag: Boolean): Step = when (button) {
        Button.ENABLED -> Step.Click
        Button.DISABLED -> when {
            stoppedFlag -> Step.Ok(RunControl.ALREADY_STOPPED)
            greyedForMs >= GREY_STABLE_MS -> Step.Ok(RunControl.NOT_RUNNING)
            else -> Step.Wait
        }
        Button.MISSING -> Step.Wait
    }

    /**
     * Polled after the dialog's OK was pressed.
     * @param elapsedMs since the OK press; [verifyMs] = how long to wait in total
     */
    fun afterConfirm(
        stoppedFlag: Boolean,
        button: Button,
        dialogVisible: Boolean,
        elapsedMs: Long,
        verifyMs: Long,
        pressedAgain: Boolean,
    ): Step = when {
        stoppedFlag || button == Button.DISABLED -> Step.Ok(null)
        elapsedMs < verifyMs -> if (dialogVisible && !pressedAgain && elapsedMs >= verifyMs / 2) Step.PressAgain else Step.Wait
        dialogVisible -> Step.Fail(RunControl.DIALOG_STUCK)
        // The dialog closed (OK was accepted) but nothing changed yet: an app bound by the system (Always-on VPN,
        // accessibility / notification listener…) or one that restarts itself. Counted as done, with a remark.
        else -> Step.Ok(RunControl.UNVERIFIED)
    }

    /** No confirmation dialog appeared after tapping Force stop. */
    fun noDialog(stoppedFlag: Boolean, buttonNow: Button): Step = when {
        stoppedFlag -> Step.Ok(null)
        // Tapped a label whose button was actually disabled (custom bottom bars without clickable nodes).
        buttonNow == Button.DISABLED -> Step.Ok(RunControl.NOT_RUNNING)
        else -> Step.Fail(RunControl.DIALOG_NOT_FOUND)
    }
}
