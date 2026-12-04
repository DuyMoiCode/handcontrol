# Changelog

Theo [Keep a Changelog](https://keepachangelog.com/vi/1.1.0/). Phiên bản theo `versionName`,
số build theo `versionCode`.

## [1.18.0] — build 56

### Thêm
- **Icon ứng dụng mới**: bàn tay trắng chạm điện thoại, sóng cyan, nền tối.
  Adaptive icon (Android 8+) + PNG dự phòng cho 5 mật độ màn hình.
- `LICENSE` — mã nguồn công khai để xem/học, không dùng thương mại.
- `.gitignore` chặn keystore, APK, `local.properties`.

### Đổi
- README viết lại: cách dùng, 4 tab, hướng khung hình, kiến trúc, build, giới hạn.

## [1.17.2] — build 55

### Đổi
- Nền tối hơn: `AppBg` `#070D12` → `#04080C`.
- 3 đốm sáng nền giảm alpha ~40% (`0x66/0x55/0x44` → `0x3D/0x33/0x28`).
- Thanh tab bớt sáng: nền trắng `0,06` → `0,035`, viền `0,12` → `0,08`.

## [1.17.1] — build 54

### Sửa
- Không tắt được chế độ chờ khi đang chờ rồi nhấn tắt con trỏ
  (`gateActive` → `gateOn`, tắt cả watchdog + thông báo).
- Bật con trỏ bị chặn khi chế độ chờ chưa bật (`!gateOn` thêm vào điều kiện).
- Background sáng: `HazeStyle.backgroundColor` alpha `0,30` → `0,55`.

## [1.17.0] — build 53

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

## [1.16.2] — build 52

### Sửa
- Tab "Cảm biến đánh thức" bị render mỗi từ một dòng → đổi thành **"Cảm biến"**,
  khoá `maxLines = 1`.
- Gộp 2 thẻ cảm biến thành 1 (phần cứng + số đo trong cùng thẻ).

## [1.16.1] — build 51

### Đổi
- Hướng khung hình mặc định: **gương bật, lật xương bật, quay 180° tắt**
  (phần lớn ROM trả luồng phân tích camera trước bị ngược).
- Bỏ khối "Hướng khung hình" khỏi tab Con trỏ; chỉ giữ ở tab Test cam.
- Migration `KEY_VERSION < 4` đặt lại 3 cờ một lần cho máy đang cài bản cũ.
- Thêm `PointerConfigDefaultsTest` khoá giá trị mặc định.

## [1.16.0] — build 50

### Thêm
- Tab **Cảm biến** có khối **Test cảm biến**: khoảng cách, GẦN/XA, số sự kiện,
  sự kiện khi ở nền, khi màn hình tắt, nút Bắt đầu/Dừng.

### Đổi
- Thứ tự tab: Con trỏ · Test cam · Cảm biến · Nhật ký.

## [1.15.0] — build 49

### Thêm
- Nhân Rust arm64: YUV_420_888 → ARGB, landmark, phát hiện bàn tay xoè.
  Task `buildRustCore` tự bỏ qua khi máy build không có `cargo`.

## [1.14.0] — build 47

### Sửa
- Không gọi được con trỏ khi app đang mở: `pauseGateForManual()` tắt cờ chờ.
- `onSensorChanged` tự phục hồi thay vì bỏ qua im lặng khi không ở trạng thái chờ.
- Thêm `PARTIAL_WAKE_LOCK` khi chờ để HyperOS không đóng băng tiến trình.

## [1.13.3] và trước đó

Xem lịch sử git.
