package cn.funthrive.gravbit.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionSelectionGeometryTest {
    @Test fun unclippedCircleUsesContentFirstLine() {
        assertEquals(130f, SessionSelectionGeometry.circleY(130f, 100f), 0f)
    }

    @Test fun topClippedCirclePinsToViewportTop() {
        assertEquals(100f, SessionSelectionGeometry.circleY(80f, 100f), 0f)
    }

    @Test fun onePixelIntersectionStillHasCircle() {
        assertEquals(100f, SessionSelectionGeometry.visibleCircleY(100f, 100f, 101f, 100f, 500f)!!, 0f)
        assertNull(SessionSelectionGeometry.visibleCircleY(500f, 500f, 510f, 100f, 500f))
        assertNull(SessionSelectionGeometry.visibleCircleY(600f, 600f, 610f, 100f, 500f))
    }

    @Test fun viewportShorterThanOnePixelHasNoCircle() {
        assertNull(SessionSelectionGeometry.visibleCircleY(80f, 95f, 120f, 100f, 100f))
        assertNull(SessionSelectionGeometry.visibleCircleY(80f, 95f, 120f, 100f, 100.5f))
        assertEquals(100f, SessionSelectionGeometry.visibleCircleY(80f, 95f, 120f, 100f, 101f)!!, 0f)
    }

    @Test fun bottomPaddingSliverStillHasCircle() {
        assertEquals(499f, SessionSelectionGeometry.visibleCircleY(490f, 505f, 510f, 100f, 500f)!!, 0f)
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
