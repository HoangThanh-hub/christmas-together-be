# Christmas Together – Backend (`christmas-together-be`)

Backend cho ứng dụng cộng đồng **Christmas Together**, xây dựng theo kiến trúc **Monolithic Spring Boot** với Layered Architecture.

---

## 1. Công nghệ sử dụng

- **Ngôn ngữ:** Java 21 (khóa qua Gradle Toolchain)
- **Build Tool:** Gradle 8.14.4 – Kotlin DSL (`build.gradle.kts`, kèm Gradle Wrapper)
- **Framework:** Spring Boot `4.2.0`
- **Modules:** Spring Web, Spring Data JPA, Spring Security, STOMP over WebSocket, Bean Validation
- **Database & Migration:** MySQL 8.0.44 + Flyway
- **API Docs:** Springdoc OpenAPI / Swagger UI (`3.2.1`)
- **Testing:** JUnit 5, Mockito, Spring Web MVC Test (`@WebMvcTest` + `MockMvc`)

---

## 2. Yêu cầu môi trường

- **JDK 21** (khóa thông qua Gradle Java Toolchain trong `build.gradle.kts`, tự động tương thích trên macOS, Windows và Linux; nếu máy có nhiều phiên bản JDK và muốn ép Gradle daemon dùng JDK 21, có thể cấu hình `org.gradle.java.home` trong `~/.gradle/gradle.properties` cá nhân).
- **MySQL 8.x** đang chạy trên máy local (chỉ cần khi chạy ứng dụng thực tế với `./gradlew bootRun`; lệnh `./gradlew test` chạy độc lập không cần MySQL).

---

## 3. Hướng dẫn thiết lập và chạy local

### Bước 1: Tự tạo Database MySQL (chỉ làm một lần)

Đăng nhập vào MySQL trên máy của bạn và tạo database:

```sql
CREATE DATABASE christmas_together CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

### Bước 2: Thiết lập biến môi trường

Tham khảo tệp `.env.example` và nạp các biến môi trường trong terminal (không lưu mật khẩu vào mã nguồn).

**macOS / Linux (zsh / bash):**
```bash
export SPRING_PROFILES_ACTIVE="local"
export DB_URL="jdbc:mysql://localhost:3306/christmas_together?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
export DB_USERNAME="your_mysql_username"
export DB_PASSWORD="your_mysql_password"
export CORS_ALLOWED_ORIGINS="http://localhost:5173"
```

**Windows (PowerShell):**
```powershell
$env:SPRING_PROFILES_ACTIVE="local"
$env:DB_URL="jdbc:mysql://localhost:3306/christmas_together?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
$env:DB_USERNAME="your_mysql_username"
$env:DB_PASSWORD="your_mysql_password"
$env:CORS_ALLOWED_ORIGINS="http://localhost:5173"
```

*(Lưu ý về Flyway: Thư mục `src/main/resources/db/migration/` hiện chưa có file `.sql` vì chưa triển khai bảng nghiệp vụ. Khi có file migration đầu tiên `V1__...sql` và chạy `./gradlew bootRun`, Flyway sẽ tự động tạo bảng `flyway_schema_history` để theo dõi lịch sử migration).*

### Bước 3: Chạy kiểm thử và build dự án

```bash
./gradlew test
./gradlew build
```

### Bước 4: Khởi chạy Backend

```bash
./gradlew bootRun
```

Mặc định server chạy tại `http://localhost:8080`.

---

## 4. Các endpoint & cấu hình Foundation hiện có

- **Health Check (công khai):** `GET http://localhost:8080/api/v1/health`
- **Swagger UI (chỉ bật ở profile `local`):** `http://localhost:8080/swagger-ui.html`
- **OpenAPI JSON (chỉ bật ở profile `local`):** `http://localhost:8080/v3/api-docs`
- **STOMP WebSocket:**
  - Endpoint kết nối: `/ws`
  - Application destination prefix: `/app`
  - Topic broker dự kiến: `/topic/tree`

---

## 5. Cấu trúc thư mục

```text
christmas-together-be/
├── gradle/wrapper/
├── gradlew
├── gradlew.bat
├── gradle.properties
├── build.gradle.kts
├── settings.gradle.kts
├── .env.example
├── README.md
└── src/
    ├── main/
    │   ├── java/com/christmastogether/be/
    │   │   ├── ChristmasTogetherApplication.java
    │   │   ├── common/          # ApiResponse chuẩn hóa
    │   │   ├── config/          # CORS, OpenAPI, STOMP WebSocket
    │   │   ├── controller/      # REST Controllers (HealthController)
    │   │   ├── dto/             # Request / Response DTOs
    │   │   ├── entity/          # JPA Entities (giai đoạn sau)
    │   │   ├── exception/       # ErrorCode & GlobalExceptionHandler
    │   │   ├── repository/      # Spring Data JPA Repositories (giai đoạn sau)
    │   │   ├── security/        # SecurityConfig
    │   │   └── service/         # Business logic (giai đoạn sau)
    │   └── resources/
    │       ├── application.yml
    │       ├── application-local.yml
    │       └── db/migration/    # Chứa Flyway SQL migrations khi có schema nghiệp vụ
    └── test/
        └── java/com/christmastogether/be/
            └── controller/
                └── HealthControllerTest.java
```

---

## 6. Quy trình nhánh Git

- `main`: Nhánh ổn định.
- `develop`: Nhánh tích hợp của nhóm.
- `feature/*`: Nhánh phát triển từng tính năng cụ thể.
