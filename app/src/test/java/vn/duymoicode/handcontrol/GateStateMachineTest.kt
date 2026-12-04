package vn.duymoicode.handcontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.duymoicode.handcontrol.gesture.GateAction
import vn.duymoicode.handcontrol.gesture.GateState
import vn.duymoicode.handcontrol.gesture.GateStateMachine

class GateStateMachineTest {

    private fun machine() = GateStateMachine(
        checkWindowMs = 5_000L, lostTimeoutMs = 5_000L, confirmFrames = 2, nearDebounceMs = 1_200L
    )

    /** Một chu trình đầy đủ: chờ → gần → thấy tay → kích hoạt. */
    private fun activate(m: GateStateMachine, t0: Long = 1_000L): Long {
        m.start()
        m.proximityNear(t0)
        m.frame(true, t0 + 500)
        m.frame(true, t0 + 1_000)
        return t0 + 1_000
    }

    @Test
    fun nearInStandbyOpensCameraAndOverlay() {
        val m = machine(); m.start()
        val actions = m.proximityNear(1_000)
        assertEquals(GateState.CHECKING, m.state)
        assertEquals(listOf(GateAction.OPEN_CAMERA, GateAction.SHOW_OVERLAY), actions)
    }

    @Test
    fun needsConfirmedFramesBeforeActivation() {
        val m = machine(); m.start(); m.proximityNear(1_000)
        assertTrue(m.frame(true, 1_200).isEmpty())
        assertEquals(GateState.CHECKING, m.state)
        assertEquals(listOf(GateAction.ACTIVATED), m.frame(true, 1_400))
        assertEquals(GateState.ACTIVE, m.state)
    }

    @Test
    fun closedHandResetsStreak() {
        val m = machine(); m.start(); m.proximityNear(1_000)
        m.frame(true, 1_200)
        m.frame(false, 1_300)          // nắm tay → huỷ chuỗi
        assertTrue(m.frame(true, 1_400).isEmpty())
        assertEquals(GateState.CHECKING, m.state)
    }

    @Test
    fun timeoutClosesCameraAndReturnsToStandby() {
        val m = machine(); m.start(); m.proximityNear(1_000)
        assertTrue(m.tick(5_500).isEmpty())                     // chưa đủ 5 giây
        val actions = m.tick(6_100)
        assertEquals(GateState.STANDBY, m.state)
        assertTrue(actions.contains(GateAction.CLOSE_CAMERA))
        assertTrue(actions.contains(GateAction.REMOVE_OVERLAY))
    }

    /** Lỗi trên máy thật: sau lần kích hoạt đầu, cảm biến không kích hoạt lại được. */
    @Test
    fun canActivateAgainAfterHandLostAndCameraClosed() {
        val m = machine()
        val t = activate(m)
        assertEquals(GateState.ACTIVE, m.state)

        // mất tay: lần gọi đầu chỉ đánh dấu, sau 5 giây mới đóng camera
        assertTrue("lần đầu chỉ đánh dấu mốc mất tay", m.handLost(t + 6_000).isEmpty())
        val close = m.handLost(t + 11_000)          // quá 5 giây kể từ mốc → đóng camera
        assertTrue(close.contains(GateAction.CLOSE_CAMERA))
        assertEquals(GateState.STANDBY, m.state)

        // cảm biến kích hoạt LẦN HAI phải mở camera lại được
        val again = m.proximityNear(t + 12_000)
        assertEquals(GateState.CHECKING, m.state)
        assertEquals(listOf(GateAction.OPEN_CAMERA, GateAction.SHOW_OVERLAY), again)
        m.frame(true, t + 12_500)
        assertEquals(listOf(GateAction.ACTIVATED), m.frame(true, t + 13_000))
    }

    @Test
    fun nearDuringCheckingOrActiveIsIgnored() {
        val m = machine(); m.start(); m.proximityNear(1_000)
        assertTrue(m.proximityNear(2_000).isEmpty())            // đang kiểm tra
        assertEquals(GateState.CHECKING, m.state)
        m.frame(true, 2_100); m.frame(true, 2_200)
        assertEquals(GateState.ACTIVE, m.state)
        assertTrue(m.proximityNear(2_300).isEmpty())            // đang chạy
        assertEquals(GateState.ACTIVE, m.state)
    }

    @Test
    fun debounceStopsFlappingSensor() {
        // cửa sổ ngắn để về chờ nhanh, rồi thử cảm biến rung GẦN/XA liên tục
        val m = GateStateMachine(
            checkWindowMs = 200L, lostTimeoutMs = 5_000L, confirmFrames = 2, nearDebounceMs = 1_200L
        )
        m.start()
        assertEquals(2, m.proximityNear(1_000).size)
        m.tick(1_300)                                            // hết cửa sổ → về chờ
        assertTrue("trong 1,2 giây thì không mở lại", m.proximityNear(1_400).isEmpty())
        assertEquals(2, m.proximityNear(2_500).size)             // sau debounce thì mở lại
    }

    @Test
    fun framesWhileActiveKeepHandAlive() {
        val m = machine()
        val t = activate(m)
        m.frame(true, t + 1_000)
        assertTrue(m.handLost(t + 2_000).isEmpty())              // vừa thấy tay → chưa mất
        m.frame(true, t + 4_000)
        assertTrue(m.handLost(t + 8_000).isEmpty())              // vẫn tính từ mốc mới
    }

    @Test
    fun stopClosesCameraFromAnyActiveState() {
        val m = machine()
        activate(m)
        val actions = m.stop()
        assertEquals(GateState.OFF, m.state)
        assertTrue(actions.contains(GateAction.CLOSE_CAMERA))
        assertTrue(actions.contains(GateAction.REMOVE_OVERLAY))
    }

    @Test
    fun stopWhileStandbyDoesNothing() {
        val m = machine(); m.start()
        assertEquals(emptyList<GateAction>(), m.stop())
        assertEquals(GateState.OFF, m.state)
    }

    @Test
    fun proximityWhileOffIsIgnored() {
        val m = machine()
        assertTrue(m.proximityNear(1_000).isEmpty())
        assertEquals(GateState.OFF, m.state)
    }

    @Test
    fun repeatedTimeoutsDoNotStackActions() {
        val m = machine(); m.start(); m.proximityNear(1_000)
        assertTrue(m.tick(6_100).contains(GateAction.CLOSE_CAMERA))
        assertTrue("đã về chờ thì không đóng camera lần nữa", m.tick(6_200).isEmpty())
    }

    @Test
    fun checkRemainingCountsDown() {
        val m = machine(); m.start(); m.proximityNear(1_000)
        assertEquals(4_000L, m.checkRemainingMs(2_000))
        assertEquals(0L, m.checkRemainingMs(9_000))
    }

    /** Trước đây: rời tay ra rồi đưa vào lại ngay bị debounce nuốt → phải làm 1–2 lần. */
    @Test
    fun farClearsDebounceSoNextNearTriggersImmediately() {
        val m = machine()
        m.start()
        m.proximityNear(1_000)
        m.tick(6_100)                 // hết 5 giây → về chờ
        m.proximityFar()              // rời tay ra
        assertEquals(2, m.proximityNear(6_300).size)   // vào lại 200 ms sau vẫn phải ăn
        assertEquals(GateState.CHECKING, m.state)
    }

    /** Máy trạng thái không tự bật lại khi camera đã đóng (chống race khung hình đến muộn). */
    @Test
    fun framesAfterClosingDoNotReactivate() {
        val m = machine()
        val t = activate(m)
        m.handLost(t + 6_000)
        m.handLost(t + 11_000)        // đóng camera, về chờ
        assertEquals(GateState.STANDBY, m.state)
        assertTrue(m.frame(true, t + 12_000).isEmpty())
        assertEquals(GateState.STANDBY, m.state)
    }

    /** Lỗi thật: bỏ tay 4 s → cho tay vào lại → bỏ tay 2 s là bị tắt (bộ đếm cộng dồn). */
    @Test
    fun handSeenResetsLostCounter() {
        val m = machine()
        val t = activate(m)
        assertTrue(m.handLost(t + 4_000).isEmpty())      // bỏ tay 4 giây (chưa đủ 5)
        m.handSeen(t + 5_000)                            // cho tay vào lại
        assertTrue(
            "2 giây sau khi bỏ tay lần hai thì CHƯA được tắt",
            m.handLost(t + 7_000).isEmpty()
        )
        assertTrue("đủ 5 giây kể từ lần bỏ tay thứ hai mới đóng", m.handLost(t + 14_000).isNotEmpty())
    }

    /** Bật con trỏ bằng nút → cảm biến phải im, không được tự mở camera. */
    @Test
    fun suspendStopsProximityTriggers() {
        val m = machine()
        m.start()
        m.suspend()
        assertEquals(GateState.OFF, m.state)
        assertTrue("đang điều khiển thủ công thì cảm biến không kích hoạt", m.proximityNear(2_000).isEmpty())
        assertEquals(GateState.OFF, m.state)
    }

    /** Tắt con trỏ khi đang bật chế độ chờ → quay lại chờ được ngay. */
    @Test
    fun canStartAgainAfterSuspend() {
        val m = machine()
        m.start()
        m.suspend()
        m.start()
        assertEquals(GateState.STANDBY, m.state)
        assertEquals(2, m.proximityNear(3_000).size)
    }
}
