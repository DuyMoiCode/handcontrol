# Hand Control

Điều khiển con trỏ trên Android bằng **cử chỉ tay qua camera trước**. Không cần chạm màn hình,
không cần thiết bị ngoài, không gửi dữ liệu đi đâu.

- **Không có quyền `INTERNET`** — mọi thứ chạy trong máy.
- **Không có SDK quảng cáo, không analytics, không tài khoản.**
- Model MediaPipe chạy offline; phần xử lý khung hình nặng có bản Rust (tuỳ chọn) và **luôn có
  đường Kotlin dự phòng**.

<p align="center">
  <img src="docs/icon.png" width="140" alt="Hand Control icon">
</p>

---

## Cách dùng

1. Cấp **Camera**.
2. Cấp **Hiển thị trên ứng dụng khác** (bắt buộc — để vẽ con trỏ).
3. Bấm **Bật con trỏ**.
4. Đưa tay vào khung: điểm cyan đi theo tâm bàn tay.

Con trỏ có 4 lệnh, chạm ngón cái vào đầu ngón tương ứng:

| Ngón | Lệnh | Màu |
|---|---|---|
| Trỏ | nhấn | `#6BE59A` |
| Giữa | giữ / kéo / cuộn | `#B57BFF` |
| Áp út | trở về (BACK) | `#FFD54A` |
| Út | home (HOME) | `#FF5D5D` |

BACK và HOME cần **dịch vụ trợ năng**; nhấn và kéo thì không.

**An toàn:** giữ quá 5 s, đứng hình 0,45 s, hoặc im 2,5 s → tự nhả chạm.

---

## 4 tab

| Tab | Nội dung |
|---|---|
| **Con trỏ** | bật/tắt con trỏ, độ nhạy, hệ số kéo, ngưỡng chạm, chế độ chờ |
| **Test cam** | preview + khung xương 21 khớp, FPS, chỉnh hướng khung hình |
| **Cảm biến** | đo cảm biến tiệm cận, sự kiện khi ở nền / màn hình tắt |
| **Nhật ký** | log chẩn đoán, xuất / chia sẻ |

### Chế độ chờ (cảm biến tiệm cận)

Camera tắt khi chờ để tiết kiệm pin. Đưa tay tới cảm biến → app kiểm tra 5 giây: thấy tay xoè thì
bật con trỏ, không thấy thì tắt camera và chờ tiếp.

Trên HyperOS/MIUI cần thêm: **Miễn tối ưu pin** + **Tự khởi động** (có nút trong app).

---

## Hướng khung hình (khi camera bị ngược)

Một số ROM (Xiaomi/HyperOS) trả luồng phân tích của camera trước bị lật, số khác thì không. Android
**không có API** nào báo việc này, nên app để 3 cờ chỉnh tay trong tab **Test cam**:

| Cờ | Sửa gì | Ảnh hưởng con trỏ |
|---|---|---|
| Gương hình | chiều hình preview | không |
| Lật khung xương | toạ độ landmark (`1 − x`) | **có** |
| Quay 180° | lật cả hai trục | **có** |

Mặc định: **gương bật, lật xương bật, quay 180° tắt**. Chỉnh một lần cho mỗi máy, app nhớ.

Cách chỉnh: bấm **Đổi Lật xương** cho tới khi bộ xương nằm khít trên tay. Hình lộn ngược thì bấm
**Đổi Quay 180°** rồi chỉnh lại.

---

## Kiến trúc

```
app/src/main/java/vn/duymoicode/handcontrol/
  MainActivity.kt                  vỏ app: nền kính + 4 tab
  ui/Design.kt                     bảng màu, thẻ kính (Haze), tab, nút, badge
  ui/PointerScreen.kt              tab Con trỏ
  ui/CameraTestScreen.kt           tab Test cam
  ui/ProximityScreen.kt            tab Cảm biến
  ui/LogScreen.kt                  tab Nhật ký
  camera/                          CameraX + MediaPipe, chuyển & biến đổi khung hình
  tracking/HandPointerEngine.kt    landmark → toạ độ con trỏ
  interaction/                     map tay → màn hình, đường kéo, kéo liên tục
  gesture/                         phát hiện chạm, chốt cảm biến, state machine
  service/HandPointerService.kt    foreground service: camera, overlay, chờ
  service/StandbyWatchdog.kt       hẹn giờ đánh thức khi bị ROM giết
  accessibility/                   bơm cử chỉ (tap/swipe/giữ/kéo)
  overlay/                         vẽ con trỏ + khung xương
  rust/RustBridge.kt               cầu nối JNI, có bản Kotlin dự phòng
rust/handcontrol-core/src/lib.rs   YUV→ARGB, landmark, open-palm (arm64-v8a)
```

**Nguyên tắc:** Rust chỉ làm phần tốn CPU mỗi khung. UI Compose, CameraX, MediaPipe giữ nguyên.
Mọi hàm Rust đều có bản Kotlin — thiếu `.so` app vẫn chạy.

---

## Build

Yêu cầu: JDK 21, Android SDK 35, NDK 27.2 (chỉ cần khi build Rust).

```bash
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/27.2.12479018

./gradlew testDebugUnitTest assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk
```

Ký release: tạo `keystore.properties` ở thư mục gốc (đã bị `.gitignore` chặn):

```properties
storeFile=/đường/dẫn/khoá.jks
storePassword=…
keyAlias=…
keyPassword=…
```

Không có file này thì `assembleRelease` vẫn chạy nhưng APK **không được ký**.

Build nhân Rust (tuỳ chọn — không có `cargo` thì Gradle tự bỏ qua):

```bash
export PATH="$HOME/.cargo/bin:$PATH"
cargo install cargo-ndk
cd rust/handcontrol-core
cargo ndk -t arm64-v8a -o ../../app/src/main/jniLibs build --release
```

---

## Quyền

| Quyền | Vì sao |
|---|---|
| `CAMERA` | lấy khung hình bàn tay |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_CAMERA` | service kiểu camera (Android 14 bắt buộc) |
| `FOREGROUND_SERVICE_SPECIAL_USE` | giữ tiến trình khi chỉ giám sát cảm biến |
| `POST_NOTIFICATIONS` | thông báo của foreground service (Android 13+) |
| `SYSTEM_ALERT_WINDOW` | vẽ con trỏ trên app khác |
| `RECEIVE_BOOT_COMPLETED` + `WAKE_LOCK` | chế độ chờ sống qua khởi động lại / bị ROM ngủ |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | xin miễn tối ưu pin |
| `BIND_ACCESSIBILITY_SERVICE` | do hệ thống cấp qua Cài đặt, chỉ cho BACK/HOME |

`INTERNET` và `ACCESS_NETWORK_STATE` bị **gỡ khỏi manifest**.

---

## Kiểm thử

| Loại | Kết quả |
|---|---|
| Unit test (JVM) | **84/84 PASS** — 14 file test |
| Phiên bản | **0.3.4** (build 34) |
| `assembleRelease` | PASS, APK 26,65 MB, arm64-v8a, đã ký |
| Emulator | **không chạy** — VPS không có KVM |
| Máy thật | cần tự kiểm tra, xem `docs/DEVICE-TEST-CHECKLIST.md` |

Test phủ: map toạ độ, biến đổi khung hình, đường kéo, chốt cảm biến, state machine, phát hiện
chạm, open-palm, nhật ký vòng, giá trị mặc định của cấu hình.

---

## Giới hạn đã biết

- `dispatchGesture` chỉ **một ngón**.
- Cử chỉ bị huỷ khi người dùng thật chạm màn hình, màn hình tắt, hoặc máy khoá.
- Không bơm được vào màn khoá, hộp thoại quyền hệ thống, một số app ngân hàng/DRM.
- Cảm biến tiệm cận đa số là **nhị phân ~5 cm** → không phát hiện tay ở 20–30 cm.
- Blur kính mờ cần **Android 12+**; máy cũ hơn dùng nền đặc thay thế.
- Chỉ đóng gói **arm64-v8a**.

---

## Giấy phép

Xem [LICENSE](LICENSE). Mã nguồn công khai để xem và học; **không cấp quyền dùng thương mại**
hay phát hành lại bản sửa đổi mà không xin phép.
