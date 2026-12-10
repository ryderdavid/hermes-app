package com.ryderdavid.hermes.ui.theme

import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Test

class HermesTypographyTest {
    @Test fun bodyStylesUseFlutterTightSpacing() {
        val t = hermesTypography(1f)
        assertEquals(16.sp, t.bodyLarge.fontSize)
        assertEquals(22.sp, t.bodyLarge.lineHeight)
        assertEquals(0.25.sp, t.bodyLarge.letterSpacing)

        assertEquals(14.sp, t.bodyMedium.fontSize)
        assertEquals(18.sp, t.bodyMedium.lineHeight)
        assertEquals(0.125.sp, t.bodyMedium.letterSpacing)

        assertEquals(12.sp, t.bodySmall.fontSize)
        assertEquals(15.sp, t.bodySmall.lineHeight)
        assertEquals(0.2.sp, t.bodySmall.letterSpacing)
    }

    @Test fun scalingPreservesTrackingAndScalesLineHeight() {
        val t = hermesTypography(1.5f)
        assertEquals(24.sp, t.bodyLarge.fontSize)
        assertEquals(33.sp, t.bodyLarge.lineHeight)
        assertEquals(0.25.sp, t.bodyLarge.letterSpacing)
    }
}
