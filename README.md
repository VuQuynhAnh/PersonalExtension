# Personal Extension (PEX)

*A Personal Android Extension Platform.* App Android cá nhân gom các tiện ích vào **một APK** (package
`com.personalextension.app`), cho máy đích OPPO Find X8, ColorOS 15 bản Trung Quốc. Không máy chủ, không root, không phí.

Mở app là màn **Tiện ích**: mỗi tiện ích một thẻ, bấm để mở, công tắc để bật/tắt. Tắt tiện ích thì nó ngừng mọi việc
chạy nền và gỡ widget của nó; cài đặt và dữ liệu vẫn giữ. Màn **Cài đặt** có phiên bản và nút cập nhật cả app.

| Tiện ích | Việc |
|---|---|
| **Gmail Assistant** | Tự kiểm Gmail và Google Chat theo khung giờ rồi phát thông báo, vì thông báo Gmail trên máy đích không đáng tin. Đang là **PoC đo khả năng chạy nền**. Chỉ quyền đọc, chỉ lấy metadata |
| **Lịch âm** | Lịch âm Việt Nam, đổi ngày âm ↔ dương, widget lịch tháng 4x4 và **ô ngày 1x1** (thứ, ngày dương, ngày âm hôm nay). Chạy hoàn toàn trên máy |
| **Khoanh tìm** | Thay Circle to Search của Google (máy đích không có): giữ **thanh kích hoạt** (đặt ở đâu tuỳ ý bằng toạ độ) vài giây hoặc bấm ô Cài đặt nhanh → chụp màn hình → khoanh thứ cần tìm → gửi sang **Google Lens** hoặc **Gemini** |
| **Chặng đổi pin** | Đi xa bằng xe máy điện VinFast thuê pin: nhập điểm đi, điểm đến và tình trạng pin, app tìm đường xe máy ngắn nhất rồi chỉ ra **khoảng nào trên đường phải đổi pin**. Xem tủ còn pin quanh đó trong app VinFast E-Scooter, bấm **Dẫn đường** để Google Maps dẫn tới. Tab **Chỉ đường**: đang dẫn đường bằng Google Maps thì mỗi chỉ dẫn rẽ thành một thông báo ngắn ("200 m rẽ trái") để app đồng hồ (Huawei Health…) chuyển sang đồng hồ, kèm cảnh báo quá tốc độ. Cho đồng hồ không cài được app bản đồ (Huawei Band) |

Chuyển từ app cũ (Gmail Assistant `app.gmailassistant`, Lịch âm `app.mylunarcalendar`): PEX là app mới, cài song song
được. Gmail phải tạo thêm OAuth client cho package mới (Bước 3) và đăng nhập lại; chỉ bật theo dõi ở **một** app để
không báo trùng. Khi PEX chạy ổn thì gỡ hai app cũ.

<!-- BUILD:START -->
## Bản mới nhất

*(CI tự cập nhật mục này sau mỗi lần build, đừng sửa tay.)*

- Phiên bản: **0.2.54** (build #54, commit `4fbd46e`, 2026-12-21 16:54 (giờ VN))
- Tải APK: [personalextension.apk](https://github.com/VuQuynhAnh/PersonalExtension/releases/latest/download/personalextension.apk) (link luôn trỏ tới bản mới nhất)
- Thay đổi: xem [Releases](https://github.com/VuQuynhAnh/PersonalExtension/releases)
- SHA-1 khoá ký (OAuth client Android): `FF:A4:2C:DC:0E:3E:6B:B1:CF:C9:A8:67:91:52:67:6C:93:C9:C2:35`
<!-- BUILD:END -->

## Tự động build và phát hành (CI/CD)

Mỗi lần push code lên nhánh `main`, GitHub Actions (`.github/workflows/android.yml`) tự chạy:

1. Unit test. Sai thì dừng, không phát hành.
2. Build APK, ký bằng khoá cố định lấy từ Secret (repo công khai nên khoá không nằm trong repo; CI không bao giờ tự tạo khoá mới).
3. Tạo bản phát hành `pex-v<số build>` trên GitHub, đính `personalextension.apk`, ghi chú gồm mục **Có gì mới** (lấy từ tiêu đề commit `feat`/`fix`/`perf` kể từ bản trước, app hiện mục này khi có bản mới), cách cài và SHA-1. Vì vậy tiêu đề các commit đó viết thành câu người dùng hiểu được.
4. Cập nhật mục **Bản mới nhất** ở trên (commit tự động có `[skip ci]` nên không build lặp).

Chỉ sửa file `.md` thì không build lại. Muốn build tay: tab **Actions** → workflow **Android** → **Run workflow**.
Điện thoại đã cài app thì tải APK mới và cài đè lên, dữ liệu giữ nguyên.

## Hướng dẫn cài đặt từng bước

**(PC)** làm trên trình duyệt máy tính, **(ĐT)** làm trên điện thoại.

### Bước 1 – Khoá ký (PC, một lần)

App ký bằng một khoá cố định `release-key.p12`: Google nhận app theo SHA-1 của khoá (OAuth client, Bước 3) và Android chỉ
cho cài đè bản cùng khoá. Repo công khai nên khoá **chỉ nằm ở Secret**, bản gốc cất ngoài repo (`.gitignore` chặn `*.p12`).

1. Mở repo trên GitHub → **Settings** → menu trái **Secrets and variables → Actions** → mục **Repository secrets** → **New repository secret**.
2. `ANDROID_KEYSTORE_PASSWORD`: mật khẩu của khoá.
3. `ANDROID_KEYSTORE_BASE64`: nội dung khoá dạng base64. Trên Windows, mở PowerShell ở thư mục có `release-key.p12`, chạy
   `[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD/release-key.p12")) | Set-Clipboard` rồi dán vào ô Secret.

CI kiểm SHA-1 của khoá phải đúng SHA-1 đã đăng ký (Bước 3), sai là dừng. **Cất khoá và mật khẩu ở chỗ an toàn**: mất thì
phải tạo khoá mới, mọi máy gỡ app cài lại và sửa SHA-1 trong Google Cloud.

### Bước 2 – Build APK (PC)

1. Push code lên `main` là tự build. Lần đầu (hoặc muốn build lại) thì vào tab **Actions** → chọn workflow **Android** bên trái → **Run workflow → Run workflow**.
2. Chờ khoảng 5–10 phút:
   - ✅ xanh: sang bước 3.
   - ❌ đỏ: bấm vào lần chạy → bấm bước bị đỏ → chép các dòng lỗi để sửa.

### Bước 3 – Lấy SHA-1 và cấu hình Google Cloud (PC, một lần)

**Lấy SHA-1:** xem mục **Bản mới nhất** ở đầu README, hoặc ghi chú của bản phát hành trong **Releases**
(dòng `SHA-1 khoá ký: AB:CD:…`). SHA-1 cũng in trong log bước "Khoá ký cố định" của CI. Khoá không đổi nên SHA-1 không đổi giữa các bản.

**Cấu hình Google Cloud:**

1. Vào https://console.cloud.google.com, đăng nhập tài khoản Google **cá nhân**, tạo project mới (vd `mail-notifier`).
2. Ô tìm kiếm trên cùng gõ **Gmail API** → **Enable**.
3. Vào **Google Auth Platform** (tên cũ là "OAuth consent screen") → **Get started**:
   - App name: tên trung tính, vd `Mail Notifier`. **Không** chứa chữ Google hay Gmail.
   - Support email: email của bạn
   - Audience: **External**
   - Contact email: email của bạn → đồng ý → **Create**
4. Mục **Audience**:
   - **Test users → Add users**: thêm mọi địa chỉ Gmail sẽ dùng trong app → **Save**. Ở trạng thái Testing, tài khoản không có trong danh sách này bị Google từ chối.
   - **Nên làm: Publish app** (mục **Audience** → **Publish app** → xác nhận) để thành **In production**. Ở Testing, Google cho quyền hết hạn **7 ngày** sau lúc cấp: tới hạn, tài khoản đó ngừng báo thư tới khi bạn cấp lại. In production thì không còn hạn này; đổi lại, lúc cấp quyền hiện màn "Google chưa xác minh ứng dụng này" → **Nâng cao** → **Đi tới … (không an toàn)** → tiếp tục như thường, và tối đa 100 người dùng (dùng cá nhân thì thừa). Không cần gửi Google xét duyệt.
     Publish xong, quyền đã cấp lúc còn Testing có thể vẫn hết hạn theo lịch cũ: nếu app báo "Cần cấp lại quyền" thì cấp lại một lần, các lần cấp sau không còn hạn 7 ngày.
     Nút Publish bị khoá với câu "must complete your configuration on the Branding page" dù Branding không báo thiếu ô nào: đã gặp 2026-12-09, nhiều người cùng gặp trên diễn đàn Google (10/2026), Google chưa có cách sửa chính thức. Có thể thử (chưa xác nhận có tác dụng): điền thêm **Branding** → App domain (trang chủ, chính sách bảo mật) rồi thử lại sau vài ngày.
     Chưa Publish được thì vẫn dùng Testing: app báo "Cần cấp lại quyền" (chấm vàng, thông báo hệ thống), bấm vào tài khoản ở tab Tổng quan → **Cấp lại quyền Gmail**.
5. Mục **Clients → Create client** (đã có client cho Gmail Assistant cũ thì vẫn tạo thêm client này; SHA-1 giống
   client cũ vì khoá ký không đổi):
   - Application type: **Android**
   - Package name: `com.personalextension.app`
   - SHA-1: dán chuỗi vừa chép
   - **Create**

Mục Data Access không cần thêm scope: app tự xin quyền đọc thư lúc đăng nhập.

**Google Chat (chỉ tài khoản công ty Workspace, tuỳ chọn):**

6. Ô tìm kiếm gõ **Google Chat API** → **Enable**.
7. Trong trang Google Chat API → tab **Configuration**: App name (vd `Mail Notifier`), Avatar URL (ảnh bất kỳ, vd `https://www.gstatic.com/images/branding/product/2x/chat_48dp.png`), Description; **bỏ chọn** các tính năng tương tác (Interactive features) → **Save**. Chat API trả 404 cho mọi lời gọi nếu chưa có bước này.
8. Ô tìm kiếm gõ **People API** → **Enable**. Cần để thông báo Chat hiện tên người gửi (Chat API không trả tên); thiếu bước này thì thông báo vẫn có, tin nhắn riêng chỉ ghi "Tin nhắn riêng".
9. Trên điện thoại: tab **Tổng quan** → bấm tài khoản công ty → **Cấp quyền Chat** (đã cấp từ bản cũ thì bấm **Cấp lại quyền Chat** một lần để thêm quyền danh bạ). Lần kiểm đầu chỉ lấy mốc; từ lần sau báo tin mới.

App chỉ đọc: danh sách phòng, tin, mình là thành viên nào, cài đặt thông báo và mốc đã đọc của từng phòng, và tên người gửi trong danh bạ công ty. IT công ty có thể chặn Chat riêng với Gmail; khi đó app báo và ngừng tự kiểm Chat của tài khoản đó. IT chặn riêng quyền danh bạ thì app xin lại chỉ quyền Chat: tin Chat vẫn báo, chỉ thiếu tên người gửi.

### Bước 4 – Cài APK lên điện thoại (ĐT)

1. Tải `personalextension.apk` (repo công khai, không cần đăng nhập): mở link **Tải APK** trong mục **Bản mới nhất** bằng
   trình duyệt trên điện thoại (hoặc Releases → bản mới nhất → Assets → `personalextension.apk`), hoặc tải về PC rồi
   chuyển sang điện thoại.
2. Mở file APK để cài. ColorOS có thể chặn:
   - Hiện cảnh báo nguồn không xác định: cho phép app bạn dùng để mở file.
   - ColorOS bản Trung Quốc thường có chế độ "thuần khiết / bảo vệ cài đặt" chặn APK ngoài cửa hàng:
     có thể phải tạm tắt trong phần bảo mật hoặc cài đặt ứng dụng. Tên menu chưa được kiểm trên ColorOS 15 bản Trung Quốc.

### Bước 5 – Thiết lập app (ĐT)

Mở **Personal Extension** → thẻ **Gmail Assistant**. Lần đầu tiện ích vào thẳng tab **Hướng dẫn**: làm lần lượt từng bước, bước xong tự có dấu ✓.

1. **Google Cloud:** bước 1 của tab Hướng dẫn có nút mở thẳng từng trang cần làm. Package `com.personalextension.app` và SHA-1 lấy ở Bước 3 (app không hiện các giá trị này).
2. **Thêm tài khoản:** chọn tài khoản → Google báo "Google chưa xác minh ứng dụng này" → **Nâng cao → Đi tới Mail Notifier (không an toàn)** → cho phép quyền đọc thư. Đây là app bạn tự build nên an toàn.
   Lỗi thì app hiện mã và cách xử lý (bảng dưới).
3. Cấp quyền: thông báo, báo thức chính xác, bỏ tối ưu pin (mỗi dòng có nút Cấp).
4. **Mở cài đặt app** → trong ColorOS cho phép chạy nền và tự khởi động; khoá thẻ Personal Extension ở màn đa nhiệm.
5. Bật thông báo nổi / màn khoá của kênh **Thư mới** (ColorOS hay tắt sẵn) → **Gửi thử**. Dùng đồng hồ: bật **Personal Extension** trong app đồng hồ (Huawei Health, Mi Fitness…), kênh phải có âm thanh → **Thử cho đồng hồ**, về màn hình chính rồi khoá máy (đừng vuốt app khỏi đa nhiệm, vì như vậy app bị tắt và thông báo thử không phát).
6. **Bật theo dõi**. Chỉnh giờ thông báo ở tab **Thiết lập** nếu cần. Tuỳ chọn: thêm tiện ích.

| Mã lỗi khi thêm tài khoản | Nghĩa | Xử lý |
|---|---|---|
| 10 | Google không nhận ra app | Bước 3: OAuth client Android đúng package `com.personalextension.app` và đúng SHA-1; đã bật Gmail API |
| 8 | Thường là chưa có OAuth client cho package `com.personalextension.app` (vd mới chuyển từ app cũ), hiếm khi là lỗi tạm thời của Play services | Làm như mã 10; đã đúng hết thì thử lại sau ít phút |
| Màn Google báo "access_denied" / đóng không kết quả | App đang ở Testing mà tài khoản chưa là test user | Audience → Test users → thêm địa chỉ đó |
| 16 / 12501 | Đã huỷ ở màn Google | Thêm lại, bấm Cho phép |
| 7 | Không có mạng | Kiểm kết nối |
| HTTP 403 khi thêm | Gmail API chưa bật | Bật Gmail API trong project |
| "Bị IT công ty chặn" (tài khoản công ty) | Quản trị viên Workspace chặn app đọc Gmail | Chỉ IT mở được. App báo một lần rồi ngừng tự kiểm tài khoản đó; bấm Kiểm ngay hoặc Cấp lại quyền để thử lại |

### Màn hình Gmail Assistant

| Tab | Nội dung |
|---|---|
| Tổng quan | Chấm trạng thái chung, bật/tắt theo dõi, đang trong hay ngoài giờ thông báo, việc cần xử lý (bấm Xử lý ở cảnh báo của tài khoản là mở thẳng popup tài khoản đó). **Tài khoản**: mỗi tài khoản một **chấm trạng thái** (xanh lá bình thường, vàng cần cấp quyền, đỏ chưa kết nối), bấm vào mở popup trạng thái Gmail/Chat, Cấp lại quyền, Xoá; nút **Thêm tài khoản Gmail**. **Lần kiểm gần nhất**, lần kế tiếp, Kiểm ngay |
| Thiết lập | **Giờ thông báo**, chu kỳ và cách chạy nền (**Ưu tiên tối ưu pin** / **Ưu tiên thông báo chính xác**, icon dấu hỏi giải thích), quyền, thông báo thử và **Thử cho đồng hồ**, Xuất CSV nhật ký |
| Hướng dẫn | Các bước thiết lập quan trọng kèm nút mở thẳng trang cần làm, tự đánh dấu bước đã xong |

Giao diện theo Material You: Android 12+ lấy màu theo hình nền, cả trong app và tiện ích.

**Tiện ích màn hình chính:** tab Hướng dẫn → **Thêm tiện ích**. Launcher không hỗ trợ thì thêm tay: giữ tay lên chỗ trống ở màn hình chính → Tiện ích → Personal Extension → Gmail Assistant.
Tiện ích hiện trạng thái, giờ kiểm gần nhất, số thư đã báo, giờ kiểm kế tiếp; nút ↻ kiểm ngay. Nó chỉ cập nhật sau mỗi lần kiểm, không tự đánh thức máy.

### Cập nhật ngay trong app

Một nút cho cả app (mọi tiện ích): Personal Extension → tab **Cài đặt** → **Kiểm tra bản mới → Cập nhật ngay** (mở app cũng tự hỏi, tối đa 6 giờ một lần).
App hỏi bản phát hành mới nhất của chính repo này (công khai, không cần token) rồi tải `personalextension.apk`.
Lần đầu Android bắt cho phép app "cài ứng dụng không rõ nguồn"; hệ thống có thể hỏi xác nhận khi cài. Dữ liệu giữ nguyên.
Bản 0.2.19 trở về trước tìm bản mới ở repo `PersonalExtension-releases` (không còn dùng) nên luôn báo "không có bản mới":
cài tay một lần bản mới nhất (Bước 4), từ đó nút cập nhật chạy.

### Lỗi gần nhất

App bị Android đóng ("Personal Extension tiếp tục dừng") thì lần mở sau tab **Cài đặt** có thẻ **Lỗi gần nhất**: giờ, phiên bản và vị trí lỗi trong code.
Bấm **Chép** rồi gửi cho người sửa (máy không cắm máy tính thì đây là cách duy nhất biết app hỏng ở đâu); **Xoá** khi đã gửi.
Chỉ lưu một lỗi mới nhất, trong bộ nhớ riêng của app, không tự gửi đi đâu.

### Bước 6 – Chạy đo

1. Dùng máy bình thường **một ngày ở Ưu tiên tối ưu pin** (chế độ A), rồi **một ngày ở Ưu tiên thông báo chính xác** (chế độ B). Trong ngày có lúc để máy nằm yên trên bàn ≥ 2 giờ.
2. Chen vào: đổi Wi-Fi ↔ 4G/5G, bật chế độ máy bay 10 phút, khởi động lại máy một lần.
3. Ghi pin % đầu và cuối mỗi ngày, chụp màn dùng pin và dữ liệu của app trong cài đặt.
4. Cuối cùng vào tab **Thiết lập** → **Nhật ký đo → Xuất CSV** rồi phân tích trên máy tính (cột `trigger` để loại lần bấm tay; `screen_on`, `network` là lần kiểm sớm khi bật màn hình, khi có mạng lại).

App không có màn số đo, chỉ ghi file nhật ký và tự xoá bản ghi quá 7 ngày, nên không nặng máy.
Nhật ký không ghi địa chỉ email, người gửi, tiêu đề hay token; tài khoản ghi theo số thứ tự (a1, a2).

## Lịch âm

- **Lịch:** lịch tháng có ngày âm, ngày lễ/Tết; chạm một ngày xem ngày âm, can chi ngày/tháng/năm, tiết khí. Vuốt ngang
  hoặc ‹ › để chuyển tháng; chạm tiêu đề để chọn tháng, năm. Lịch âm tính theo múi giờ +7.
- **Tiện ích:** đổi ngày âm ↔ dương.
- **Cài đặt:** giao diện Sáng / Tối / Theo hệ thống (áp cả cho widget), thêm widget, **Cỡ ô ngày** 40–72dp (Android 12+).
- **Widget lịch tháng** 4x4; chạm một ngày thì lịch mở đúng ngày đó.
- **Ô ngày** 1x1 cỡ bằng icon app, có nhãn "Lịch âm" bên dưới như tên icon: tờ lịch nhỏ ghi thứ, ngày dương, ngày âm hôm nay; Chủ nhật và ngày nghỉ lễ
  số đỏ, mùng 1 và rằm ngày âm đỏ; sang ngày mới tự đổi. Chạm để mở lịch ở hôm nay. Ô ngày thay cho icon "Lịch âm"
  đổi theo ngày, vì launcher ColorOS không đưa được icon riêng của tiện ích ra màn hình chính. Ô to hay nhỏ hơn icon bên
  cạnh thì kéo **Cỡ ô ngày** (mặc định 56dp) tới khi bằng: ô trên màn hình chính đổi ngay.

Thêm widget: tab Cài đặt của Lịch âm → "Thêm lịch tháng 4x4" / "Thêm ô ngày 1x1", hoặc giữ ngón tay ở chỗ trống trên
màn hình chính → Tiện ích → Personal Extension → **Lịch âm** (lịch tháng) hoặc **Lịch âm hôm nay** (ô ngày).

## Khoanh tìm

Cách dùng: giữ ngón tay trên vùng kích hoạt khoảng 4 giây (máy rung nhẹ) hoặc bấm ô **Khoanh tìm** trong Cài đặt nhanh →
bấm **Bắt đầu** trên hộp thoại chụp của Android (Android 14 trở lên hỏi mỗi lần) → ảnh màn hình hiện lên, khoanh quanh
thứ cần tìm → chọn **Google Lens**, **Gemini** hoặc **Chia sẻ…** (khoanh nét mới là thay nét cũ). Không khoanh mà bấm thì gửi cả màn hình.

- **Gemini:** ảnh gửi thẳng tới Gemini (app Gemini, hoặc Gemini trong app Google). Máy không có chỗ nào nhận ảnh cho
  Gemini thì app chép ảnh vào bộ nhớ tạm rồi mở Gemini: giữ ô nhập, chọn **Dán**. Thẻ "Nơi tìm" ở màn Khoanh tìm cho
  biết Lens, Gemini đang ở trạng thái nào.

- **Cài lần đầu:** mở tiện ích Khoanh tìm → bật **Vùng kích hoạt** → cho phép "Hiển thị trên ứng dụng khác" và thông báo
  (Android bắt buộc thông báo thường trực "Khoanh tìm đang sẵn sàng" để giữ vùng).
- **Bấm Bắt đầu mà không chụp được:** app báo "Android không cho chụp màn hình: <lý do>". Gửi nguyên câu đó (hoặc thẻ
  Lỗi gần nhất nếu app bị đóng) cho người sửa.
- **Đặt thanh:** màn Khoanh tìm → hình **Thanh dài** hoặc **Chữ nhật**, ô **Cách trái**, **Cách trên**, **Rộng**, **Cao** (dp, gốc toạ độ ở góc trên trái màn
  hình; gõ số rồi bấm Xong). Rộng, cao 12–600dp; đổi cỡ giữ nguyên góc trên trái. **Xoay thành dọc/ngang** đổi rộng và cao.
  **Căn giữa** dời thanh ra giữa theo chiều ngang (cách trái bằng cách phải). Lúc giữ, phần sáng chạy từ trái sang phải.
  **Kéo thả trên màn hình**: kéo thanh để dời, kéo nút tròn ở góc để đổi cỡ, **Xoay**, **Lưu**. Độ hiện 0–100%, giữ 1–6
  giây. Mặc định thanh mờ 15% 20×120dp sát mép phải ở 35% chiều cao, giữ 4 giây.
- **Chạm xuyên qua thanh:** chạm nhanh vào thanh thì thanh biến mất 3 giây, chạm lại là tới app bên dưới (cú chạm
  đầu bị thanh nhận: Android không cho thanh nổi chuyển cú chạm sang app khác). Thanh sát mép trên (chồng lên thanh
  trạng thái) có thể không nhận chạm, trừ khi app đang toàn màn hình. Không được thì dời thanh xuống dưới.
- **Ô Cài đặt nhanh:** nút "Thêm ô Khoanh tìm vào Cài đặt nhanh", hoặc kéo bảng Cài đặt nhanh xuống → sửa → kéo ô vào.
- **Riêng tư:** chụp một khung hình rồi dừng chụp ngay; ảnh chỉ nằm trong bộ nhớ tạm của app, chỉ gửi tới app bạn chọn.
  App ngân hàng, video có bản quyền chặn chụp (ảnh đen) thì app báo lỗi.
- **ColorOS:** vùng tự biến mất → cho Personal Extension chạy nền và tự khởi động. Giữ đủ thời gian mà không hiện hộp
  thoại chụp → bật "Hiện cửa sổ bật lên khi chạy nền" (nút "Mở cài đặt app"). Vùng ở mép làm khó vuốt Quay lại → dời
  vùng lên cao hoặc thu hẹp.

## Chỉ đường lên đồng hồ (tab Chỉ đường của Chặng đổi pin)

Cách dùng: bấm **Dẫn đường** ở tab Lập chặng, hoặc bắt đầu dẫn đường trong Google Maps như bình thường. App đọc thông báo dẫn đường của Maps (thông báo thường
trực mà app đồng hồ bỏ qua) và phát lại thành thông báo thường thật gọn: tiêu đề (dòng chữ to) là khoảng cách và
hành động (**200 m rẽ trái**), dòng nhỏ bên dưới là câu đầy đủ của Maps (tên đường, lối ra vòng xuyến). Đồng hồ nhận được qua app đồng hồ như mọi thông báo khác. Trên đồng hồ chỉ có chữ, không có bản đồ: bản đồ cần
app chạy trên đồng hồ, mà Huawei Band không có AppGallery để cài app.

- **Từ bản gộp vào Chặng đổi pin:** Chỉ đường không còn là tiện ích riêng. Quyền đọc thông báo cũ không dùng được nữa:
  mở tab Chỉ đường → **Cho phép đọc thông báo** một lần; mốc báo và ngưỡng tốc độ trở về mặc định.
- **Cài lần đầu:** mở Chặng đổi pin → tab **Chỉ đường** → **Cho phép đọc thông báo** (app chỉ xét thông báo của Google Maps, bỏ qua app khác,
  không lưu nội dung). Nút cho phép bị mờ vì app cài từ tệp APK: Cài đặt app → ⋮ → **Cho phép cài đặt bị hạn chế**.
  Cho phép thông báo. Trong Huawei Health → Thông báo → bật **Personal Extension**.
- **Khi nào báo:** luôn báo khi có chỉ dẫn mới; báo thêm khi còn 1 km / 500 m / 200 m / 50 m (chọn được, mặc định
  500 m, 200 m, 50 m). Maps cập nhật mỗi giây nhưng chỉ những lúc này đồng hồ mới rung.
- **Hành động trên tiêu đề:** rẽ trái, rẽ phải, chếch trái, chếch phải, đi thẳng, quay đầu, vòng xuyến, tới nơi (đoán
  từ câu của Maps, tiếng Việt hoặc tiếng Anh). Không đoán được thì tiêu đề là câu của Maps.
- **Thử cho đồng hồ:** bấm, về màn hình chính rồi khoá máy: sau 8 giây đồng hồ nhận chỉ dẫn mẫu "200 m rẽ trái". Không
  tới thì bật tiếng cho kênh **Chỉ dẫn rẽ**
  (kênh mặc định không kêu, không rung trên điện thoại vì Maps đã đọc chỉ dẫn).
- **Cảnh báo quá tốc độ:** chọn ngưỡng (40–120 km/h, mặc định tắt) rồi cho vị trí "Luôn cho phép"; đang dẫn đường mà
  đi nhanh hơn ngưỡng khoảng 3 giây thì đồng hồ rung "Quá tốc độ: 62 km/h".
- **Chỉ dẫn gần nhất:** tab Chỉ đường hiện chữ Maps vừa gửi và chữ đã chuyển, để kiểm khi đồng hồ hiện sai.
- **Lưu ý:** app đồng hồ thường chỉ chuyển khi điện thoại khoá màn hình. Tắt chuyển chỉ dẫn hay tắt tiện ích thì app
  thôi đọc thông báo.

## Chặng đổi pin

Cách dùng trước một chuyến xa bằng xe máy điện:

1. **Điểm đi, điểm đến** xếp chồng như app bản đồ: bấm **Dùng vị trí hiện tại**, hoặc gõ tên nơi: ngừng gõ 1 giây là
   danh sách tự hiện (tối đa 5 nơi ở Việt Nam), chọn một nơi. Có thể gõ thẳng toạ độ "21.0245, 105.8412" rồi bấm
   **Tìm**. Nút **⇅** đảo hai điểm cho chuyến về.
2. **Pin hiện tại:** kéo thanh trượt. Dòng dưới là **tầm đi khi pin đầy** (mặc định 70 km; đặt theo xe của bạn) và
   **đổi khi còn** (mặc định 20 %): bấm **Sửa** để đổi, app nhớ cho lần sau.
3. **Lập chặng:** app tìm đường xe máy ngắn nhất (không đi cao tốc), chia chặng rồi cuộn tới **lộ trình dọc**: điểm
   đi → các chặng (thanh pin, số km, pin đầu → cuối chặng) → các lần đổi ⚡ ("đổi trước km X", tên xã/phường gần đó,
   khoảng nên tìm tủ, nút **Dẫn đường**, **Bản đồ** và **E-Scooter**) → điểm đến kèm % pin ước còn và nút
   **Dẫn đường tới điểm đến**.
4. **Dẫn đường:** mở Google Maps dẫn đường kiểu xe hai bánh; chỉ dẫn rẽ tự lên đồng hồ nếu tab Chỉ đường đã bật.

- **Cách tính:** lần đổi đầu ở km = tầm × (pin hiện tại − ngưỡng) %; đổi xong coi như pin đầy, mỗi chặng sau dài
  tầm × (100 − ngưỡng) %. Ví dụ tầm 70 km, ngưỡng 20 %, pin 80 %, chuyến 150 km: đổi trước km 42 và km 98, tới nơi còn
  khoảng 26 %. Chở nặng, lên dốc thì tầm đi ngắn hơn: giảm tầm đi hoặc tăng ngưỡng.
- **App không biết tủ nào còn pin:** VinFast/V-Green không công bố dữ liệu tủ. Khi sắp tới khoảng cần đổi, mở
  E-Scooter xem tủ còn pin quanh đó.
- **Chuyến gần nhất** được lưu trên máy, mất mạng giữa đường vẫn xem lại được.
- **Dữ liệu và máy chủ:** bản đồ OpenStreetMap; tìm đường bằng Valhalla trên máy chủ miễn phí của FOSSGIS, tìm nơi
  bằng Photon của komoot (máy chủ làm cho tìm khi đang gõ), tên nơi gần điểm đổi bằng Nominatim. App gửi chữ bạn gõ để
  tìm, toạ độ điểm đi, điểm đến và các điểm đổi tới các máy chủ này, không gửi gì khác. Máy chủ miễn phí có lúc bận: thử lại sau ít phút. Thấy bản đồ sai → **Báo lỗi bản đồ**.

## Giờ thông báo (Gmail Assistant)

- Một hay nhiều khung giờ, dùng chung cho mọi ngày (tab Thiết lập). Mặc định 06:30–22:00.
- Trong khung: mục tiêu kiểm mỗi 1 hoặc 2 phút (chọn trong app; mặc định 1 phút). Cách chạy nền mặc định **Ưu tiên thông báo chính xác**; ở cách chạy này, bật màn hình (lần kiểm cuối đã ≥ 30 giây) hoặc có mạng lại sau lần kiểm lỗi mạng thì app kiểm ngay, chu kỳ tính lại từ lần đó.
- Mọi tài khoản được kiểm cùng lúc (Chat đọc tối đa 5 phòng cùng lúc): tài khoản mạng chậm không làm trễ tài khoản khác.
- Lỡ vuốt app khỏi đa nhiệm: dịch vụ nền tự chạy lại sau khoảng 5 giây; bị hệ thống giết vì lý do khác thì chậm nhất 90 giây. Máy coi vuốt là Buộc dừng thì chỉ chạy lại khi mở app, nên khoá thẻ app trong đa nhiệm.
- Ngoài khung: không kiểm, không báo. Đầu khung kế tiếp app kiểm ngay và báo gộp thư chưa đọc, chỉ kêu một lần.

Đây là mục tiêu. Android/ColorOS quyết định giờ chạy thật; PoC đo xem thực tế giãn tới đâu.

Chống sót thư khi chạy nền:
- Thông báo (hoặc kênh **Thư mới** / **Tin Chat mới**) đang tắt thì app chưa xét thư và giữ mốc; cho phép lại là lần kiểm sau báo đủ.
- Mỗi lần kiểm báo riêng 20 thư mới nhất mỗi tài khoản; nhiều hơn thì thêm một thông báo "Còn n thư mới khác".
- App quá lâu không kiểm được (Google không còn giữ mốc): thông báo "Có thể đã bỏ lỡ thư", không báo dồn thư cũ.
- Google giới hạn tần suất hoặc lỗi máy chủ: giãn lần tự kiểm 2, 4, 8, 16, tối đa 30 phút; Kiểm ngay vẫn chạy.
- Trong giờ thông báo quá 30 phút không kiểm được: thông báo "Lâu chưa kiểm được thư", widget và tab Tổng quan cảnh báo.
- Bị Buộc dừng rồi mở lại app: app tự đặt lại lịch kiểm sau vài giây.

## Build (cho người sửa code)

GitHub Actions (`.github/workflows/android.yml`): Java 17, Gradle 8.11.1.

| Việc | Lệnh (gốc repo) |
|---|---|
| Unit test (mọi module) | `gradle --no-daemon testReleaseUnitTest` |
| Build APK | `gradle --no-daemon assembleRelease` (cần biến môi trường `ANDROID_KEYSTORE_FILE`, `ANDROID_KEYSTORE_PASSWORD`; không có thì ký khoá debug) |

Khi sửa workflow hoặc README: giữ hai dòng chú thích ẩn BUILD:START / BUILD:END bao quanh mục Bản mới nhất, CI dựa vào đó để ghi bản mới nhất.

Bẫy giao diện (Compose, Kotlin 2.x bật strong skipping):
- Mỗi tab đọc `a.tick.intValue` rồi tính **mọi** giá trị lấy từ Prefs hay hệ thống thành biến cục bộ, **trước** các lambda nội dung (`SectionCard { … }`).
- Lambda chỉ bắt `MainActivity` được ghi nhớ và bị bỏ qua khi vẽ lại, nên đọc Prefs bên trong nó sẽ hiện dữ liệu cũ.

## Mã nguồn chính

Mỗi tiện ích là một module, chỉ phụ thuộc `core`; không tiện ích nào phụ thuộc tiện ích khác.

| Module | Thư mục | Việc |
|---|---|---|
| `:app` | `app/` | App chủ: `PexApp.kt` (khởi động tiện ích đang bật), `PluginRegistry.kt` (danh sách tiện ích, bật/tắt), `MainActivity.kt` + `ui/PexScreen.kt` (tab Tiện ích, Cài đặt), `update/` (cập nhật trong app), `CrashLog.kt` (lỗi gần nhất) |
| `:core:api` | `core/api/` | Hợp đồng tiện ích `Plugin.kt`, trạng thái bật/tắt `PluginSwitch.kt` |
| `:core:ui` | `core/ui/` | Theme Material You và khung giao diện Compose dùng chung |
| `:plugins:gmail` | `plugins/gmail/` | Tiện ích Gmail Assistant (bảng dưới) |
| `:plugins:lunarcalendar` | `plugins/lunarcalendar/` | Tiện ích Lịch âm: `LunarCalendar.kt` (thuật toán Hồ Ngọc Đức, múi giờ +7, can chi, tiết khí), `Holidays.kt`, `MonthGrid.kt` + `DayText.kt`, `MainActivity.kt` (View dựng trong code), `MonthWidgetProvider.kt` (lịch tháng, báo thức nửa đêm), `DayWidgetProvider.kt` (ô ngày 1x1), `AppTheme.kt` (sáng/tối) |
| `:plugins:circlesearch` | `plugins/circlesearch/` | Tiện ích Khoanh tìm: `TriggerZoneService.kt` (vùng kích hoạt nổi), `ZoneGeometry.kt` (vị trí, cỡ, toạ độ của thanh), `EditZoneActivity.kt` (màn kéo thả), `ConsentActivity.kt` + `CaptureService.kt` (xin quyền, chụp một khung hình), `SelectActivity.kt` + `CropMath.kt` (khoanh, khung bao), `ShareTargets.kt` (gửi Lens/Gemini qua FileProvider), `CaptureTileService.kt` (ô Cài đặt nhanh), `MainActivity.kt` (màn cài đặt Compose) |
| `:plugins:swapplan` | `plugins/swapplan/` | Tiện ích Chặng đổi pin: `SwapPlanner.kt` (chia chặng, kiểm thông số), `RouteLine.kt` (giải mã tuyến, điểm theo km), `OsmJson.kt` (truy vấn, đọc kết quả Photon/Nominatim/Valhalla, khi nào tự tìm), `OsmClient.kt` (gọi máy chủ; Nominatim, Valhalla ≤ 1 truy vấn/giây), `CurrentLocation.kt`, `Trip.kt` + `SwapSettings.kt` (chuyến gần nhất), `MainActivity.kt` (trạng thái, việc của màn, tự tìm sau 1 giây, dẫn đường), `SwapScreen.kt` (giao diện Compose: hai tab, nhập, lộ trình dọc). Gói `nav/` là tab Chỉ đường: `NavListenerService.kt` (đọc thông báo Google Maps), `NavParser.kt` (tách khoảng cách, chỉ dẫn, hành động ngắn), `RelayRules.kt` (khi nào báo), `RelayNotify.kt` (thông báo cho đồng hồ), `SpeedRules.kt` + `SpeedWatch.kt` (cảnh báo tốc độ), `NavTab.kt` (tab cài đặt Compose) |

Thêm tiện ích: tạo module `plugins/<tên>/` (tài nguyên đặt tiền tố riêng), thêm vào `settings.gradle.kts`, cài đặt
`Plugin`, thêm một dòng vào `PluginRegistry`.

Tiện ích Gmail Assistant (`plugins/gmail/src/main/java/com/personalextension/gmail/`):

| File | Việc |
|---|---|
| `GmailPlugin.kt` | Nối vào app chủ: khởi động, bật/tắt tiện ích |
| `NotifySchedule.kt` | Giờ thông báo, lần kiểm kế tiếp |
| `AlarmScheduler.kt`, `CheckReceiver.kt` | Chuỗi báo thức chính xác (chế độ A) |
| `DayService.kt` | Dịch vụ nền trong giờ thông báo (chế độ B) |
| `RecoveryReceiver.kt`, `WatchdogWorker.kt` | Đặt lại lịch sau khởi động lại, cập nhật, chuỗi đứt; báo khi lâu không kiểm được |
| `SyncRules.kt` | Quy tắc chống sót thư: giới hạn mỗi lần, giãn lần thử, lâu không kiểm được, bị Buộc dừng |
| `CheckRunner.kt` | Một lần kiểm mọi tài khoản, ghi nhật ký |
| `GoogleAuth.kt`, `GmailApi.kt` | Quyền đọc Gmail qua Google Play services, gọi Gmail REST API |
| `ChatApi.kt`, `ChatFilter.kt` | Đọc Google Chat (tài khoản Workspace), lọc tin theo cài đặt thông báo từng phòng |
| `MailFilter.kt`, `SeenIds.kt`, `Notifier.kt`, `MailText.kt` | Lọc thư, chống báo trùng, phát thông báo (tên người gửi, đoạn trích, gom theo tài khoản) |
| `RunLog.kt`, `DeviceState.kt` | Nhật ký đo (xuất CSV, giữ 7 ngày) |
| `RunSummary.kt` | Tóm tắt lần kiểm gần nhất và lời hiển thị cho mã kết quả |
| `StatusWidget.kt` | Tiện ích màn hình chính |
| `AuthError.kt` | Giải thích lỗi thêm tài khoản |
| `MainActivity.kt`, `ui/` | Màn hình 3 tab (`ui/*Tab.kt`); Activity giữ trạng thái và hành động |
