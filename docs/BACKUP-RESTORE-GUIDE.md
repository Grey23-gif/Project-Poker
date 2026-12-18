# Backup và restore VPS

`deploy/vps/manage.sh backup` tạo pg_dump custom và SHA256 trong backups, không dừng hoặc xóa DB. Đây là backup local tạm; chưa hoàn tất bảo vệ dữ liệu cho tới khi được mã hóa và tải ra ngoài VPS.

```bash
./manage.sh backup
openssl cms -encrypt -binary -aes-256-gcm -in backups/FILE.dump -out backups/FILE.cms -outform DER -recip /path/to/backup-public.crt
sha256sum backups/FILE.cms > backups/FILE.cms.sha256
```

Giữ private key giải mã trên máy cá nhân/offline, không lưu cùng ciphertext trên VPS. Từ máy cá nhân dùng `scp operator@VPS:/opt/pj-poker/backups/FILE.cms .` và tải checksum; xác minh SHA256. Chỉ xóa plaintext tạm sau khi kiểm tra ciphertext và copy off-host thành công. Lập lịch hàng ngày bằng systemd timer/cron sau khi đã thử toàn bộ chuỗi; theo dõi exit code và độ tuổi backup, không chỉ tồn tại timer.

```bash
openssl cms -decrypt -binary -inform DER -in FILE.cms -recip backup-public.crt -inkey backup-private.key -out restored.dump
./manage.sh restore-qa restored.dump
```

Restore luôn tạo database restore_qa_TIMESTAMP mới, không dùng --clean hoặc phục hồi đè. Đối soát tiền/stock/point ledger/audit và Flyway checksum, rồi chạy app kiểm chứng trước khi chuyển traffic. Khi chuyển VPS, dùng cùng PostgreSQL major17, phục hồi vào database mới; cấu hình secrets/cert riêng và chạy validate/migrate từ release tương thích. Không tự động ghi đè production.

Restore drill AES-GCM đã có bằng chứng từ QA Phase8 trước: checksum, tamper rejection, schema V1–V12 và app runtime/migration role riêng đạt. Đây chưa phải restore drill của stack VPS mới. RPO mục tiêu tối đa24h nếu backup hàng ngày thành công; RTO phải đo, chưa cam kết.
