package vn.duymoicode.handcontrol.interaction

/**
 * Hướng hiển thị của khung test cam.
 *
 * Bài học thực tế: **không thể suy ra** hướng từ tài liệu, vì tuỳ ROM CameraX có thể lật gương
 * luồng phân tích, luồng preview, hoặc cả hai. Vì vậy tách hẳn hai cờ độc lập:
 *
 * - [previewMirror] — lật **hình** (scaleX của PreviewView).
 * - [skeletonMirror] — lật **khung xương** (toạ độ landmark).
 * - [rotate180] — quay 180° (lật cả hai trục) cho trường hợp ROM hiển thị lộn ngược.
 *
 * Người dùng bấm cho tới khi xương khớp tay; con trỏ dùng **cùng** phép với khung xương nên luôn
 * đi đúng hướng đang nhìn thấy.
 */
data class PreviewTransform(
    val previewMirror: Boolean = true,
    val skeletonMirror: Boolean = false,
    val rotate180: Boolean = false
) {
    /** Hệ số scale cho PreviewView. */
    val scaleX: Float get() = if (previewMirror != rotate180) -1f else 1f
    val scaleY: Float get() = if (rotate180) -1f else 1f

    /** Đổi toạ độ landmark sang toạ độ vẽ trên preview. */
    fun mapLandmark(x: Float, y: Float): Pair<Float, Float> {
        val sx = if (skeletonMirror != rotate180) 1f - x else x
        val sy = if (rotate180) 1f - y else y
        return sx to sy
    }
}
