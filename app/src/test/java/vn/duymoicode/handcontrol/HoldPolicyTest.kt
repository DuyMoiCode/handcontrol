package vn.duymoicode.handcontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import vn.duymoicode.handcontrol.gesture.HoldPolicy

/**
 * Phanh an toàn cho lần "giữ chạm".
 *
 * Lỗi thật đã xảy ra: một gesture `willContinue = true` bị bỏ quên khiến màn hình mất cảm ứng gần
 * như hoàn toàn. Ba luật dưới đây phải bảo đảm lớp điều khiển **luôn** tự nhả.
 */
class HoldPolicyTest {

    private val policy = HoldPolicy(maxHoldMs = 5_000, stallMs = 450, idleMs = 2_500)

    @Test
    fun recentActivityKeepsHolding() {
        val now = 10_000L
        // mới bắt đầu 1 s, vừa dispatch 100 ms trước, vừa di chuyển 200 ms trước
        assertNull(policy.shouldClose(now, 9_000, 9_900, 9_800, inFlight = true))
    }

    @Test
    fun hardCapClosesLongHold() {
        val now = 20_000L
        assertEquals(
            HoldPolicy.Reason.MAX_HOLD,
            policy.shouldClose(now, startedAtMs = 15_000, lastDispatchAtMs = 19_900, lastMoveAtMs = 19_900, inFlight = true)
        )
    }

    @Test
    fun stalledDispatchClosesHold() {
        val now = 12_000L
        // đang chờ hệ thống xác nhận đoạn đã 600 ms (> 450)
        assertEquals(
            HoldPolicy.Reason.STALLED,
            policy.shouldClose(now, 8_000, lastDispatchAtMs = 11_400, lastMoveAtMs = 11_900, inFlight = true)
        )
    }

    @Test
    fun idleHandReleasesTouch() {
        val now = 12_000L
        // không có vị trí mới 3 s, không có đoạn nào bay
        assertEquals(
            HoldPolicy.Reason.IDLE,
            policy.shouldClose(now, 8_000, lastDispatchAtMs = 10_000, lastMoveAtMs = 9_000, inFlight = false)
        )
    }

    @Test
    fun notHoldingNeverCloses() {
        // chưa bắt đầu (0) → không có lý do đóng, dù thời gian trôi bao lâu
        assertNull(policy.shouldClose(99_999, 0L, 0L, 0L, inFlight = false))
    }

    @Test
    fun stallRuleOnlyAppliesWhileWaitingOnSystem() {
        val now = 12_000L
        // dispatch đã lâu nhưng KHÔNG có đoạn nào đang bay → không phải lỗi "đứng hình"
        assertNull(policy.shouldClose(now, 11_900, lastDispatchAtMs = 10_000, lastMoveAtMs = 11_900, inFlight = false))
    }
}
