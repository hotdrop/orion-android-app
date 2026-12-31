package jp.hotdrop.orion.model

import org.junit.Assert.assertEquals
import org.junit.Test

class AvatarPositionTest {
    @Test
    fun startsAboveBottomRightCorner() {
        assertEquals(AvatarPosition(x = 1f, y = 1f), AvatarPosition())
    }

    @Test
    fun dropKeepsInteriorPositionWithoutSnapping() {
        val moved = AvatarPosition().dropped(left = 75f, top = 125f, travelX = 300f, travelY = 500f)

        assertEquals(AvatarPosition(x = 0.25f, y = 0.25f), moved)
    }

    @Test
    fun dragBeyondWindowStaysWithinAvailableArea() {
        val moved = AvatarPosition().dropped(left = -20f, top = 510f, travelX = 300f, travelY = 500f)

        assertEquals(AvatarPosition(x = 0f, y = 1f), moved)
    }

    @Test
    fun keyboardCanLeaveNoVerticalTravel() {
        val original = AvatarPosition(x = 0.1f, y = 0.6f)
        val moved = original.dropped(left = 150f, top = 0f, travelX = 300f, travelY = 0f)

        assertEquals(AvatarPosition(x = 0.5f, y = 0.6f), moved)
    }

    @Test
    fun keyboardOnlyMovesAnObstructedAvatarAndClosingRestoresIt() {
        val saved = AvatarPosition(x = 0.4f, y = 0.5f)

        assertEquals(250f, saved.visibleTop(fullTravel = 500f, available = 400f), 0.001f)
        assertEquals(160f, saved.visibleTop(fullTravel = 500f, available = 160f), 0.001f)
        assertEquals(250f, saved.visibleTop(fullTravel = 500f, available = 500f), 0.001f)
    }
}
