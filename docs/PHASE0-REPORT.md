# PHASE 0 — Báo cáo khả thi (bản 1)

Ứng dụng: `vn.duymoicode.handcontrol` · phiên bản `0.1.0-phase0` (versionCode 1)
APK: `HandControl-v0.1.0-phase0-build1.apk` · 7.044.587 bytes · arm64-v8a
SHA-256: `62da2bb02816c65740e370decf5c454a9fcac962a7b2666590a4beaf6df384cf`

> **Đọc trước:** báo cáo này **không** chứa kết quả đo trên máy thật. Môi trường phát triển là VPS
> Linux không có thiết bị Android, không KVM nên cũng không chạy emulator. Mọi kết luận về
> HyperOS/Xiaomi 15 dưới đây là **giả thuyết cần kiểm chứng**, trừ khi ghi rõ “đã xác nhận bằng mã”.

---

## 1. Đã hoàn thành (Milestone 1)

| Hạng mục | Trạng thái |
|---|---|
| Màn hình chẩn đoán cảm biến tiệm cận (tên, hãng, dải đo, độ phân giải, dòng, khoảng cách, GẦN/XA, số sự kiện, sự kiện khi ở nền, sự kiện khi màn hình tắt) | Xong |
| Foreground service kiểu `camera|specialUse`, khởi động từ UI, đếm khung, FPS, phát hiện ngưng khung, đếm **khung khi app ở nền** | Xong |
| Dịch vụ trợ năng bơm cử chỉ: tap, swipe, nhấn giữ, **kéo liên tục bằng `continueStroke`**, huỷ | Xong |
| Bảng nổi thử cử chỉ khi đang ở app khác (quyền overlay tuỳ chọn) | Xong |
| Nhật ký chẩn đoán có xuất/chia sẻ, lưu tối đa 600 dòng | Xong |
| 10 unit test cho logic thuần (nhật ký vòng, chốt tiệm cận, đường kéo, ép toạ độ) | **10/10 PASS** |
| Build release có ký, cài được | Xong (chưa cài lên máy) |

## 2. Ba câu hỏi sống–còn của Phase 0

### 2.1 Cảm biến tiệm cận có dùng được làm tín hiệu kích hoạt?

**Đã xác nhận bằng mã:** app đọc được `Sensor.TYPE_PROXIMITY`, hiển thị `maximumRange`,
`resolution`, `power` và đếm được cả sự kiện khi màn hình tắt/ứng dụng ở nền — miễn là foreground
service đang chạy.

**Rủi ro thiết kế lớn (chưa đo, nhưng phải nêu trước):** đa số điện thoại dùng cảm biến tiệm cận
**nhị phân ~5 cm** (chỉ trả `0` hoặc `maxRange`). Với loại này:

- Không phân biệt được 10 / 15 / 20 / 30 cm → **không** phát hiện được tay ở khoảng cách ra hiệu.
- Chỉ dùng được như một **trigger đóng/mở** (đưa tay sát máy để "gõ"), không phải cảm biến hiện diện.

Vì vậy trong mã đã tách hẳn hai chế độ trong `ProximityLatch`: cảm biến đo khoảng cách dùng trễ
vào ≤ 5 cm / nhả > 8 cm; cảm biến nhị phân so với `maxRange/2`. Unit test có ca riêng cho cả hai
(`binarySensorBehavesLikeTrigger`) — nếu không tách, cảm biến nhị phân sẽ **kẹt ở trạng thái GẦN
vĩnh viễn** vì `maxRange (5) < farCm (8)`. Lỗi này đã bị test bắt trước khi build.

**Hệ quả cho Phase 2:** phương án kích hoạt mặc định phải là **Quick Settings Tile + nút trong app**
(Mode B/C), tiệm cận chỉ là trigger phụ. Đây là kết luận từ phân tích, chưa phải từ số đo máy Duy.

### 2.2 Camera foreground service có chạy khi ứng dụng ở nền?

**Đã xác nhận bằng mã + manifest:**

- Service khai báo `android:foregroundServiceType="camera|specialUse"` (aapt2 đọc ra `0x40000040`).
- Có đủ `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CAMERA`, `FOREGROUND_SERVICE_SPECIAL_USE`,
  `POST_NOTIFICATIONS`.
- `startForeground(id, notification, type)` gọi với cả hai type trên Android 10+.
- Service **chỉ** được khởi động từ nút bấm trong Activity (đúng luật "while-in-use" của Android 14);
  không có đường nào tự mở camera từ trạng thái nền.
- Có bộ đếm `backgroundFrames` để chứng minh bằng số, không cần tin lời.

**Chưa xác nhận:** HyperOS có thể chặn khác AOSP (quản lý pin, "tiết kiệm pin", khoá máy). Cần đo
mục B2–B5 trong checklist. Nếu khung hình ngừng về khi ở nền, app ghi log `KHUNG HÌNH NGỪNG VỀ`
kèm thời gian.

### 2.3 Bơm cử chỉ có hoạt động ngoài ứng dụng?

**Đã xác nhận bằng mã:**

- `canPerformGestures="true"` trong `accessibility_service_config.xml`.
- `canRetrieveWindowContent="false"` — app **không** đọc nội dung màn hình.
- `dispatchGesture()` có callback `onCompleted` / `onCancelled`, mỗi lần đều ghi **độ trễ đo bằng
  `uptimeMillis`** vào log.

**Phát hiện kỹ thuật thật khi viết code:** chữ ký của `StrokeDescription.continueStroke` là
`continueStroke(Path path, long startTime, long endTime, boolean willContinue)` — **path đứng trước**,
không phải `(startTime, endTime, path, …)` như nhiều ví dụ trên mạng. Viết sai thứ tự thì code không
biên dịch (đã gặp và sửa); quan trọng hơn, nó cho thấy API này dễ bị dùng sai và cần test thật.

**Rủi ro đã biết (theo tài liệu Android):**

- Cử chỉ bị **huỷ** khi người dùng thật chạm màn hình, khi màn hình tắt, khi máy khoá.
- Không bơm được vào màn khoá, hộp thoại quyền hệ thống, một số app ngân hàng/DRM.
- Chỉ **một** ngón ở bản này.
- Mỗi lần dispatch là một "gesture" riêng; giữ chạm liên tục phụ thuộc `willContinue=true` và việc
  nối kịp trước khi đoạn trước kết thúc — đây chính là điểm cần đo ở mục C4.

**Chưa xác nhận:** HyperOS có chặn/giới hạn thêm hay không; độ trễ thật; cử chỉ mới có huỷ cử chỉ
đang chạy hay không.

## 3. Ràng buộc hệ thống đã gặp / phải tôn trọng

1. **Android 14+ while-in-use:** không thể mở camera từ nền. Thiết kế phải giữ trạng thái "armed"
   và yêu cầu một đường kích hoạt hợp lệ (tile/nút), không lách.
2. **Foreground service phải có type** và quyền tương ứng, nếu thiếu sẽ ném
   `SecurityException`/`MissingForegroundServiceTypeException`.
3. **Bật dịch vụ trợ năng** chỉ người dùng làm được trong Cài đặt; app chỉ mở đúng trang.
4. **`dispatchGesture` không phải chạm mức thấp**: không có multi-touch thật, không có áp lực, không
   có tốc độ mẫu cao như cảm ứng thật.
5. **Không có quyền INTERNET** trong APK — dữ liệu không thể rời máy.

## 4. Chưa làm / cố tình không làm ở Phase 0

- Chưa có MediaPipe, chưa có nhận diện bàn tay (Phase 3).
- Chưa có Quick Settings Tile (Phase 2).
- Chưa có overlay con trỏ (Phase 8) — chỉ có bảng nổi để thử cử chỉ.
- Chưa có calibration (Phase 7).

## 5. Việc cần Duy làm để đóng Phase 0

1. Cài APK, cấp quyền camera + thông báo.
2. Làm theo `docs/DEVICE-TEST-CHECKLIST.md` (mục A → B → C), điền số đo.
3. Gửi lại: ảnh chụp màn hình tab “Tiệm cận”, tab “Camera” (sau khi ở nền 15 s), và phần log
   (`Xuất / chia sẻ` ở tab Nhật ký).

Có ba khả năng và cách xử lý:

| Kết quả đo | Hướng đi |
|---|---|
| Tiệm cận chỉ nhị phân, camera FGS chạy nền tốt, cử chỉ ăn | Giữ thiết kế; tiệm cận làm trigger phụ, kích hoạt chính bằng tile |
| Camera bị chặn khi ở nền (HyperOS) | Chuyển sang kiến trúc "camera chỉ chạy khi app hiển thị" + overlay trong app; hoặc xin quyền "Không giới hạn pin" và hướng dẫn người dùng — **không** lách |
| `continueStroke` không giữ được chạm liên tục | Đổi chiến lược kéo: nhiều đoạn ngắn liên tiếp + bù vị trí, hoặc chỉ hỗ trợ tap/swipe (kéo bị giới hạn, phải ghi rõ trong hạn chế) |

Chỉ sau khi có số đo mới bắt đầu Phase 1–3.
