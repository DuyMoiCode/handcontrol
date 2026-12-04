# Phase 0 — Checklist đo trên Xiaomi 15 (HyperOS / Android 16)

APK: `HandControl-v0.1.0-phase0-build1.apk`
SHA-256: `62da2bb02816c65740e370decf5c454a9fcac962a7b2666590a4beaf6df384cf`

Mỗi mục dưới đây **phải điền bằng số đo thật**. Ô nào chưa đo thì để trống — không suy đoán.

---

## A. Cảm biến tiệm cận (tab “Tiệm cận”)

Chuẩn bị: bấm **Bắt đầu đo** ở tab Tiệm cận **và** bấm **Bắt đầu service** ở tab Camera (service là
thứ ghi được sự kiện khi app ở nền).

### A1. Thông tin cảm biến (app tự hiện)

| Trường | Giá trị đo được |
|---|---|
| Tên | |
| Hãng | |
| Dải đo tối đa (cm) | |
| Độ phân giải (cm) | |
| Kiểu: nhị phân / đo khoảng cách | |

### A2. Khoảng cách — màn hình bật, app hiển thị

Đưa tay/bàn tay vào đúng chỗ cảm biến (cạnh loa thoại), giữ 3 giây mỗi mốc:

| Mốc | App hiện bao nhiêu cm | GẦN hay XA |
|---|---|---|
| 0 cm (áp sát) | | |
| 2 cm | | |
| 5 cm | | |
| 10 cm | | |
| 15 cm | | |
| 20 cm | | |
| 30 cm | | |

> Kết luận cần rút ra: cảm biến có phân biệt được các mốc 10/15/20/30 cm không? Nếu chỉ đổi giữa
> 0 và “mọi khoảng cách khác” → đó là cảm biến **nhị phân**, không dùng được để phát hiện tay ở xa.

### A3. Khi ứng dụng ở nền

1. Bấm Home (app xuống nền).
2. Đưa tay vào cảm biến 3 lần.
3. Quay lại app, đọc **“Sự kiện khi app ở nền”**.

| Câu hỏi | Kết quả |
|---|---|
| Bộ đếm “khi app ở nền” có tăng? | |
| Số sự kiện đếm được | |

### A4. Khi màn hình tắt

1. Tắt màn hình bằng nút nguồn (app + service vẫn chạy).
2. Đưa tay vào cảm biến 3 lần.
3. Bật màn hình, mở app, đọc **“Sự kiện khi màn hình tắt”**.

| Câu hỏi | Kết quả |
|---|---|
| Bộ đếm “khi màn hình tắt” có tăng? | |
| Có sự kiện nào bị mất khi màn hình tắt? | |

### A5. Máy úp xuống bàn

| Câu hỏi | Kết quả |
|---|---|
| Cảm biến báo gì? | |
| Có sự kiện lặp liên tục không? | |

---

## B. Camera foreground service (tab “Camera”)

### B1. Ứng dụng ở foreground

| Câu hỏi | Kết quả |
|---|---|
| Bấm “Bắt đầu service” có mở được camera? (biểu tượng camera xanh hiện?) | |
| Khổ phân tích | |
| FPS khung | |
| Tổng khung sau 10 s | |
| Lỗi (nếu có) | |

### B2. Ứng dụng ở nền (quan trọng nhất)

1. Bấm Home hoặc chuyển sang app khác, giữ 15 giây.
2. Quay lại app.

| Câu hỏi | Kết quả |
|---|---|
| “Khung khi app ở nền” tăng bao nhiêu? | |
| “Khung ngừng về” hiện số nào? | |
| Camera có tự mở lại không? | |

### B3. Màn hình tắt / khoá máy

| Tình huống | Camera còn khung? | Ghi chú |
|---|---|---|
| Tắt màn hình 10 s | | |
| Khoá máy rồi mở lại | | |

### B4. Camera bị ứng dụng khác chiếm

1. Mở app Camera hệ thống (hoặc app khác dùng camera).
2. Xem log Hand Control.

| Câu hỏi | Kết quả |
|---|---|
| Có lỗi nào được ghi? | |
| Nội dung lỗi | |

### B5. Service bị hệ thống dừng

| Câu hỏi | Kết quả |
|---|---|
| Vuốt app khỏi “gần đây” → service còn chạy? | |
| Thông báo có còn hiện? | |
| Bấm “Dừng” trên thông báo có đóng camera? | |

---

## C. Bơm cử chỉ (tab “Cử chỉ”)

Chuẩn bị: bật dịch vụ trợ năng, bật bảng nổi, rồi **mở một ứng dụng khác** (ví dụ Ghi chú, Cài đặt).

| # | Việc cần thử | Kết quả (ăn / không / lỗi) | Độ trễ ghi trong log |
|---|---|---|---|
| 1 | Tap giữa màn hình | | |
| 2 | Swipe ngang | | |
| 3 | Nhấn giữ 800 ms (có hiện menu ngữ cảnh?) | | |
| 4 | **Kéo 3 giây**: vật thể/trang có đi theo và **dừng đúng chỗ** sau khi nhả? | | |
| 5 | Kéo rồi bấm Tap khi đang kéo → cử chỉ kéo có bị huỷ? | | |
| 6 | Chuyển sang app khác giữa lúc đang kéo | | |
| 7 | Thử trên màn khoá | | |
| 8 | Thử trên hộp thoại xin quyền hệ thống | | |
| 9 | Thử trong một app “khó” (ngân hàng / trợ lý số / game) | | |
| 10 | Rút dịch vụ trợ năng (tắt trong Cài đặt) khi đang kéo | | |

Ghi chú riêng cho mục 4: cần xác nhận **một lần chạm liên tục** (không phải 4 lần chạm rời). Cách
kiểm tra: kéo một biểu tượng trên màn hình chính — nếu nó rời khỏi vị trí và dừng ở chỗ mới thì
`continueStroke` chạy đúng; nếu nó chỉ “nhảy” từng đoạn hoặc mở app thì là chạm rời.

---

## D. Tổng hợp để quyết định thiết kế Phase 2

| Câu hỏi | Trả lời |
|---|---|
| Cảm biến tiệm cận có phát hiện tay ở ≥ 10 cm? | |
| Có báo khi màn hình tắt? | |
| Có báo khi app ở nền (service chạy)? | |
| Camera FGS có khung khi app ở nền? | |
| Camera có khung khi màn hình tắt / khoá? | |
| Tap/swipe/nhấn giữ hoạt động ngoài app? | |
| Kéo liên tục bằng `continueStroke` hoạt động? | |
| Độ trễ cử chỉ trung bình (ms) | |

Nếu **cảm biến tiệm cận không phát hiện tay ở ≥ 10 cm**, kích hoạt mặc định phải chuyển sang
**Quick Settings Tile + nút trong app** (Mode B/C), còn tiệm cận chỉ dùng làm trigger phụ.
