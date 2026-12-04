package vn.duymoicode.handcontrol

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.duymoicode.handcontrol.gesture.OpenPalmDetector

class OpenPalmDetectorTest {

    /** Dựng 21 khớp giả: cổ tay dưới, các ngón hướng lên; tham số quyết định duỗi hay co. */
    private fun hand(extended: List<Int>, fan: Float = 0.02f, scale: Float = 1f): FloatArray {
        val pts = FloatArray(42)
        fun put(i: Int, x: Float, y: Float) {
            pts[i * 2] = 0.5f + (x - 0.5f) * scale
            pts[i * 2 + 1] = 0.5f + (y - 0.5f) * scale
        }
        put(0, 0.50f, 0.85f)                                  // cổ tay
        val mcp = listOf(5 to 0.44f, 9 to 0.50f, 13 to 0.56f, 17 to 0.61f)
        val pipJoints = listOf(6, 10, 14, 18)
        val tipJoints = listOf(8, 12, 16, 20)
        mcp.forEachIndexed { idx, (joint, x) ->
            put(joint, x, 0.62f)
            val pip = pipJoints[idx]
            val tip = tipJoints[idx]
            val isOut = idx in extended
            val fanX = x + (x - 0.5f) * (fan * 10f)
            put(pip, x, if (isOut) 0.54f else 0.66f)            // PIP: duỗi thì đi lên
            put(tip, fanX, if (isOut) 0.44f else 0.70f)         // đầu ngón: duỗi thì cao hơn
        }
        val thumbOut = 4 in extended
        put(1, 0.44f, 0.78f)
        put(2, 0.40f, 0.74f)
        put(3, if (thumbOut) 0.34f else 0.44f, if (thumbOut) 0.70f else 0.78f)
        put(4, if (thumbOut) 0.30f else 0.46f, if (thumbOut) 0.66f else 0.80f)
        return pts
    }

    @Test
    fun openPalmWithSpreadFingersIsDetected() {
        val result = OpenPalmDetector.check(hand(listOf(0, 1, 2, 3, 4), fan = 0.03f))
        assertTrue("tay xoè phải nhận ra: $result", result.open)
        assertTrue(result.extended >= 4)
    }

    @Test
    fun fistIsRejected() {
        val result = OpenPalmDetector.check(hand(emptyList()))
        assertFalse("nắm tay không được kích hoạt: $result", result.open)
    }

    @Test
    fun threeFingersIsRejected() {
        val result = OpenPalmDetector.check(hand(listOf(1, 2, 3), fan = 0.03f))
        assertFalse("chỉ 3 ngón không tính là xoè: $result", result.open)
    }

    @Test
    fun fingersTogetherAreRejectedEvenIfExtended() {
        // duỗi nhưng khép sát (không xoè) → không kích hoạt
        val result = OpenPalmDetector.check(hand(listOf(0, 1, 2, 3, 4), fan = 0f))
        assertFalse("duỗi nhưng không xoè: $result", result.open)
    }

    @Test
    fun handTooFarAwayIsRejected() {
        val result = OpenPalmDetector.check(hand(listOf(0, 1, 2, 3, 4), fan = 0.03f, scale = 0.3f))
        assertFalse("tay quá xa: $result", result.open)
    }

    @Test
    fun nullOrShortArraysAreSafe() {
        assertFalse(OpenPalmDetector.check(null).open)
        assertFalse(OpenPalmDetector.check(FloatArray(10)).open)
    }

    @Test
    fun confirmerNeedsConsecutiveOpenFrames() {
        val confirmer = OpenPalmDetector.Confirmer(needed = 3)
        val open = OpenPalmDetector.check(hand(listOf(0, 1, 2, 3, 4), fan = 0.03f))
        val closed = OpenPalmDetector.check(hand(emptyList()))
        assertFalse(confirmer.update(open))
        assertFalse(confirmer.update(open))
        assertFalse("khung nắm tay phải reset chuỗi", confirmer.update(closed))
        assertFalse(confirmer.update(open))
        assertFalse(confirmer.update(open))
        assertTrue("3 khung liên tiếp mới kích hoạt", confirmer.update(open))
    }
}
