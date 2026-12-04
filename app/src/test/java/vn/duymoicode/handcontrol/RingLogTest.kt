package vn.duymoicode.handcontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.duymoicode.handcontrol.diagnostics.LogEntry
import vn.duymoicode.handcontrol.diagnostics.RingLog

/** Nhật ký chẩn đoán: giữ đúng số dòng, mới nhất ở đầu, xuất ra theo thứ tự thời gian. */
class RingLogTest {

    @Test
    fun keepsNewestFirstAndDropsOldest() {
        val log = RingLog(maxEntries = 3)
        log.add(LogEntry(1_000, "A", "một"))
        log.add(LogEntry(2_000, "A", "hai"))
        log.add(LogEntry(3_000, "A", "ba"))
        log.add(LogEntry(4_000, "A", "bốn"))

        assertEquals(3, log.size)
        // mới nhất ở đầu
        assertEquals(listOf("bốn", "ba", "hai"), log.snapshot().map { it.text })
        // dump() xuất theo thứ tự thời gian tăng dần
        val lines = log.dump().lines()
        assertEquals(3, lines.size)
        assertTrue("dòng đầu phải là 'hai'", lines.first().endsWith("hai"))
        assertTrue("dòng cuối phải là 'bốn'", lines.last().endsWith("bốn"))
    }

    @Test
    fun clearEmptiesEverything() {
        val log = RingLog(maxEntries = 10)
        repeat(5) { log.add(LogEntry(it.toLong(), "T", "x$it")) }
        log.clear()
        assertEquals(0, log.size)
        assertTrue(log.snapshot().isEmpty())
        assertEquals("", log.dump())
    }

    @Test
    fun entryFormatIsReadable() {
        // 65 500 ms → 01:05.500
        val entry = LogEntry(65_500, "CAM", "camera đã mở", "sensorRotation=270°")
        assertEquals("01:05.500 [CAM] camera đã mở · sensorRotation=270°", entry.format())
        // không có ghi chú thì không có dấu chấm giữa
        assertEquals("00:00.000 [SVC] chạy", LogEntry(0, "SVC", "chạy").format())
    }
}
