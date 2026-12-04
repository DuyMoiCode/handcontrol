package vn.duymoicode.handcontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.duymoicode.handcontrol.gesture.PinchGate
import vn.duymoicode.handcontrol.gesture.PinchState

/**
 * Cổng chạm ngón: phải xác nhận 2 khung mới coi là chạm (chống nhiễu), và có trễ khi nhả
 * (không nhấp nháy khi ngón cái lơ lửng quanh ngưỡng).
 */
class PinchGateTest {

    @Test
    fun needsTwoConsecutiveFramesToPress() {
        val gate = PinchGate(enterRatio = 0.45f, releaseRatio = 0.70f, confirmFrames = 2)

        // xa → IDLE
        assertEquals(PinchState.IDLE, gate.update(0.95f).state)

        // khung đầu tiên chạm: mới là ỨNG VIÊN, chưa bắn
        val first = gate.update(0.40f)
        assertEquals(PinchState.CANDIDATE, first.state)
        assertFalse("khung đầu chưa được bắn tap", first.pressedEdge)

        // khung thứ hai liên tiếp → PRESSED, có cạnh lên
        val second = gate.update(0.40f)
        assertEquals(PinchState.PRESSED, second.state)
        assertTrue("khung thứ hai mới bắn tap", second.pressedEdge)

        // vẫn giữ chạm thì không bắn lại (không lặp press)
        val third = gate.update(0.42f)
        assertEquals(PinchState.PRESSED, third.state)
        assertFalse(third.pressedEdge)
    }

    @Test
    fun hysteresisKeepsPressedUntilReleaseThreshold() {
        val gate = PinchGate(enterRatio = 0.45f, releaseRatio = 0.70f, confirmFrames = 1)
        gate.update(0.30f)
        assertEquals(PinchState.PRESSED, gate.state)

        // 0.6 nằm giữa enter và release → vẫn coi là đang chạm
        val mid = gate.update(0.60f)
        assertEquals(PinchState.PRESSED, mid.state)
        assertFalse(mid.releasedEdge)

        // vượt 0.70 → nhả
        val released = gate.update(0.85f)
        assertEquals(PinchState.IDLE, released.state)
        assertTrue(released.releasedEdge)
    }

    @Test
    fun singleNoisyFrameDoesNotPress() {
        val gate = PinchGate(enterRatio = 0.45f, releaseRatio = 0.70f, confirmFrames = 2)
        assertEquals(PinchState.CANDIDATE, gate.update(0.40f).state)
        // khung sau lại xa → huỷ ứng viên, không bắn
        assertEquals(PinchState.IDLE, gate.update(0.90f).state)
        assertEquals(PinchState.CANDIDATE, gate.update(0.40f).state)
        assertEquals(PinchState.PRESSED, gate.update(0.40f).state)
    }

    /**
     * Ngưỡng phải chỉnh được. Lỗi gặp trên máy: để 0,45 thì khi hai đầu ngón **rời nhau** (đo được
     * ~0,40) đã bị coi là chạm → tap liên tục. Hạ ngưỡng xuống 0,30 thì 0,40 không còn kích hoạt.
     */
    @Test
    fun thresholdIsAdjustableAndSeparatesRestingHand() {
        val gate = PinchGate(enterRatio = 0.30f, releaseRatio = 0.30f * 1.55f, confirmFrames = 2)

        // tay thả lỏng, hai đầu ngón rời nhau ~0,40 → KHÔNG được coi là chạm
        repeat(5) {
            val t = gate.update(0.40f)
            assertEquals("0,40 với ngưỡng 0,30 phải là IDLE", PinchState.IDLE, t.state)
            assertFalse(t.pressedEdge)
        }

        // chạm thật (0,20) → xác nhận sau 2 khung
        assertEquals(PinchState.CANDIDATE, gate.update(0.20f).state)
        assertEquals(PinchState.PRESSED, gate.update(0.20f).state)

        // nhả: 0,44 vẫn giữ (dưới 0,465), 0,50 mới nhả
        assertEquals(PinchState.PRESSED, gate.update(0.44f).state)
        assertEquals(PinchState.IDLE, gate.update(0.50f).state)
    }

    @Test
    fun defaultThresholdIsStricterThanOldValue() {
        val gate = PinchGate()
        assertTrue("ngưỡng mặc định phải thấp hơn 0,45 cũ", gate.enterRatio < 0.45f)
        // giá trị đo thực tế khi thả tay (~0,40) không được kích hoạt
        repeat(3) { assertEquals(PinchState.IDLE, gate.update(0.40f).state) }
    }

    @Test
    fun resetClearsState() {
        val gate = PinchGate(confirmFrames = 1)
        gate.update(0.2f)
        assertEquals(PinchState.PRESSED, gate.state)
        gate.reset()
        assertEquals(PinchState.IDLE, gate.state)
    }
}
