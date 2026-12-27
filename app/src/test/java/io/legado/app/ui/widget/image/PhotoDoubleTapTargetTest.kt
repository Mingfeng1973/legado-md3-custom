package io.legado.app.ui.widget.image

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.sqrt

class PhotoDoubleTapTargetTest {

    @Test
    fun `reader preview uses a balanced midpoint then max then reset`() {
        val midpoint = sqrt(8f)
        assertEquals(midpoint, photoDoubleTapTargetScale(1f, 8f), 0.001f)
        assertEquals(8f, photoDoubleTapTargetScale(midpoint, 8f), 0.001f)
        assertEquals(1f, photoDoubleTapTargetScale(8f, 8f), 0f)
    }

    @Test
    fun `photo dialog uses a balanced midpoint for its own max`() {
        val midpoint = sqrt(2.5f)
        assertEquals(midpoint, photoDoubleTapTargetScale(1f, 2.5f), 0.001f)
        assertEquals(2.5f, photoDoubleTapTargetScale(midpoint, 2.5f), 0.001f)
    }

    @Test
    fun `invalid max falls back to fit`() {
        assertEquals(1f, photoDoubleTapTargetScale(1f, 0f), 0f)
    }
}
