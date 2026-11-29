package com.rostomusic.app.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates the app's baseline profile on a connected device or emulator:
 * `./gradlew :baselineprofile:generateBaselineProfile`.
 * The generated profile is written to `app/src/main/baseline-prof.txt` — it is produced
 * by running the app, never written by hand.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() {
        rule.collect("com.rostomusic.app") {
            pressHome()
            startActivityAndWait()
        }
    }
}
