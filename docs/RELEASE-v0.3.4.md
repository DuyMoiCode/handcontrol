Cập nhật giao diện: gộp setting hướng khung hình thành công tắc, thêm thẻ thông tin.

## Thay đổi

**Test cam → Hướng khung hình**
Bỏ 3 nút riêng bên dưới. Mỗi setting giờ là một dòng có công tắc, bấm cả dòng để đổi:
- Gương hình
- Lật khung xương
- Quay 180°

Công tắc có animation spring, chữ "bật/tắt" đổi màu theo trạng thái.

**Nhật ký**
- Log nằm gọn trong một thẻ kính, cuộn riêng bên trong (tối đa 360dp) — không đẩy nội dung khác xuống.
- Thêm thẻ **Thông tin** bên dưới:

| Dòng | Giá trị |
|---|---|
| Ứng dụng | Hand Control |
| Phiên bản | 0.3.4 (34) |
| Gói | vn.duymoicode.handcontrol |
| Tác giả | Nguyễn Bá Duy |
| Mã nguồn | github.com/DuyMoiCode/handcontrol |
| Giấy phép | Xem/học · không thương mại |
| Thiết bị | lấy từ `Build.MANUFACTURER` + `MODEL` |
| Android | API + `Build.VERSION.RELEASE` |

## Đánh số lại phiên bản

1.19.0 (57) → **0.3.4 (34)**. Lý do: giai đoạn này vẫn là bản thử, chưa phải 1.x.

## Kiểm chứng

| Mục | Kết quả |
|---|---|
| Unit test (JVM) | **84/84 PASS** |
| `assembleRelease` | PASS, không lỗi, không warning |
| `versionCode` / `versionName` | **34** / **0.3.4** (đọc từ APK bằng aapt2) |
| APK | 26.652.587 B (26,65 MB), arm64-v8a |
| Chữ ký | `apksigner verify` → OK |
| Máy thật | cần tự kiểm tra |

## SHA-256

```
c37440d082d36eb4d918deef7f4d17c4be36a724da62fa5f6120538b3d210770
```

## Yêu cầu

- Android 8.0+ (API 26); kính mờ cần Android 12+
- arm64-v8a
- Quyền: Camera + Hiển thị trên ứng dụng khác
- BACK/HOME cần thêm dịch vụ trợ năng
