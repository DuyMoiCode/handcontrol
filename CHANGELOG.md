# Changelog

Theo [Keep a Changelog](https://keepachangelog.com/vi/1.1.0/). Phiên bản theo `versionName`,
số build theo `versionCode`.

## [0.3.7] — build 37

### Sửa
- **Camera mở nhưng không có con trỏ**: hai chỗ chặn khung hình khi `gate.state != ACTIVE`
  (`handleSample()` và `main.post{}`). Chế độ thủ công suspend gate thành OFF nên bị chặn hết.
  Thêm cờ `manual = isPointerOn && !isStandbyOn`.
- **Con trỏ không tự ẩn khi bỏ tay**: `startTicker()` chỉ gọi trong nhánh gate → gọi thêm
  trong `startPointer()`, ticker xử lý riêng nhánh thủ công.
- **Nút "Bật chế độ chờ" không tối** khi con trỏ đang chạy: thiếu tham số `enabled`.
- **Service tự chết sau ~5 giây**: nhánh `onStartCommand(null)` gọi `stopNow()` khi
  `standbyOn=false`. Đổi thành khôi phục đúng chế độ đang bật.
- **`startPointer()` dựng lại camera** mỗi lần ROM phát lại intent: thêm guard.

### Thêm
- `pointerOn` trong `PointerSettings` — sổ trạng thái riêng cho con trỏ thủ công, tách khỏi
  chế độ chờ vì vòng đời khác nhau.
- `onTaskRemoved`: vuốt app khỏi gần đây thì tắt con trỏ thủ công; chế độ chờ vẫn giữ.

## [0.3.4] — build 34

### Đổi
- **Test cam → Hướng khung hình**: bỏ 3 nút riêng, gộp thành 3 dòng có công tắc —
  bấm cả dòng để bật/tắt (Gương hình · Lật khung xương · Quay 180°).
- **Nhật ký**: log nằm trong một thẻ kính, cuộn riêng bên trong (tối đa 360dp).
- **Nhật ký**: thêm thẻ **Thông tin** bên dưới — ứng dụng, phiên bản, gói, tác giả,
  mã nguồn, giấy phép, thiết bị, phiên bản Android.
- Đánh số lại phiên bản: 1.19.0 (57) → **0.3.4 (34)**.

### Thêm
- `ToggleRow` trong `ui/Design.kt` — dòng có công tắc dùng chung.
- `buildConfig = true` để đọc `VERSION_NAME` / `VERSION_CODE` / `APPLICATION_ID`.

## [0.3.3] — build 56

### Thêm
- **Icon ứng dụng mới**: bàn tay trắng chạm điện thoại, sóng cyan, nền tối.
  Adaptive icon (Android 8+) + PNG dự phòng cho 5 mật độ màn hình.
- `LICENSE` — mã nguồn công khai để xem/học, không dùng thương mại.
- `.gitignore` chặn keystore, APK, `local.properties`.

### Đổi
- README viết lại: cách dùng, 4 tab, hướng khung hình, kiến trúc, build, giới hạn.

## [0.3.2] — build 55

### Đổi
- Nền tối hơn: `AppBg` `#070D12` → `#04080C`.
- 3 đốm sáng nền giảm alpha ~40% (`0x66/0x55/0x44` → `0x3D/0x33/0x28`).
- Thanh tab bớt sáng: nền trắng `0,06` → `0,035`, viền `0,12` → `0,08`.

## [0.3.1] — build 54

### Sửa
- Không tắt được chế độ chờ khi đang chờ rồi nhấn tắt con trỏ
  (`gateActive` → `gateOn`, tắt cả watchdog + thông báo).
- Bật con trỏ bị chặn khi chế độ chờ chưa bật (`!gateOn` thêm vào điều kiện).
- Background sáng: `HazeStyle.backgroundColor` alpha `0,30` → `0,55`.

## [0.3.0] — build 53

### Thêm
- **Giao diện kính mờ** (Haze 1.5.4): nền gradient động 3 đốm sáng trôi chậm.
- Thanh tab viên kính, viên sáng trượt lò xo tới tab đang chọn.
- Chuyển tab có animation trượt + mờ dần.
- Nút co nhẹ có nảy khi nhấn; nhãn "ĐANG CHẠY" nhấp nháy dịu.
- Máy Android < 12 tự chuyển sang nền đặc để chữ vẫn đọc được.

### Đổi (dọn code)
- Xoá 3 biến không dùng trong `MainActivity` và hàm `inject()` không ai gọi.
- Gom `String.format(Locale.US, …)` lặp thành `fmt0/1/2`.
- Gom hàng nút lặp thành `ButtonRow`, viết lại `Design.kt` tập trung.

## [0.2.5] — build 52

### Sửa
- Tab "Cảm biến đánh thức" bị render mỗi từ một dòng → đổi thành **"Cảm biến"**,
  khoá `maxLines = 1`.
- Gộp 2 thẻ cảm biến thành 1 (phần cứng + số đo trong cùng thẻ).

## [0.2.4] — build 51

### Đổi
- Hướng khung hình mặc định: **gương bật, lật xương bật, quay 180° tắt**
  (phần lớn ROM trả luồng phân tích camera trước bị ngược).
- Bỏ khối "Hướng khung hình" khỏi tab Con trỏ; chỉ giữ ở tab Test cam.
- Migration `KEY_VERSION < 4` đặt lại 3 cờ một lần cho máy đang cài bản cũ.
- Thêm `PointerConfigDefaultsTest` khoá giá trị mặc định.

## [0.2.3] — build 50

### Thêm
- Tab **Cảm biến** có khối **Test cảm biến**: khoảng cách, GẦN/XA, số sự kiện,
  sự kiện khi ở nền, khi màn hình tắt, nút Bắt đầu/Dừng.

### Đổi
- Thứ tự tab: Con trỏ · Test cam · Cảm biến · Nhật ký.

## [0.2.2] — build 49

### Thêm
- Nhân Rust arm64: YUV_420_888 → ARGB, landmark, phát hiện bàn tay xoè.
  Task `buildRustCore` tự bỏ qua khi máy build không có `cargo`.

## [0.2.1] — build 47

### Sửa
- Không gọi được con trỏ khi app đang mở: `pauseGateForManual()` tắt cờ chờ.
- `onSensorChanged` tự phục hồi thay vì bỏ qua im lặng khi không ở trạng thái chờ.
- Thêm `PARTIAL_WAKE_LOCK` khi chờ để HyperOS không đóng băng tiến trình.

## [0.2.0] và trước đó

Xem lịch sử git.
