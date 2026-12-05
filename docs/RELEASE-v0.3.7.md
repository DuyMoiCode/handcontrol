Sửa con trỏ thủ công: bật được, vẽ được, kill app là tắt.

## Sửa

**Camera mở nhưng không có con trỏ**
Hai dòng chặn khung hình khi gate không ở trạng thái ACTIVE:
- `handleSample()` return sớm khi `gate.state != ACTIVE` — mà chế độ thủ công suspend gate thành OFF
- `main.post { }` chặn lần nữa ngay trước khi vẽ

Thêm cờ `manual = isPointerOn && !isStandbyOn`, chỉ chặn khi **không** phải thủ công.

**Con trỏ không tự ẩn khi bỏ tay**
`startTicker()` chỉ được gọi trong nhánh gate. Đã gọi thêm trong `startPointer()` và xử lý riêng nhánh thủ công.

**Nút "Bật chế độ chờ" không tối**
Nút thiếu tham số `enabled` nên luôn bấm được. Thêm `enabled = gateOn || !snapshot.active`.

**Service tự chết sau ~5 giây**
Nhánh `onStartCommand(null)` (intent rỗng do START_STICKY phát lại) tự gọi `stopNow()` khi `standbyOn=false`. Đổi thành khôi phục đúng chế độ đang bật.

**`startPointer()` dựng lại camera**
Thêm guard: nếu đã active và camera mở thì chỉ set cờ, không dựng lại.

**Sổ trạng thái riêng**
Thêm `pointerOn` tách khỏi `standbyOn` — hai chế độ loại trừ nhau nhưng vòng đời khác nhau.

## Hành vi

| Việc | Kết quả |
|---|---|
| Bật con trỏ | Camera mở và con trỏ vẽ được |
| Đang bật con trỏ | Nút "Bật chế độ chờ" bị tối |
| Đang chờ | Nút "Bật con trỏ" bị tối |
| Bỏ tay | Con trỏ ẩn sau 0,4 s |
| Vuốt app khỏi gần đây | Tắt con trỏ |
| Chế độ chờ | Giữ nguyên, sống qua kill |
| Vào lại app khi đang bật con trỏ | Vẫn chạy |

## Kiểm chứng

| Mục | Kết quả |
|---|---|
| Unit test (JVM) | **84/84 PASS** |
| `assembleRelease` | PASS, không lỗi, không warning |
| Phiên bản | 0.3.7 (build 37) |
| APK | 26.652.591 B, arm64-v8a |
| Chữ ký | `apksigner verify` → OK |

## SHA-256

```
41d6ca5c589c91a24f4a274e5fe9add6d1e4f94d2d630ffc7a9090fa3b2a3af8
```
