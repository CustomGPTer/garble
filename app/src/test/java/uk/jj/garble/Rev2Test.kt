// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import uk.jj.garble.security.PickerHold

/** Checks for the fixes in 1.0.2. */
@RunWith(RobolectricTestRunner::class)
class Rev2Test {
    @Test fun pickerHoldIsLimitedAndEnds() {
        assertEquals(0L, PickerHold.remaining())
        PickerHold.start()
        val r = PickerHold.remaining()
        assertTrue(r in 1..PickerHold.MAX_MS)
        PickerHold.end()
        assertEquals(0L, PickerHold.remaining())
    }
}
