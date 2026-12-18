# PJ-Poker Backend

Backend Java 21 sử dụng Spring Boot 3.5.16, PostgreSQL 17 và Flyway (`V1`–`V11`, 27 bảng, 127 REST API endpoints). Frontend hiện chạy độc lập. Mã nguồn nghiệp vụ gồm Phase 2 (`auth`, `permission`, `security`, `audit`), Phase 3 (`user`, `player`, `product`, `inventory`, `table`, `common`), Phase 4 (`shift`, `pos`, `table` seat assignment), Phase 5 (`tournament`, `point`) và Phase 6 (`report`).

## Chạy local bằng Docker Compose

Từ Backend, mở Docker Desktop ở chế độ Linux, chờ `docker info` trả phiên bản server, rồi chuẩn bị môi trường dev:

```powershell
if (!(Test-Path .env)) { Copy-Item .env.example .env }
# Sinh khóa ký và mật khẩu DB cho phiên PowerShell hiện tại.
$key = New-Object byte[] 32
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($key)
$rng.Dispose()
$env:JWT_SECRET = [Convert]::ToBase64String($key)
$env:DB_PASSWORD = [Guid]::NewGuid().ToString('N')
$env:BOOTSTRAP_ENABLED = 'true'
$env:BOOTSTRAP_USERNAME = Read-Host 'Tên Admin đầu tiên'
$env:BOOTSTRAP_EMAIL = Read-Host 'Email Admin'
$env:BOOTSTRAP_PASSWORD = [Net.NetworkCredential]::new('',(Read-Host 'Passphrase Admin' -AsSecureString)).Password
docker compose config --quiet
docker compose up --build -d --wait
Invoke-RestMethod http://localhost:8080/actuator/health
```

Chỉ sinh DB_PASSWORD mới cho volume mới. Khi dùng lại volume, lấy mật khẩu hiện tại từ kho secret. Giữ JWT_SECRET ổn định giữa instance và restart. Sau lần tạo Admin thành công, đặt BOOTSTRAP_ENABLED=false, bỏ BOOTSTRAP_PASSWORD khỏi môi trường và tạo lại container app để gỡ secret khỏi cấu hình runtime. Bootstrap không thay mật khẩu Admin đã tồn tại. Giữ dev/test và prod ở database, khóa và origin riêng. `docker compose down` dừng dịch vụ và giữ volume.

## Biến môi trường

| Biến | Ý nghĩa |
|---|---|
| DB_URL, DB_USER, DB_PASSWORD, DB_POOL_SIZE | JDBC URL, tài khoản, mật khẩu và kích thước pool (mặc định 10). Compose dựng URL từ DB_NAME. |
| JWT_SECRET, JWT_ISSUER, JWT_AUDIENCE, JWT_TTL | Khóa Base64 ≥ 32 byte ngẫu nhiên, issuer, audience và TTL theo ISO-8601 (mặc định PT15M). |
| REFRESH_TTL | Tuổi tối đa của family kể từ lúc login, mặc định P7D. |
| COOKIE_SECURE, COOKIE_SAMESITE | Local HTTP dùng false/Lax trong dev. Production dùng true với HTTPS. SameSite=None cần Secure. |
| CORS_ORIGINS | Danh sách origin chính xác, phân cách bằng dấu phẩy. |
| BOOTSTRAP_ENABLED, BOOTSTRAP_USERNAME, BOOTSTRAP_EMAIL, BOOTSTRAP_PASSWORD | Chỉ bật trong lần cấp Admin đầu tiên bằng secret của môi trường đó. |
| PORT, SPRING_PROFILES_ACTIVE | Cổng mặc định 8080. Profile dev có Swagger; prod đóng Swagger. Compose mặc định dev. |

## Chạy JAR và kiểm thử

Cài JDK 21, đặt JAVA_HOME. Với Linux cần unzip để Wrapper xác minh checksum của Maven ZIP. Đặt DB_URL, DB_USER, DB_PASSWORD, JWT_SECRET và profile trước khi chạy ứng dụng trực tiếp. Spring chạy migration và Hibernate validate khi startup.

```powershell
.\mvnw.cmd clean verify
java -jar target/pokercafe-0.1.0.jar
```

Bộ integration test tạo PostgreSQL riêng bằng Testcontainers, cần Docker daemon. Riêng FoundationTest vẫn hỗ trợ TEST_DB_URL/USER/PASSWORD để kiểm tra trong schema tạm của database test. Test security luôn dùng PostgreSQL container riêng. Xem target/surefire-reports để kiểm số test và lỗi. Dockerfile đóng gói runtime chạy UID 10001; bước đóng image tách khỏi bước chạy đầy đủ test.

## Thử API qua HTTP ở localhost

Dùng cùng một phiên PowerShell để cookie jar chứa cả CSRF cookie và refresh cookie. Ví dụ dưới đây dùng dev, COOKIE_SECURE=false và tài khoản vừa bootstrap.

```powershell
$base = 'http://localhost:8080/api/v1'
$csrf = Invoke-RestMethod "$base/auth/csrf" -SessionVariable jar
$headers = @{'X-XSRF-TOKEN' = $csrf.token}
$login = @{username = (Read-Host 'Username'); password = [Net.NetworkCredential]::new('',(Read-Host 'Password' -AsSecureString)).Password} | ConvertTo-Json
$auth = Invoke-RestMethod "$base/auth/login" -Method Post -WebSession $jar -Headers $headers -ContentType 'application/json' -Body $login
Invoke-RestMethod "$base/auth/me" -Headers @{Authorization = "Bearer $($auth.accessToken)"}
$csrf = Invoke-RestMethod "$base/auth/csrf" -WebSession $jar
$headers = @{'X-XSRF-TOKEN' = $csrf.token}
$auth = Invoke-RestMethod "$base/auth/refresh" -Method Post -WebSession $jar -Headers $headers
Invoke-RestMethod "$base/auth/logout" -Method Post -WebSession $jar -Headers $headers
```

Trong Swagger dev tại /swagger-ui/index.html, chọn **Authorize** và nhập accessToken để thử GET /api/v1/auth/me hoặc GET /api/v1/roles với Admin. Không dán token production vào Swagger dev. Để kiểm tra bằng curl với Bearer đã cấp trong phiên PowerShell:

```powershell
curl.exe -sS -H "Authorization: Bearer $($auth.accessToken)" "$base/auth/me"
```

Chạy lệnh curl trước logout để nhận 200; sau logout cùng token nhận 401. Hợp đồng API và sơ đồ luồng ở ../docs.


## Phase 7A

Để kiểm thử qua Vite, dùng origin trình duyệt chính xác trong CORS_ORIGINS. Hướng dẫn chạy local và Compose QA riêng nằm ở ../docs/FRONTEND-INTEGRATION.md.

## Kiểm chứng Phase 7F

Sau clean verify với repo local .local/repository, dùng python scripts/audit-classpath.py để tra OSV cho cả thư viện runtime và test. QA_MAVEN_REPO chọn đường dẫn repository khác. Các giới hạn sau reverse proxy, TLS và sizing có trong ../docs/PRODUCTION-READINESS-CHECKLIST.md.

## Phase 8 — local evidence, not a deployed release

Current runtime is Spring Boot 4.1.3/Framework7.0.11 with Java21. Run .\mvnw.cmd clean verify (55 tests), then Frontend quality/regression scripts. Phase8 image: docker build -t pj-poker:phase8 Backend from workspace. Build Frontend/dist before Backend/scripts/verify-production.ps1; its isolated HTTPS QA uses two instances and generated secrets in .local. Follow docs/DEPLOYMENT-GUIDE.md for prepared production settings. Do not deploy without Phase8C authorization. Load testing found 22/50 concurrent login failures; see docs/LOAD-TEST-REPORT.md before treating this as release-ready.
