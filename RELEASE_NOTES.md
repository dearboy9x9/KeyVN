## v1.11.1

- **Bỏ qua mã sản phẩm chứa số khi tính nhẩm bán hàng:** Nhận diện chính xác số lượng thật thay vì nhầm mã hàng (`66u`, `333`, `100zz`, `16 pro`, `size 42`...). Ví dụ: `2 cước 66u x 180k + 30 gen x 1000 =` ra đúng `390.000`, `2 thùng bia 333 x 350k =` ra `700.000`, `2 iphone 16 pro x 25tr =` ra `50.000.000`.
- **Tự tách đơn vị viết dính liền số lượng:** Hỗ trợ các cụm gõ nhanh không dấu cách như `30gen`, `2sợi`, `5ly`, `3cái`, `2đêm` (`Cước 66u 2 sợi x 180k + 30gen x 1000 = 390.000`).
- **Chuẩn hóa hậu tố & nhãn tiền tố:** Chỉ tính hậu tố `u` (USDT) khi đứng độc lập (`1000u x 25.850 = 25.850.000`), không nhầm vào mã hàng; giữ chuẩn nhãn tiền tố như `Sân 3 2 tiếng x 120k = 240.000`.

---

## v1.10.0

- Làm mới giao diện Cài đặt KeyVN: mặc định Tiếng Việt (có cần gạt chuyển nhanh Tiếng Việt / English), gom gọn 5 nhóm phổ thông, bỏ sạch mục trùng lặp và dọn màn hình Giới thiệu.
- Thêm màn hình Căn chỉnh bàn phím trực quan (Live Preview) ghim cố định: kéo chỉnh độ cao, lề dưới (dp), kích thước và bo góc phím thấy ngay kết quả trước khi lưu.
- Tự động bung phím tắt cá nhân ngay khi nhấn phím Cách hoặc dấu câu (hỗ trợ hoàn tác bằng 1 lần Backspace).
- Thêm nút Gõ tắt nhanh ngay cạnh biểu tượng AI trên thanh công cụ để thêm/cập nhật phím tắt ngay khi đang chat, kèm tính năng Xuất bộ gõ tắt (`.json`).
- Cải thiện tự sửa lỗi dư phím trượt cuối từ (kể cả khi kết thúc bằng dấu `.`), lọc bỏ từ sai còn sót trên thanh gợi ý và nâng cấp bộ tự học lỗi gõ cá nhân chống học ngược.

---

# ⌨️ KeyVN — Bàn phím Tiếng Việt tối giản & AI

**KeyVN** là bàn phím Android miễn phí, không quảng cáo, mã nguồn mở tại [dearboy9x9/KeyVN](https://github.com/dearboy9x9/KeyVN), kết hợp giao diện tối giản hiện đại (Sáng / Tối), lõi bỏ dấu Telex tự do thông minh, âm thanh phím cơ thật **Leobog HI8SE**, công cụ tính nhẩm sau dấu `=`, thanh dịch trực tiếp tích hợp 6 chiều và AI sửa chính tả cả câu.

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

## ✨ Tính năng nổi bật (đến v1.9.0)

| Nhóm tính năng | Chi tiết |
|---|---|
| **🇻🇳 Bỏ dấu Telex tự do + Vá trượt phím 5 tầng (Chấm điểm tọa độ chạm)** | Bỏ dấu Telex tự do ở bất kỳ vị trí nào trong âm tiết, đặt dấu kiểu mới/cũ, tự bảo vệ từ tiếng Anh, tên riêng & từ viết tắt chat (`ko`, `đc`, `stk`, `clb`, `150k`, `comment`, `github`, `vietnam`...). Tự động sửa trượt phím ngoại tuyến **5 tầng** cực nhanh (<2ms/từ): Tầng 1–4 vá lỗi gõ trượt (`kôhng → không`, `ngưiof → người`, `tinegs → tiếng`, `mouns → muốn`, `ttrường → trường`, `đượcc → được`, `vieetws → viết`, `tuej → tự`, `cpos → có`) và **Tầng 5 tách từ dính Space** (`hoomvnay → hôm nay`, `khoongnbieets → không biết`, `đilàm → đi làm`, `ănvcơm → ăn cơm`). Từ **v1.9.0**, kết hợp **chấm điểm tọa độ điểm chạm thực tế `(x, y)`** chuẩn hóa theo kích thước bàn phím để ưu tiên đúng phím gần điểm chạm thật khi có nhiều ứng viên và giảm sửa nhầm sang từ lạ. |
| **↩️ Hoàn tác 1 phím Backspace, Tự học lỗi cá nhân & Từ bỏ qua** | Bấm **Backspace** ngay sau khi từ hoặc cụm 2 từ tách Tầng 5 vừa tự sửa để khôi phục trọn vẹn từ gốc. Bàn phím tự học **cặp lỗi gõ cá nhân** khi bạn xóa đi gõ lại cùng một từ sai thành từ đúng đủ 2 lần (VD: `koong → không`, `đưc → được`, lưu tối đa 300 cặp LRU kèm Sao lưu/Khôi phục). Nếu hoàn tác cùng một từ **từ 2 lần trở lên**, bàn phím tự hủy cặp cá nhân (nếu có) và đưa vào **Danh sách trắng cá nhân** để không bao giờ tự sửa từ đó nữa. |
| **✨ AI Sửa chính tả & Ngữ cảnh cả câu (Hybrid)** | Nút **✨ AI Sửa chính tả** ghim sẵn trên thanh công cụ (hoặc tùy chọn **bấm Space 2 lần**). Dùng **Gemini AI** sửa sạch chính tả, dấu câu và ngữ cảnh cả câu mà vẫn giữ nguyên giọng điệu tự nhiên, kèm nút **↩️ Hoàn tác** trong 6 giây. Khi **mất mạng hoặc chưa nhập API Key**, bàn phím tự động chuyển sang **Sửa nhanh ngoại tuyến (⚡)** không làm gián đoạn thao tác. |
| **🧮 Tính nhẩm trực tiếp sau dấu `=`** | Gõ phép tính bất kỳ ngay trong ô chat rồi bấm `=` để ra kết quả tức thì (VD: `150k*4=600.000`, `2tr-350k=1.650.000`, `1.200.000*10%=120.000`), hỗ trợ `k`, `tr`, `%`, dấu chấm hàng nghìn, phẩy thập phân và tính nối tiếp. Tự động sao chép kết quả dạng số trơn vào Clipboard (`600000`) và tự tính lại sau 1 giây khi quay lại sửa công thức (kể cả phép tính nối tiếp) mà vẫn giữ nguyên vị trí con trỏ. |
| **🌐 Thanh dịch trực tiếp tích hợp 6 chiều** | Thanh dịch tích hợp ngay trên bàn phím, hỗ trợ dịch nhanh 6 chiều **Việt ⇄ Anh ⇄ Trung** và nút **Dịch Clipboard** 1 chạm để thay thế hoặc chèn thẳng vào ô nhập liệu. |
| **🔊 Âm thanh phím cơ thật `Leobog HI8SE`** | Cắt trực tiếp từ bộ âm phím cơ thật **Leobog HI8SE** (4 biến thể phím chữ xoay vòng ngẫu nhiên + âm riêng cho Space, Backspace, Enter) cho cảm giác gõ trầm ấm, sống động; đi kèm chế độ **Êm đồng bộ theo phím chữ** không còn tiếng tạch tạch khó chịu. |
| **📋 Chọn nhiều & xóa tùy chọn Clipboard (kèm Hoàn tác)** | Chế độ chọn nhiều mục để xóa nhanh trong lịch sử Clipboard với nút **Chọn chưa ghim** (bảo vệ mục đã ghim), thanh **↩️ Hoàn tác** 1 chạm phòng xóa nhầm và cơ chế chặn nội dung vừa xóa tự xuất hiện lại từ bộ nhớ tạm hệ thống. |
| **🎨 Giao diện tối giản, Cài đặt 5 nhóm & Xem trước bàn phím trực tiếp** | Giao diện **Sáng / Tối tối giản hiện đại**; màn **Cài đặt KeyVN** được thiết kế lại cho người dùng phổ thông (5 nhóm rõ việc + ngăn Nâng cao, Việt hóa đầy đủ, sạch dấu vết HeliBoard) và bổ sung màn **Căn chỉnh bàn phím trực quan (Live Preview)** giúp chỉnh trực tiếp độ cao phím, khoảng cách lề dưới, khoảng cách & bo góc phím với nút chuyển nhanh `QWERTY`/`123` và `Sáng`/`Tối` trước khi bấm Lưu. |
| **🔄 Kiểm tra cập nhật 1 chạm ngay trong Cài đặt** | Kiểm tra bản phát hành mới nhất trực tiếp từ GitHub Releases ngay trong Cài đặt, tự động chọn đúng tệp APK theo chip máy và mở trình duyệt tải cài đè an toàn. |

---

## 🚀 Hướng dẫn cài đặt & kích hoạt nhanh (3 bước)

### Bước 1: Tải và cài đặt APK
1. Tải tệp **`KeyVN-v...-arm64-v8a.apk`** ở phần **Assets** bên dưới (hoặc tại [Releases mới nhất](https://github.com/dearboy9x9/KeyVN/releases/latest), tương thích hầu hết điện thoại Android hiện nay).
2. Mở tệp `.apk` để cài đặt. Nếu đang dùng phiên bản cũ hơn, bạn chỉ cần **cài đè trực tiếp** — toàn bộ cài đặt, từ điển gõ tắt và danh sách từ đã học đều được giữ nguyên 100%.
3. Vào **Cài đặt hệ thống → Ngôn ngữ & bàn phím** (hoặc **Quản lý chung → Danh sách bàn phím**), bật bàn phím **KeyVN** và chọn làm bàn phím mặc định.

### Bước 2: Bật nút Micro (Nhập liệu giọng nói)
1. Trong **Cài đặt hệ thống → Quản lý chung → Danh sách bàn phím và mặc định**, đảm bảo đã bật **Nhập bằng giọng nói của Google** (*Google Voice Typing*).
2. Từ đó, chỉ cần chạm biểu tượng **Micro** trên thanh công cụ bàn phím để đọc tiếng Việt thành văn bản tức thì.

### Bước 3: Lấy Gemini API Key miễn phí (30 giây) cho AI Sửa chính tả sâu
> *Không bắt buộc: nếu chưa nhập Key, nút **✨** vẫn hoạt động ở chế độ **Sửa nhanh ngoại tuyến (⚡)**.*

1. Truy cập **[https://aistudio.google.com/apikey](https://aistudio.google.com/apikey)** bằng tài khoản Google và bấm **Create API key** (hoàn toàn miễn phí).
2. Mở ứng dụng bàn phím → **AI Sửa chính tả → Gemini API Key**, dán khóa vừa tạo vào và lưu lại.
3. Bấm **Kiểm tra kết nối API** ngay bên dưới để xác nhận khóa hoạt động ổn định.

---

## 📜 Mã nguồn mở & Giấy phép (GPL-3.0)

Phát hành theo giấy phép **GNU General Public License v3.0 (GPL-3.0)** tại **[https://github.com/dearboy9x9/KeyVN](https://github.com/dearboy9x9/KeyVN)**.

**Credits:** [HeliBoard](https://github.com/Helium314/HeliBoard) · [OpenBoard](https://github.com/openboard-team/openboard) · AOSP LatinIME · [VietTelex](https://github.com/ptrinh/viettelex)
