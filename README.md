# 🏨 Homestay Pro — Hệ Thống Quản Lý Homestay / Khách Sạn Thông Minh

Đồ án môn học **Lập trình J2EE** xây dựng hệ thống quản lý Homestay / Khách sạn toàn diện bằng **Java 17/21 & Spring Boot 4.1.1** theo kiến trúc **Modular Monolith (Server-Side Rendering với Thymeleaf kết hợp lai REST API & Realtime SSE)**.

Hệ thống hỗ trợ đầy đủ quy trình vận hành thực tế: phân quyền 3 vai trò (**RBAC**), **đặt phòng đa kênh & chính sách đặt cọc 5% tự động qua QR SePay (MB Bank)**, **đặt phòng hộ khách bỏ qua bước duyệt cho Lễ tân/Quản trị**, **hủy mất cọc & khấu trừ cọc tự động khi thanh toán cuối kỳ**, **thống kê dữ liệu thực tế theo tháng (Chart.js)** liên kết trực tiếp với **7 mẫu báo cáo PDF JasperReports tiếng Việt**, **Trợ lý AI tư vấn phòng (Google Gemini RAG)** và **gửi Email HTML bất đồng bộ**.

- 🌐 **Bản triển khai Live (Render Cloud):** https://homestay-management-fip4.onrender.com
- 🗄️ **Cơ sở dữ liệu Production:** Aiven Cloud MySQL 8.4 (TLS `sslMode=REQUIRED`, Flyway Migration)
- 🧪 **Kiểm thử tự động:** `36/36` test cases PASS (JUnit 5 + Mockito + Spring MockMvc)

---

## 📑 Mục Lục

1. [Kiến Trúc Hệ Thống (Mô Hình 3 Hộp Đen)](#-1-kiến-trúc-hệ-thống-mô-hình-3-hộp-đen)
2. [Công Nghệ Sử Dụng](#-2-công-nghệ-sử-dụng)
3. [Tính Năng Nổi Bật & Quy Trình Nghiệp Vụ](#-3-tính-năng-nổi-bật--quy-trình-nghiệp-vụ)
4. [Phân Quyền 3 Vai Trò (RBAC)](#-4-phân-quyền-3-vai-trò-rbac)
5. [Cấu Trúc Thư Mục Dự Án](#-5-cấu-trúc-thư-mục-dự-án)
6. [Tài Khoản Mặc Định Để Kiểm Thử](#-6-tài-khoản-mặc-định-để-kiểm-thử)
7. [Hướng Dẫn Cài Đặt & Chạy Dự Án](#-7-hướng-dẫn-cài-đặt--chạy-dự-án)
8. [Danh Sách API Chính](#-8-danh-sách-api-chính)
9. [Chạy Kiểm Thử Tự Động](#-9-chạy-kiểm-thử-tự-động)

---

## 🏗️ 1. Kiến Trúc Hệ Thống (Mô Hình 3 Hộp Đen)

Ứng dụng chạy **1 tiến trình JVM duy nhất** trên server (Embedded Tomcat 11 + Spring Boot 4.1.1 — gộp Thymeleaf SSR, REST API, SSE Realtime và Business Logic), kết nối trực tiếp đến **Cloud/Database** và các **Dịch vụ Bên thứ 3 (Third-Party)** qua các giao thức bảo mật chuẩn:

```mermaid
flowchart LR
    CLIENT["NGƯỜI DÙNG (CLIENT)<br/>ADMIN • STAFF • CUSTOMER<br/>Web & Mobile Browser"]

    subgraph B1["HỘP ĐEN 1: CLOUD & DATABASE"]
        direction TB
        CLOUD["Render Cloud + GitHub CI/CD<br/>Docker Multi-stage (JDK 21 → JRE 21 + fontconfig)"]
        DB[("Aiven Cloud MySQL 8.4<br/>8 bảng quan hệ • TLS sslMode=REQUIRED<br/>Flyway V1__init_schema.sql")]
    end

    subgraph B2["HỘP ĐEN 2: APPLICATION COMPONENTS"]
        direction TB
        APP["Spring Boot 4.1.1 (Modular Monolith)<br/>• Security 7, BCrypt, CSRF, RBAC, OAuth2<br/>• Thymeleaf SSR, Bootstrap 5.3, Confirm Modal<br/>• REST API DTO, SSE Realtime, Chart.js 4.4<br/>• Booking/Cọc 5%, Invoice, JasperReports (7 PDF)<br/>• JPA/Hibernate 7, HikariCP, Scheduler, Async Mail"]
    end

    subgraph B3["HỘP ĐEN 3: THIRD-PARTY SERVICES"]
        direction TB
        SEPAY["SePay & MB Bank VietQR<br/>Cọc 5% (COC) & Thanh toán cuối kỳ"]
        GEMINI["Google Gemini AI API<br/>Chatbot RAG đọc dữ liệu DB thật"]
        OAUTH["Google OAuth 2.0 / OIDC<br/>Đăng nhập Google 1 chạm"]
        MAIL["Google Apps Script Relay (HTTPS 443)<br/>& Gmail SMTP 587 dự phòng"]
        CDN["CDN Assets<br/>Bootstrap 5.3 • Icons • Chart.js"]
    end

    CLIENT <-->|"HTTPS (HTML SSR + CSRF + Fetch AJAX)"| B2
    B2 -.->|"SSE 1 chiều (/api/realtime/stream)"| CLIENT
    CLIENT -.->|"HTTPS Static & Ảnh VietQR"| B3

    CLOUD -->|"Docker Build & Host"| B2
    B2 <-->|"JDBC / TCP (SQL) • TLS Port 16229"| DB

    B2 <-->|"HTTPS Webhook (Apikey) & GET Poll"| SEPAY
    B2 <-->|"HTTPS REST JSON (RAG + API Key)"| GEMINI
    B2 <-->|"HTTPS OAuth 2.0 Auth Code Flow"| OAUTH
    B2 -->|"HTTPS 443 Relay / SMTP 587 (@Async)"| MAIL
```

---

## 🛠️ 2. Công Nghệ Sử Dụng

| Nhóm Component | Công nghệ / Thư viện | Vai trò trong hệ thống |
| :--- | :--- | :--- |
| **Nền tảng & Runtime** | Java 17/21, Spring Boot 4.1.1, Embedded Tomcat 11, Maven, Lombok | Khung ứng dụng Modular Monolith, IoC/DI, build đóng gói JAR |
| **Bảo mật & Phân quyền** | Spring Security 7, BCrypt, CSRF Token, `@PreAuthorize`, OAuth2 Client | Phân quyền RBAC 3 vai trò, đăng nhập Google thật, chống IDOR/XSS |
| **Giao diện Web (UI)** | Thymeleaf SSR, Bootstrap 5.3, Bootstrap Icons, Vanilla JS | Giao diện đa vai trò, hộp thoại Confirm Modal hiện đại, AJAX không tải lại trang |
| **REST API & Validation** | Spring MVC `@RestController`, Jackson DTO, Jakarta Validation | API JSON phẳng chống lỗi LAZY, kiểm định Regex SĐT/CCCD/mật khẩu |
| **Realtime & Tự động hóa** | Server-Sent Events (`SseEmitter`), `@Scheduled` (60s), `@Async` | Chuông/Toast realtime không F5, tự động trả phòng quá hạn đã thanh toán, gửi mail nền |
| **Thống kê & Báo cáo PDF** | Chart.js 4.4, JasperReports 6.20.6, Java2D Watermark, Font **Roboto** | Thống kê dữ liệu thực tế theo tháng có lọc số liệu & xuất 7 mẫu PDF tiếng Việt |
| **Truy cập Dữ liệu & DB** | Spring Data JPA, Hibernate 7, HikariCP, MySQL 8.4, Flyway SQL | Quản lý 8 bảng quan hệ chuẩn ACID, quản lý phiên bản schema `V1__init_schema.sql` |
| **Thanh toán & AI** | SePay VietQR (MB Bank), Google Gemini AI (`gemini-3.5-flash-lite`) | Đối soát tự động cọc 5% & thanh toán cuối kỳ; Chatbot AI RAG đọc DB thật |
| **Email & Triển khai** | Google Apps Script Relay (HTTPS 443), Spring Mail SMTP, Docker, Render Cloud | Gửi email HTML vượt chặn cổng 587 của Render Free; CI/CD tự động từ GitHub |
| **Kiểm thử tự động** | JUnit 5, Mockito, Spring `MockMvc` | 36 test cases kiểm thử nghiệp vụ, bảo mật RBAC, PDF tiếng Việt và tích hợp |

---

## 🔄 3. Tính Năng Nổi Bật & Quy Trình Nghiệp Vụ

### Điểm nhấn nghiệp vụ chính
1. **Chính sách đặt cọc 5% giá trị phòng ban đầu (Áp dụng cho mọi kênh đặt):**
   - **Khách tự đặt trên Website (`WEBSITE`):** Tự động hóa 100% việc đặt cọc 5% bằng mã QR **SePay VietQR** (`COC<id>`) ngay trên giao diện khách hàng kèm cơ chế tự kiểm tra thanh toán (auto-polling 3 giây + SePay Webhook). Admin/Staff không can thiệp xác nhận cọc thủ công với đơn Website.
   - **Admin / Staff đặt phòng hộ khách (`HOTLINE`, `OTA`, `SOCIAL`, `WALK_IN`):** Không cần qua bước chờ duyệt `PENDING`, đơn chuyển thẳng sang trạng thái **`BOOKED` (Chờ Check-in)** và cho phép ghi nhận tình trạng đã thu cọc 5% ngay lúc tạo đơn.
   - **Quy định hủy phòng & khấu trừ cọc:** Nếu khách hủy đơn sau khi đã đặt cọc 5%, hệ thống tự động ghi nhận **mất cọc (`depositForfeited = true`)**. Nếu khách lưu trú bình thường, lúc thanh toán cuối kỳ hệ thống tự khấu trừ đúng 5% đã cọc — khách chỉ thanh toán **phần còn lại (95% tiền phòng + dịch vụ phát sinh − voucher đền bù)**.
2. **Duyệt đơn & Đền bù Voucher tự động:**
   - Khi Admin/Staff từ chối đơn `PENDING` của khách, có thể chọn tặng **mã giảm giá đền bù 5% hoặc 10%** (`DENBU5-...` / `DENBU10-...`). Khách nhận thông báo realtime + email HTML và áp dụng được ở lần đặt sau.
3. **Thống kê thực tế theo tháng (`/reports/analytics`) đồng bộ JasperReports PDF:**
   - Admin xem dữ liệu thực tế theo từng tháng (doanh thu, số đơn, tỷ lệ lấp đầy, doanh thu theo kênh đặt, bảng đơn hàng/hóa đơn), hỗ trợ **lọc trực tiếp theo số liệu** (`minTotal`, `maxTotal`, `minNights`, `sortBy`).
   - Nút xuất **PDF JasperReports** giữ nguyên đúng bộ lọc đang xem và xuất 7 mẫu báo cáo chuẩn tiếng Việt Unicode (font **Roboto**): *Doanh thu theo tháng, Danh sách đặt phòng, Hóa đơn chi tiết (có dấu đỏ `ĐÃ THANH TOÁN` & dòng khấu trừ cọc 5%), Tỷ lệ lấp đầy phòng, Danh mục phòng, Loại phòng, Dịch vụ*.
4. **Trải nghiệm người dùng hoàn thiện:**
   - Toàn bộ thao tác xác nhận quan trọng dùng hộp thoại **Custom Bootstrap Confirm Modal** (`#globalConfirmModal`) thay thế hoàn toàn popup `confirm()` mặc định của trình duyệt.
   - Giao diện Khách hàng có **Footer liên hệ** đầy đủ (Facebook, Instagram, Telegram, WhatsApp và Hotline `0909000999`).
   - **Trợ lý AI Chatbot** nổi góc màn hình trả lời theo dữ liệu phòng trống, giá phòng, dịch vụ thật trong Database.

### Sơ đồ luồng đặt phòng & thanh toán

```mermaid
flowchart TD
    A["Khách hàng tự đặt qua Website<br/>(Kênh: WEBSITE)"] --> B["Trạng thái: PENDING<br/>Hiện QR SePay đặt cọc 5% tự động (COC&lt;id&gt;)"]
    A2["Admin / Staff đặt hộ khách<br/>(Hotline / OTA / MXH / Walk-in)"] --> F["Chuyển thẳng BOOKED<br/>(Chờ Check-in — Bỏ qua bước duyệt)"]

    B -->|Phòng gặp sự cố| D["Admin/Staff TỪ CHỐI (REJECTED)<br/>+ Tặng Voucher đền bù 5%–10% + Email"]
    B -->|Admin/Staff duyệt đơn| F

    F -->|Khách hủy sau khi đã cọc| X["Trạng thái: CANCELLED<br/>Ghi nhận mất 5% tiền cọc (depositForfeited)"]
    F -->|Khách đến nhận phòng| G["Admin/Staff bấm Xác nhận Check-in<br/>(CHECKED_IN — Mở khóa thêm dịch vụ & Thanh toán)"]

    G --> H["Thêm dịch vụ phát sinh trong thời gian ở<br/>Tính phần còn lại = Tiền phòng + Dịch vụ − Voucher − Cọc 5%"]
    H -->|QR SePay MB Bank| I["Quét VietQR (HOMESTAY&lt;id&gt;)<br/>Webhook / Polling tự xác nhận"]
    H -->|Tiền mặt tại quầy| J["Admin/Staff xác nhận thu tiền mặt"]

    I --> K["Trạng thái: PAID — Lưu Hóa đơn & Xuất PDF dấu ĐÃ THANH TOÁN"]
    J --> K
    K --> L["Hết hạn ngày Check-out<br/>RoomStatusScheduler tự chuyển CHECKED_OUT & Phòng về AVAILABLE"]
```

---

## 🔐 4. Phân Quyền 3 Vai Trò (RBAC)

| Chức năng | Quản trị viên (`ADMIN`) | Nhân viên Lễ tân (`STAFF`) | Khách hàng (`CUSTOMER`) |
| :--- | :---: | :---: | :---: |
| Dashboard tổng quan & Doanh thu | Toàn quyền (Có doanh thu) | Xem tình trạng phòng | Xem trang chủ & phòng trống |
| Quản lý Phòng, Loại phòng, Dịch vụ | Thêm / Sửa / Xóa | Thêm / Sửa / Xóa | Xem danh sách & giá niêm yết |
| Bảo mật thông tin khách đang lưu trú | Xem đầy đủ | Xem đầy đủ | **Ẩn tuyệt đối tên khách đang ở** |
| Đặt phòng (`/bookings/new`) | Đặt hộ khách → thẳng `BOOKED` | Đặt hộ khách → thẳng `BOOKED` | Tự đặt bằng hồ sơ cá nhân |
| Cọc 5% qua QR SePay cho đơn Website | Chỉ xem trạng thái (không duyệt tay) | Chỉ xem trạng thái (không duyệt tay) | Tự quét QR SePay tự động 100% |
| Duyệt / Từ chối đơn, Check-in, Thu tiền mặt | ✅ Có | ✅ Có | ❌ Không |
| Báo cáo thống kê tháng (`/reports/analytics`) & 7 PDF | ✅ Toàn quyền | ❌ Khóa (403) | ❌ Khóa (403) |
| Quản lý Tài khoản hệ thống (`/users`) | ✅ Toàn quyền | ❌ Khóa (403) | ❌ Khóa (403) |

---

## 📂 5. Cấu Trúc Thư Mục Dự Án

```text
homestay-management/
├── .env.example                                  # File biến môi trường mẫu cho Docker / Render Cloud
├── Dockerfile                                    # Multi-stage build (Maven JDK 21 → JRE 21 + fontconfig)
├── pom.xml                                       # Khai báo Maven & dependencies (Spring Boot 4.1.1, JasperReports...)
├── database/
│   ├── schema.sql                                # Script SQL tạo 8 bảng thủ công (nếu cần import MySQL)
│   └── data.sql                                  # Dữ liệu mẫu ban đầu
└── src/
    ├── main/
    │   ├── java/com/homestay/homestay/
    │   │   ├── config/                           # SecurityConfig, DataInitializer, WebConfig
    │   │   ├── controller/                       # MVC Controllers (Booking, Room, Report, Invoice, User...)
    │   │   │   └── api/                          # REST API Controllers (AiChat, Payment/SePay, Booking, Room...)
    │   │   ├── dto/                              # DTO phẳng, Report Items, SePay Webhook Payload, AI Chat DTO
    │   │   ├── entity/                           # 8 JPA Entities (User, Customer, RoomType, Room, Booking, ...)
    │   │   ├── exception/                        # GlobalExceptionHandler (HTML) & ApiExceptionHandler (JSON)
    │   │   ├── repository/                       # Spring Data JPA Repositories
    │   │   ├── security/                         # CustomUserDetailsService, CustomOAuth2UserService
    │   │   └── service/                          # BookingService, InvoiceService, SepayPaymentService,
    │   │                                         # AnalyticsReportService, ReportService, AiChatService,
    │   │                                         # EmailService, RealtimeEventService, RoomStatusScheduler
    │   └── resources/
    │       ├── application.properties            # Cấu hình mặc định (import optional application-local.properties)
    │       ├── application-prod.properties       # Cấu hình Production (ddl-auto=validate + Flyway)
    │       ├── application-local.properties.example  # Mẫu cấu hình cục bộ đầy đủ chú thích
    │       ├── db/migration/V1__init_schema.sql  # Flyway SQL Migration chuẩn 8 bảng
    │       ├── fonts/                            # Font Roboto Unicode cho báo cáo PDF tiếng Việt
    │       ├── reports/                          # 7 mẫu thiết kế JasperReports (.jrxml)
    │       ├── static/                           # CSS, JS, hình ảnh tĩnh
    │       └── templates/                        # Giao diện Thymeleaf SSR (fragments/layout.html, bookings, reports...)
    └── test/java/com/homestay/homestay/          # 6 bộ kiểm thử tự động (36 test cases)
```

---

## 👤 6. Tài Khoản Mặc Định Để Kiểm Thử

Khi ứng dụng khởi chạy lần đầu trên database trống, `DataInitializer` sẽ tự động tạo sẵn các tài khoản, hạng phòng, 11 phòng (10 `AVAILABLE`, 1 `MAINTENANCE`), 4 dịch vụ và dữ liệu mẫu đa dạng:

| Vai trò | Tên đăng nhập | Mật khẩu | Mô tả |
| :--- | :--- | :--- | :--- |
| **Quản trị viên (`ADMIN`)** | `admin` | `admin123` | Toàn quyền quản trị, đặt hộ, xem thống kê tháng & xuất 7 mẫu PDF |
| **Nhân viên (`STAFF`)** | `staff` | `staff123` | Nghiệp vụ lễ tân, đặt hộ khách, duyệt đơn, check-in, thu tiền mặt |
| **Khách hàng (`CUSTOMER`)** | `customer` | `admin123` | Tài khoản khách hàng mặc định để đặt phòng & quét QR cọc/thanh toán |
| **Khách hàng mẫu (`CUSTOMER`)** | `test1` → `test10` | `Vothanh1*` | 10 tài khoản mẫu gắn sẵn lịch sử `PENDING`, `BOOKED`, `CHECKED_IN`, `PAID`, `CHECKED_OUT`, `REJECTED` (kèm voucher `DENBU10-T10A`) |

> Ngoài ra, khách hàng có thể **đăng ký tài khoản mới** tại `/register` hoặc **đăng nhập bằng Google** (khi đã cấu hình OAuth2).

---

## ⚙️ 7. Hướng Dẫn Cài Đặt & Chạy Dự Án

### Yêu cầu môi trường
- **JDK 17** trở lên (khuyến nghị **JDK 21**)
- **Maven 3.9+** (hoặc dùng trực tiếp `./mvnw` / `mvnw.cmd` có sẵn trong repo)
- **MySQL 8.x** (Local hoặc Aiven Cloud MySQL)
- *(Tùy chọn)* **Docker** nếu muốn chạy đóng gói container

---

### Cách 1: Chạy trực tiếp ở máy Local bằng Maven (Khuyến nghị)

1. **Clone dự án:**
   ```bash
   git clone https://github.com/kaiqwwp/homestay-management.git
   cd homestay-management
   ```

2. **Tạo cơ sở dữ liệu MySQL local:**
   ```sql
   CREATE DATABASE homestay_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
   ```
   *(Ứng dụng tự tạo bảng qua Hibernate/Flyway và tự nạp dữ liệu mẫu qua `DataInitializer`, hoặc bạn có thể import thủ công `database/schema.sql` và `database/data.sql`.)*

3. **Tạo file cấu hình cục bộ từ file mẫu:**
   - Copy file [`src/main/resources/application-local.properties.example`](src/main/resources/application-local.properties.example) thành `src/main/resources/application-local.properties`.
   - Mở `src/main/resources/application-local.properties` và điền thông tin kết nối MySQL của bạn (và các khóa tùy chọn như SePay, Gemini AI, Gmail/Apps Script, Google OAuth2 nếu muốn test các tính năng bên thứ 3).
   - **Lưu ý bảo mật:** File `application-local.properties` đã được liệt kê trong `.gitignore` nên không bị đẩy lên GitHub. Nếu bỏ trống khóa Gemini/Email/OAuth2, ứng dụng vẫn khởi chạy và hoạt động bình thường với chế độ fallback nội bộ.

4. **Khởi chạy ứng dụng:**
   ```bash
   # Dùng Maven cài sẵn trên máy
   mvn spring-boot:run

   # Hoặc dùng Maven Wrapper đi kèm repo (Windows)
   .\mvnw.cmd spring-boot:run
   ```

5. **Truy cập hệ thống:** Mở trình duyệt tại `http://localhost:8080`.

---

### Cách 2: Chạy bằng Docker

1. Copy file [`.env.example`](.env.example) thành `.env` và điền các biến môi trường thật của bạn.
2. Build image và chạy container:
   ```bash
   docker build -t homestay-pro .
   docker run -p 8080:8080 --env-file .env homestay-pro
   ```

---

### Cách 3: Triển khai Production (Render Cloud + Aiven Cloud MySQL)

1. Tạo **Web Service** trên Render, kết nối GitHub repository (nhánh `main`), chọn runtime **Docker**.
2. Cấu hình các biến môi trường theo danh sách trong file [`.env.example`](.env.example), đặc biệt bật:
   - `SPRING_PROFILES_ACTIVE=prod` (bật `ddl-auto=validate` và `spring.flyway.enabled=true`)
   - `SPRING_DATASOURCE_URL` kèm `sslMode=REQUIRED` trỏ về Aiven MySQL 8.4
   - `MAIL_WEBHOOK_URL` (Google Apps Script HTTPS 443 Relay để gửi email ổn định trên Render Free)
3. Trên SePay Dashboard, cấu hình Webhook URL trỏ về:
   `https://<ten-mien-render-cua-ban>/api/payment/sepay-webhook` kèm Header `Authorization: Apikey <SEPAY_API_KEY>`.

---

## 🔌 8. Danh Sách API Chính

| Endpoint | Phương thức | Mô tả |
| :--- | :---: | :--- |
| `/api/realtime/stream` | `GET` | Kênh **Server-Sent Events (SSE)** đẩy thông báo & cập nhật realtime |
| `/api/rooms` | `GET` | Danh sách phòng dạng DTO phẳng |
| `/api/bookings` | `GET` | Danh sách đơn đặt phòng dạng JSON |
| `/api/services` | `GET` | Danh sách dịch vụ phát sinh |
| `/api/invoices` | `GET` | Danh sách hóa đơn đã xuất |
| `/api/payment/sepay-webhook` | `POST` | Webhook nhận giao dịch biến động số dư từ SePay (tự động duyệt cọc 5% `COC<id>` & thanh toán cuối kỳ `HOMESTAY<id>`) |
| `/api/payment/vietqr/{bookingId}` | `GET` | Lấy dữ liệu mã VietQR & số tiền còn lại sau khấu trừ cọc 5% (`ADMIN`/`STAFF`) |
| `/api/payment/status/{bookingId}` | `GET` | Kiểm tra nhanh trạng thái cọc 5% & thanh toán cuối kỳ (tích hợp auto-polling SePay API) |
| `/api/ai/chat` | `POST` | Gửi câu hỏi tới Trợ lý ảo AI Gemini (RAG đọc dữ liệu thật từ MySQL) |
| `/reports/analytics` | `GET` | Trang xem báo cáo thống kê thực tế theo tháng có lọc số liệu (`ADMIN`) |
| `/reports/{revenue\|bookings\|occupancy\|rooms\|room-types\|services}.pdf` | `GET` | Xuất 6 báo cáo quản trị PDF bằng JasperReports (`ADMIN`) |
| `/reports/invoices/{id}.pdf` | `GET` | Xuất phiếu hóa đơn chi tiết PDF có khấu trừ cọc 5% & dấu đỏ `ĐÃ THANH TOÁN` |

---

## 🧪 9. Chạy Kiểm Thử Tự Động

Dự án đi kèm **36 kịch bản kiểm thử tự động** phủ các nhóm: bảo mật phân quyền RBAC/IDOR, logic đặt phòng & chống trùng lịch, tính toán hóa đơn/cọc 5%/voucher, tích hợp SePay & AI Chatbot, và kết xuất font tiếng Việt JasperReports:

```bash
mvn test
```

Danh sách 6 bộ test trong `src/test/java/com/homestay/homestay/`:
- `HomestayApplicationTests`
- `security/SecurityRbacAndFixesTest`
- `service/BookingAvailabilityTest`
- `service/InvoiceCalculationTest`
- `service/AiAndSepayIntegrationTest`
- `service/ReportPdfFontTest`
