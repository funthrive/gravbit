package cn.funthrive.gravbit.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerSwipePolicyTest {
    @Test fun openingStartsOnlyInsideTheBandPastTheSystemBackInset() {
        assertFalse(drawerSwipeCanStart(23f, true, 24f, 376f, 44f))
        assertTrue(drawerSwipeCanStart(24f, true, 24f, 376f, 44f))
        assertTrue(drawerSwipeCanStart(67f, true, 24f, 376f, 44f))
        assertFalse(drawerSwipeCanStart(68f, true, 24f, 376f, 44f))
        assertFalse(drawerSwipeCanStart(200f, true, 24f, 376f, 44f))
    }

    @Test fun closingAllowsThePanelAndScrimPastSystemBackInsets() {
        assertFalse(drawerSwipeCanStart(12f, false, 24f, 376f, 44f))
        assertTrue(drawerSwipeCanStart(110f, false, 24f, 376f, 44f))
        assertTrue(drawerSwipeCanStart(360f, false, 24f, 376f, 44f))
        assertFalse(drawerSwipeCanStart(376f, false, 24f, 376f, 44f))
    }

    @Test fun tapJitterAndShortRightwardMovementStayUnconsumed() {
        assertEquals(DrawerSwipeDecision.WAIT, drawerSwipeDecision(4f, 2f, true, 8f, 18f))
        assertEquals(DrawerSwipeDecision.WAIT, drawerSwipeDecision(17f, 3f, true, 8f, 18f))
        assertEquals(DrawerSwipeDecision.START, drawerSwipeDecision(18f, 3f, true, 8f, 18f))
    }

    @Test fun firstMovementYieldsVerticalDiagonalAndWrongDirectionGestures() {
        assertEquals(DrawerSwipeDecision.YIELD, drawerSwipeDecision(2f, 8f, true, 8f, 18f))
        assertEquals(DrawerSwipeDecision.YIELD, drawerSwipeDecision(20f, 12f, true, 8f, 18f))
        assertEquals(DrawerSwipeDecision.YIELD, drawerSwipeDecision(-20f, 2f, true, 8f, 18f))
        assertEquals(DrawerSwipeDecision.YIELD, drawerSwipeDecision(9f, 2f, false, 8f, 8f))
        assertEquals(DrawerSwipeDecision.START, drawerSwipeDecision(-9f, 2f, false, 8f, 8f))
    }
}
