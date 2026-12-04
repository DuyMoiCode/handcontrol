Bản đầu tiên công khai mã nguồn.

## Có gì trong bản này

**Điều khiển con trỏ bằng tay qua camera trước** — không cần chạm màn hình.
4 lệnh theo ngón: trỏ = nhấn, giữa = giữ/kéo, áp út = BACK, út = HOME.

**Giao diện kính mờ** — nền gradient động, thẻ kính mờ thật (Haze 1.5.4),
thanh tab viên sáng trượt lò xo, chuyển tab có animation.

**Chế độ chờ bằng cảm biến tiệm cận** — camera tắt khi chờ để tiết kiệm pin,
đưa tay tới cảm biến thì kiểm tra 5 giây rồi bật con trỏ.

**Icon mới** — bàn tay trắng chạm điện thoại, sóng cyan, nền tối.

## Ứng dụng không có quyền INTERNET

`INTERNET` và `ACCESS_NETWORK_STATE` bị gỡ khỏi manifest. Không analytics,
không quảng cáo, không tài khoản, model chạy offline.

## Kiểm chứng

| Mục | Kết quả |
|---|---|
| Unit test (JVM) | **84/84 PASS** — 14 file test |
| `assembleRelease` | PASS, không lỗi, không warning |
| APK | 26.652.587 B (26,65 MB), arm64-v8a |
| Chữ ký | `apksigner verify` → OK |
| Máy thật | cần tự kiểm tra (`docs/DEVICE-TEST-CHECKLIST.md`) |

## SHA-256

```
e2b87fb8fede740edfcf0764c173075d7f7f9d33bd518783441c0b2500790805
```

## Yêu cầu

- Android 8.0+ (API 26); kính mờ cần Android 12+
- arm64-v8a
- Quyền: Camera + Hiển thị trên ứng dụng khác
- BACK/HOME cần thêm dịch vụ trợ năng

## Giới hạn đã biết

- Cảm biến tiệm cận đa số là nhị phân ~5 cm → không phát hiện tay ở 20–30 cm.
- Một số ROM (Xiaomi/HyperOS) trả luồng camera trước bị lật → chỉnh 3 cờ ở tab Test cam.
- `dispatchGesture` chỉ một ngón.
- Chưa kiểm tra trên máy thật trong quá trình phát hành này.
