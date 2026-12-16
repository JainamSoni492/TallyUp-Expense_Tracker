package com.example.tallyup.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoPlaceTest {
    @Test fun temporaryLabelIsRecognised() {
        assertTrue(AutoPlace.isTemporary(LocationHelper.coordsLabel(22.30720, 73.18120)))
        assertTrue(AutoPlace.isTemporary("-33.86880, 151.20930"))
    }

    @Test fun realNamesAreNotTemporary() {
        assertFalse(AutoPlace.isTemporary("Alkapuri, Vadodara"))
        assertFalse(AutoPlace.isTemporary("Shop 12, 22.3, 73.1"))
        assertFalse(AutoPlace.isTemporary(null))
    }
}
