# ⌨️ KeyVN — Bàn phím Tiếng Việt tối giản & AI

<p align="center">
  <strong>Bàn phím Tiếng Việt tối giản &amp; AI cho Android — Miễn phí, không quảng cáo, mã nguồn mở.</strong>
</p>

<p align="center">
  <a href="https://dearboy9x9.github.io/KeyVN/">
    <img src="https://img.shields.io/badge/Trang%20t%E1%BA%A3i%20nhanh-T%E1%BA%A3i%20KeyVN%201%20ch%E1%BA%A1m-2563EB?style=for-the-badge&logo=googlechrome&logoColor=white" alt="Trang tải nhanh KeyVN 1 chạm">
  </a>
  &nbsp;
  <a href="https://github.com/dearboy9x9/KeyVN/releases/latest">
    <img src="https://img.shields.io/badge/Download-T%E1%BA%A3i%20KeyVN%20m%E1%BB%9Bi%20nh%E1%BA%A5t%20(APK)-007AFF?style=for-the-badge&logo=android&logoColor=white" alt="Tải KeyVN mới nhất">
  </a>
</p>

<p align="center">
  👉 <strong>Trang tải nhanh &amp; dùng thử trực tiếp trên điện thoại:</strong> <a href="https://dearboy9x9.github.io/KeyVN/">https://dearboy9x9.github.io/KeyVN/</a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/License-GPLv3-blue.svg" alt="License: GPL v3">
  <img src="https://img.shields.io/badge/Sound%20Pack-Leobog%20HI8SE-purple.svg" alt="Leobog HI8SE">
  <img src="https://img.shields.io/badge/Architecture-arm64--v8a-success.svg" alt="arm64-v8a">
</p>

**KeyVN** là bàn phím Android mã nguồn mở được tinh chỉnh chuyên sâu cho người dùng Việt Nam, kết hợp giao diện tối giản hiện đại (Sáng / Tối), lõi bỏ dấu Telex tự do thông minh, âm thanh phím cơ thật **Leobog HI8SE**, công cụ tính nhẩm sau dấu `=`, thanh dịch trực tiếp tích hợp 6 chiều và AI sửa chính tả cả câu.

---

## 📸 Ảnh chụp màn hình thực tế

<p align="center">
  <img src="https://github.com/user-attachments/assets/4ed344a4-ee6e-43c9-a936-55fff788b58e" width="260" alt="KeyVN - Giao diện bàn phím tối giản hiện đại" />
  &nbsp;
  <img src="https://github.com/user-attachments/assets/d3f9ad14-f7fa-4fba-8164-6e25bd48d26c" width="260" alt="KeyVN - Thanh công cụ và tiện ích nhập liệu thông minh" />
</p>

## 🎬 Video trải nghiệm thực tế

https://github.com/user-attachments/assets/48b5bafa-0d51-43f4-9d97-2fc16dcf2347

https://github.com/user-attachments/assets/9f483e15-dd75-41f2-b7e9-be38c3e8c1d3

---

## ✨ Bảng tính năng nổi bật (v1.9.0)

| Nhóm tính năng | Mô tả chi tiết |
|---|---|
| **🇻🇳 Bỏ dấu Telex tự do + Vá trượt phím 5 tầng (Chấm điểm tọa độ chạm)** | Bỏ dấu Telex tự do ở bất kỳ vị trí nào trong âm tiết, hỗ trợ đặt dấu kiểu mới/cũ, tự bảo vệ từ tiếng Anh, tên riêng & từ viết tắt chat (`ko`, `đc`, `stk`, `clb`, `150k`, `comment`, `github`, `vietnam`...). Tự động sửa trượt phím ngoại tuyến **5 tầng** (<2ms/từ): gộp ký tự lặp (`ttrường → trường`, `đượcc → được`), bỏ `w` thừa (`vieetws → viết`, `bietws → biết`), đảo phím lệch nhịp (`kôhng → không`, `ngưiof → người`, `tinegs → tiếng`, `mouns → muốn`), xóa ký tự quệt cạnh (`khônhg → không`, `cpos → có`), thay phím lân cận (`tuej → tự`, `suej → sự`, `nuer → nữ`, `ngyoiwf → người`) và **Tầng 5 tách từ dính Space** (`hoomvnay → hôm nay`, `khoongnbieets → không biết`, `đilàm → đi làm`, `ănvcơm → ăn cơm`). Từ **v1.9.0**, kết hợp **chấm điểm tọa độ điểm chạm thực tế `(x, y)`** chuẩn hóa theo kích thước bàn phím để ưu tiên đúng phím gần điểm chạm thật khi có nhiều ứng viên cạnh tranh và giảm sửa nhầm sang phím xa hàng xóm. |
| **↩️ Hoàn tác 1 phím Backspace, Tự học lỗi gõ cá nhân & Từ bỏ qua** | Chạm **Backspace** ngay sau khi từ (hoặc cụm 2 từ tách bởi Tầng 5) vừa tự sửa để khôi phục trọn vẹn về từ gốc. Bàn phím tự học **cặp lỗi gõ cá nhân** khi bạn xóa một từ sai rồi gõ lại đúng từ đó đủ 2 lần (VD: xóa `koong` gõ `không`, xóa `đưc` gõ `được` → từ lần 3 tự sửa theo thói quen riêng, lưu tối đa 300 cặp LRU kèm Sao lưu/Khôi phục). Nếu hoàn tác cùng một từ **từ 2 lần trở lên**, bàn phím tự hủy học (nếu có) và đưa vào **Danh sách trắng cá nhân** để không tự sửa từ đó nữa. |
| **✨ AI Sửa chính tả & Ngữ cảnh cả câu (Hybrid)** | Nút **✨ AI Sửa chính tả** ghim sẵn trên thanh công cụ (hoặc tùy chọn **bấm Space 2 lần**). Kết nối **Gemini AI** sửa sạch chính tả, lỗi trượt Telex, dấu câu và ngữ cảnh cả câu mà giữ nguyên 100% ý gốc & cách xưng hô thân mật, kèm nút **↩️ Hoàn tác** 6 giây. Khi **mất mạng hoặc chưa nhập API Key**, tự động chuyển sang **Sửa nhanh ngoại tuyến (⚡)** dựa trên lõi 4 tầng. |
| **🧮 Tính nhẩm nhanh trực tiếp sau dấu `=`** | Gõ biểu thức toán học ngay trong ô chat rồi bấm `=` để tính tức thì (VD: `150k*4=600.000`, `2tr-350k=1.650.000`, `1.200.000*10%=120.000`), hỗ trợ `k`, `tr`, `%`, dấu chấm hàng nghìn, phẩy thập phân và tính nối tiếp. Tự động sao chép kết quả dạng số trơn vào Clipboard (`600000`) và tự tính lại sau 1 giây khi quay lại sửa công thức (kể cả phép tính nối tiếp) mà vẫn giữ nguyên vị trí con trỏ. |
| **🌐 Thanh dịch trực tiếp tích hợp 6 chiều** | Tích hợp trực tiếp ngay trên bàn phím, hỗ trợ dịch qua lại **Việt ⇄ Anh ⇄ Trung** và nút **Dịch Clipboard** 1 chạm để chèn hoặc thay thế nhanh đoạn văn đang soạn. |
| **🔊 Âm thanh phím cơ thật `Leobog HI8SE`** | 2 chế độ âm thanh tinh gọn: **Leobog HI8SE** (cắt từ bản thu phím cơ thật với 4 biến thể phím chữ xoay vòng ngẫu nhiên + âm riêng cho Space, Backspace, Enter) và **Êm đồng bộ theo phím chữ** (loại bỏ tiếng tạch tạch chói tai). |
| **📋 Quản lý Clipboard thông minh (Chọn nhiều & Hoàn tác)** | Chọn nhiều & xóa tùy chọn nội dung trong lịch sử Clipboard (nút **Chọn chưa ghim** 1 chạm bảo vệ mục đã ghim, **Hoàn tác 1 chạm** phòng xóa nhầm và chặn triệt để lỗi nội dung vừa xóa tự xuất hiện lại từ bộ nhớ tạm hệ thống). |
| **🎨 Giao diện tối giản, Cài đặt phổ thông & Xem trước bàn phím trực tiếp** | Giao diện **Sáng / Tối tối giản hiện đại**, màn **Cài đặt KeyVN** gom gọn 5 nhóm rõ việc + ngăn Nâng cao, và màn **Căn chỉnh bàn phím trực quan (Live Preview)** kéo thanh trượt chỉnh độ cao phím, lề dưới, khoảng cách & bo góc phím kèm chuyển nhanh `QWERTY`/`123` và `Sáng`/`Tối` thấy ngay kết quả trước khi lưu. Hỗ trợ nhập liệu giọng nói, từ điển cá nhân gõ tắt, vuốt phím Space di chuyển con trỏ mượt mà và **Sao lưu / Khôi phục** toàn bộ cài đặt chỉ với 1 chạm. |
| **🔄 Kiểm tra cập nhật 1 chạm ngay trong Cài đặt** | Kiểm tra bản phát hành mới nhất từ GitHub Releases ngay trong ứng dụng, tự động chọn đúng tệp APK theo chip máy và mở trình duyệt tải cài đè an toàn không cần cấp quyền cài đặt nhạy cảm. |

---

## 🚀 Hướng dẫn cài đặt & kích hoạt (3 bước)

### 1. Tải & cài đặt ứng dụng
- Bấm nút tải trên cùng hoặc truy cập trang **[Releases mới nhất](https://github.com/dearboy9x9/KeyVN/releases/latest)** và tải tệp **`KeyVN-v...-arm64-v8a.apk`**.
- Cài đặt trực tiếp (nếu nâng cấp từ bản cũ, cài đè giữ nguyên toàn bộ cài đặt, từ điển cá nhân và danh sách từ đã học).
- Mở **Cài đặt Android → Ngôn ngữ & phương thức nhập** (hoặc **Quản lý chung → Danh sách bàn phím**), bật bàn phím **KeyVN** và đặt làm bàn phím mặc định.

### 2. Bật nút Micro (Nhập liệu giọng nói)
- Vào **Cài đặt hệ thống → Quản lý chung → Danh sách bàn phím và mặc định**, bật **Nhập bằng giọng nói của Google** (*Google Voice Typing*).
- Chạm biểu tượng **Micro** trên thanh công cụ bàn phím để nhập liệu giọng nói tiếng Việt tức thì.

### 3. Kích hoạt Gemini AI Sửa chính tả miễn phí (30 giây)
> *Mẹo: Không cần API Key bạn vẫn có thể bấm nút **✨** để chạy chế độ **Sửa nhanh ngoại tuyến (⚡)**.*

1. Lấy API Key miễn phí tại **[https://aistudio.google.com/apikey](https://aistudio.google.com/apikey)** (đăng nhập Google → **Create API key**).
2. Mở ứng dụng bàn phím → **AI Sửa chính tả → Gemini API Key** và dán khóa của bạn vào (khóa chỉ lưu cục bộ trên thiết bị, không gửi đi đâu ngoài máy chủ Gemini).
3. Bấm **Kiểm tra kết nối API** để xác nhận kết nối thành công.

---

## 📜 Mã nguồn mở & Giấy phép (GPL-3.0)

**KeyVN** (`https://github.com/dearboy9x9/KeyVN`) là dự án mã nguồn mở phát hành theo giấy phép **GNU General Public License v3.0 (GPL-3.0)**.

### Ghi nhận nguồn gốc (Credits)
- **[HeliBoard](https://github.com/Helium314/HeliBoard)** — nền tảng bàn phím tùy biến mã nguồn mở hiện đại.
- **[OpenBoard](https://github.com/openboard-team/openboard)** & **AOSP LatinIME** — mã nguồn bàn phím Android gốc.
- **[VietTelex](https://github.com/ptrinh/viettelex)** — lõi xử lý bộ gõ Telex và dữ liệu từ vựng tiếng Việt.

### Tài liệu liên quan
- Chi tiết kỹ thuật bộ gõ Telex: [`docs/VIETNAMESE_TELEX.md`](docs/VIETNAMESE_TELEX.md)
- Ghi chú phát hành chuẩn: [`RELEASE_NOTES.md`](RELEASE_NOTES.md)
