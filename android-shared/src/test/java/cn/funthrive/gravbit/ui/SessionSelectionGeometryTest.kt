package cn.funthrive.gravbit.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionSelectionGeometryTest {
    @Test fun unclippedCircleUsesRowCenter() {
        assertEquals(146f, SessionSelectionGeometry.visibleCircleY(120f, 172f, 100f, 500f)!!, 0f)
    }

    @Test fun topClippedCirclePinsToViewportTop() {
        assertEquals(100f, SessionSelectionGeometry.visibleCircleY(75f, 115f, 100f, 500f)!!, 0f)
    }

    @Test fun onePixelIntersectionStillHasCircle() {
        assertEquals(100f, SessionSelectionGeometry.visibleCircleY(80f, 101f, 100f, 500f)!!, 0f)
        assertNull(SessionSelectionGeometry.visibleCircleY(500f, 510f, 100f, 500f))
        assertNull(SessionSelectionGeometry.visibleCircleY(600f, 610f, 100f, 500f))
        assertNull(SessionSelectionGeometry.visibleCircleY(80f, 120f, 100f, 100f))
    }

    @Test fun bottomPaddingSliverStillHasCircle() {
        assertEquals(499f, SessionSelectionGeometry.visibleCircleY(499f, 539f, 100f, 500f)!!, 0f)
    }

    @Test fun selectionMenuPrefersAboveWithoutIntersection() {
        assertEquals(222f, SelectionMenuGeometry.menuY(300f, 340f, 68f, 10f, 80f, 800f, 24f), 0f)
    }

    @Test fun selectionMenuFallsBelowWhenAboveDoesNotFit() {
        assertEquals(350f, SelectionMenuGeometry.menuY(100f, 340f, 68f, 10f, 80f, 800f, 24f), 0f)
    }

    @Test fun longSelectionPinsBelowTitleBar() {
        assertEquals(104f, SelectionMenuGeometry.menuY(90f, 780f, 68f, 10f, 80f, 800f, 24f), 0f)
    }
}
