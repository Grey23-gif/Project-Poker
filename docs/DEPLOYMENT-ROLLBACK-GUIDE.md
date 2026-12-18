# Update và rollback VPS

Trước update: backup và tải off-host, lưu hai image digest đang chạy, kiểm tra migration tương thích rollback. Build và scan trên CI, không build trên VPS.

```bash
./manage.sh backup
# Mã hóa/copy off-host và xác minh trước khi tiếp tục.
docker compose --env-file .env.production -f compose.yml images
# Cập nhật image digest trong .env.production.
./manage.sh update
```

Nếu release lỗi, rollback app/web về hai image đã kiểm chứng:

```bash
./manage.sh rollback ghcr.io/OWNER/pj-poker-backend@sha256:DIGEST ghcr.io/OWNER/pj-poker-frontend@sha256:DIGEST
```

Lệnh không thay DB hoặc chạy migration ngược. Sau rollback thành công, ghi hai digest tương ứng vào env để lần start/update sau không quay về release lỗi. Nếu schema không tương thích app cũ, dừng và lập recovery riêng; không tự restore đè production. Kiểm tra login, POS replay, clock, seat conflict và logs sau mỗi thay đổi.
