# Gỡ PJ-Poker khỏi VPS

```bash
cd /opt/pj-poker
./manage.sh stop
./manage.sh remove
```

stop chỉ dừng containers; remove chạy compose down không có -v, giữ PostgreSQL named volume. Lưu env/secrets/certificate và backup mã hóa ngoài VPS trước khi gỡ thư mục ứng dụng. Không uninstall Docker toàn máy hoặc prune chung vì có thể ảnh hưởng ứng dụng khác.

Production độc lập hoàn toàn với D:/PJ-Poker và database Demo trên Windows. Các lệnh VPS không truy cập ổD. Không có script xóa vĩnh viễn volume trong gói này. Chỉ xem xét xóa database production sau khi có backup off-host đã restore thành công và xác nhận rõ ràng, riêng biệt của người dùng về chính xác volume/database cần xóa.
