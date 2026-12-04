package vn.duymoicode.handcontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.duymoicode.handcontrol.gesture.ProximityLatch

/**
 * Chốt tiệm cận có trễ: vào "gần" ở ≤ 5 cm, chỉ nhả khi > 8 cm.
 *
 * Đây là logic Phase 2 sẽ dùng để tránh bật/tắt liên tục khi tay lơ lửng trước cảm biến.
 */
class ProximityLatchTest {

    @Test
    fun nearBelowEnterAndFarOnlyBeyondRelease() {
        val latch = ProximityLatch(nearCm = 5f, farCm = 8f)

        assertFalse("10 cm thì chưa gần", latch.near)
        assertFalse("10 cm không đổi trạng thái", latch.update(10f, maxRangeCm = 20f))

        assertTrue("5 cm → vào gần", latch.update(5f, maxRangeCm = 20f))
        assertTrue(latch.near)

        // 6–8 cm: vẫn giữ "gần" (đây là vùng trễ)
        assertFalse("6 cm không đổi", latch.update(6f, maxRangeCm = 20f))
        assertTrue(latch.near)
        assertFalse("8 cm vẫn giữ", latch.update(8f, maxRangeCm = 20f))
        assertTrue(latch.near)

        // > 8 cm mới nhả
        assertTrue("9 cm → nhả", latch.update(9f, maxRangeCm = 20f))
        assertFalse(latch.near)
    }

    @Test
    fun binarySensorBehavesLikeTrigger() {
        // Cảm biến nhị phân chỉ trả 0 (gần) hoặc maxRange (xa) — maxRange 5 cm < farCm 8 cm,
        // nên nếu áp ngưỡng cm thì sẽ KHÔNG BAO GIỜ nhả. Phải xử lý riêng.
        val latch = ProximityLatch(nearCm = 5f, farCm = 8f)
        assertTrue("0 cm → gần", latch.update(0f, maxRangeCm = 5f))
        assertTrue(latch.near)
        assertFalse("vẫn 0 thì không đổi", latch.update(0f, maxRangeCm = 5f))
        assertTrue("5 cm (= maxRange) → nhả", latch.update(5f, maxRangeCm = 5f))
        assertFalse(latch.near)
    }

    @Test
    fun binaryDetectionByMaxRange() {
        assertTrue("maxRange 5 cm → nhị phân", ProximityLatch.isBinary(5f))
        assertTrue("maxRange 0 → nhị phân", ProximityLatch.isBinary(0f))
        assertFalse("maxRange 10 cm → đo được", ProximityLatch.isBinary(10f))
        assertFalse("maxRange 20 cm → đo được", ProximityLatch.isBinary(20f))
        assertFalse("cảm biến ToF 100 cm → đo được", ProximityLatch.isBinary(100f))
    }

    @Test
    fun resetReturnsToFar() {
        val latch = ProximityLatch()
        latch.update(0f)
        assertTrue(latch.near)
        latch.reset()
        assertFalse(latch.near)
        assertEquals(false, latch.near)
    }
}
