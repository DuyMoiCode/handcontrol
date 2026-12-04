package vn.duymoicode.handcontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.duymoicode.handcontrol.gesture.DragTimeline

/**
 * Nhịp gửi đoạn kéo. Sai ở đây thì cú kéo hiện ra thành nhiều đường rời (nhấn–nhả liên tục) dù
 * logic chạm vẫn "đúng".
 */
class DragTimelineTest {

    @Test
    fun nextChunkIsSentBeforeCurrentExpires() {
        assertTrue("phải gửi trước khi đoạn hiện tại hết hạn", DragTimeline.hasNoGap)
        assertTrue(
            "thời điểm gửi phải nằm trong lòng đoạn hiện tại",
            DragTimeline.nextDispatchDelayMs in 1 until DragTimeline.CHUNK_MS
        )
        assertEquals(55L, DragTimeline.nextDispatchDelayMs)
    }

    @Test
    fun leadIsSmallEnoughToKeepStrokeAlive() {
        // Gửi sớm quá (lead ≈ chunk) thì đoạn kế bị xếp trước khi đoạn hiện tại kịp chạy → dồn lệnh.
        assertTrue(DragTimeline.LEAD_MS <= DragTimeline.CHUNK_MS / 2)
    }

    @Test
    fun closingStrokeIsShort() {
        assertTrue("đoạn đóng phải ngắn để nhả dứt khoát", DragTimeline.FINAL_MS <= 50L)
    }
}
