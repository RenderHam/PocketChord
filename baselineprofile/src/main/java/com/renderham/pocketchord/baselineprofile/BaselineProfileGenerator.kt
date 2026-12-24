package com.renderham.pocketchord.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Records the Baseline Profile for PocketChord: cold start plus a light
 * interaction pass so first-run frame times improve (stability-plan F18).
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generateProfile() {
        rule.collect(packageName = "com.renderham.pocketchord") {
            pressHome()
            startActivityAndWait()
            // Cold start: wait for the first frame, then let the looper
            // session restore settle before touching anything.
            device.wait(Until.hasObject(By.pkg(packageName).depth(0)), 10_000)
            Thread.sleep(750)
            // Tap the scale chip (text "Maj" by default) — a cheap,
            // guaranteed-visible interaction. Null-safe: skip if not found.
            device.wait(Until.findObject(By.text("Maj")), 3_000)?.click()
            Thread.sleep(500)
        }
    }
}
