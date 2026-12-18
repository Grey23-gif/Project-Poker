# VPS deployment — đang kiểm chứng local

Phương án hiện tại thay thế Cloud Run/Pages/Neon: Ubuntu 24.04, Docker Compose chạy Nginx + React, Spring Java21 và PostgreSQL17. Không SSH/deploy thật trong nhiệm vụ này. Giá và thông số VPS do người dùng cung cấp; chưa xác minh hiệu năng nhà cung cấp.

Các lệnh dưới chỉ chạy khi đã có image được kiểm thử và hostname trỏ về VPS. Chưa coi đây là bản release được nghiệm thu: benchmark toàn stack, ingress và CI publish còn cần hoàn tất theo PHASE-8-TEST-REPORT.md.

## Chuẩn bị máy

Cài Docker Engine và Compose plugin theo hướng dẫn Ubuntu chính thức. Tạo user vận hành, đăng nhập SSH bằng key, xác minh đăng nhập mới trước khi tắt password/root login. Firewall chỉ mở SSH (ưu tiên IP quản trị), TCP80/443. Không mở5432/8080; Docker có thể đi vòng UFW, vì vậy Compose hoàn toàn không publish hai cổng này.

```bash
sudo install -d -m 750 /opt/pj-poker
cd /opt/pj-poker
# Chuyển deploy/vps/* từ bản release được review vào thư mục này.
cp .env.production.example .env.production
chmod 600 .env.production
openssl rand -base64 48
openssl rand -hex 32
# Điền hai giá trị riêng vào JWT_SECRET và DB_PASSWORD bằng editor.
nano .env.production
```

Điền BACKEND_IMAGE/FRONTEND_IMAGE bằng digest hoặc tag commit đã kiểm chứng, PUBLIC_ORIGIN bằng hostname HTTPS, TLS_DIRECTORY bằng thư mục chứa fullchain.pem và privkey.pem. Không dùng secrets/demo account QA. Tổng giới hạn container ban đầu: app1.2CPU/2GiB, DB0.6CPU/1GiB, Nginx0.2CPU/128MiB; dành khoảng896MiB cho OS/Docker. Đây là cấu hình khởi điểm, chưa phải kết luận benchmark VPS.

Cấp certificate qua Certbot standalone khi chưa chạy Nginx, hoặc DNS challenge. Nếu dùng Let's Encrypt, cần hostname thật và chứng minh quyền kiểm soát DNS. Copy certificate vào TLS_DIRECTORY với private key chỉ root đọc. Khi renewal thành công, deploy hook copy certificate rồi `docker compose --env-file .env.production -f compose.yml exec -T web nginx -s reload`. Kiểm tra `certbot renew --dry-run` trước vận hành; timer phải được kiểm chứng trên VPS. Không đưa private key vào Git.

```bash
chmod +x manage.sh
./manage.sh validate
./manage.sh update
./manage.sh logs
```

First admin: điền BOOTSTRAP_ENABLED=true, username/email và mật khẩu ngẫu nhiên trong env cho lần provisioning đầu. Sau khi xác minh login, đặt false, xóa bootstrap password và recreate app. Bootstrap không tạo demo dataset. Flyway chỉ áp dụng migration đã version hóa; tuyệt đối không reset database.

Nginx có IP nội bộ cố định10.88.30.10, ghi đè X-Forwarded-For bằng TCP peer. Tomcat chỉ tin đúng địa chỉ này. Không đặt CDN phía trước khi chưa thiết kế lại trusted proxy; không dùng wildcard trusted subnet. Nếu subnet xung đột, cập nhật đồng thời Compose và regex trusted proxy, rồi kiểm thử lại spoof/rate-limit.

## Vận hành

```bash
./manage.sh stop
./manage.sh start
./manage.sh restart
./manage.sh logs
docker stats --no-stream
df -h
docker system df
docker compose --env-file .env.production -f compose.yml exec -T db psql -U pokercafe -d pokercafe -c 'select state,count(*) from pg_stat_activity group by state;'
```

Không chạy docker system prune --volumes. Log mỗi service tối đa3×10MiB. Với35GB disk cần budget cho OS, images, PostgreSQL/WAL và backup tạm; cảnh báo70/80/90% disk, lưu backup off-host. Registry build trên CI tránh Maven/npm cache trên VPS.

## Ubuntu mới: SSH, Docker và DuckDNS

Từ Windows PowerShell, người dùng tự thực hiện sau khi được phép kết nối VPS:

```powershell
ssh-keygen -t ed25519 -f "$env:USERPROFILE\.ssh\pj-poker"
Get-Content "$env:USERPROFILE\.ssh\pj-poker.pub"
ssh root@VPS_IPV4
```

Trên VPS tạo user, dán duy nhất public key vào authorized_keys:

```bash
adduser deploy
usermod -aG sudo deploy
install -d -m 700 -o deploy -g deploy /home/deploy/.ssh
nano /home/deploy/.ssh/authorized_keys
chown deploy:deploy /home/deploy/.ssh/authorized_keys
chmod 600 /home/deploy/.ssh/authorized_keys
```

Mở terminal Windows thứ hai, kiểm chứng `ssh -i "$env:USERPROFILE\.ssh\pj-poker" deploy@VPS_IPV4` và sudo trước khi đặt PasswordAuthentication no/PermitRootLogin no trong sshd_config.d. Chạy `sudo sshd -t`, rồi `sudo systemctl reload ssh`. Giữ phiên cũ tới khi login mới hoạt động.

```bash
sudo apt update
sudo apt install -y ca-certificates curl ufw certbot openssl
sudo ufw allow OpenSSH
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw enable
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc
. /etc/os-release
printf 'Types: deb\nURIs: https://download.docker.com/linux/ubuntu\nSuites: %s\nComponents: stable\nSigned-By: /etc/apt/keyrings/docker.asc\n' "$VERSION_CODENAME" | sudo tee /etc/apt/sources.list.d/docker.sources >/dev/null
sudo apt update
sudo apt install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
sudo systemctl enable --now docker
sudo docker compose version
sudo usermod -aG docker deploy
```

Đăng nhập lại user deploy. Docker group tương đương quyền root; chỉ cấp cho operator tin cậy. Nguồn cài: [Docker Ubuntu](https://docs.docker.com/engine/install/ubuntu/).

Người dùng tự đăng ký một hostname DuckDNS, ví dụ giá trị nhập trong biến `APP_HOST`, không có hostname cố định trong source. Trỏ A record tới IPv4 VPS. Không đăng ký hoặc cập nhật DNS tự động bởi agent.

```bash
read -rp 'DuckDNS hostname đầy đủ: ' APP_HOST
read -rp 'Email cho certificate: ' CERT_EMAIL
sudo install -d -m 700 /etc/pj-poker
sudo nano /etc/pj-poker/duckdns.curl
```

Nội dung file root-only (thay placeholder, không commit):

```text
url = "https://www.duckdns.org/update"
get
 data-urlencode = "domains=SUBDOMAIN_WITHOUT_duckdns.org"
 data-urlencode = "token=YOUR_DUCKDNS_TOKEN"
 data-urlencode = "ip=YOUR_VPS_IPV4"
```

```bash
sudo chmod 600 /etc/pj-poker/duckdns.curl
sudo install -m 755 duckdns-update.sh /opt/pj-poker/duckdns-update.sh
sudo cp duckdns.service duckdns.timer /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl start duckdns.service
sudo systemctl enable --now duckdns.timer
getent ahostsv4 "$APP_HOST"
```

Theo [DuckDNS API](https://www.duckdns.org/spec.jsp), token là secret và response thành công là OK. VPS IPv4 tĩnh vẫn có thể dùng timer kiểm tra định kỳ. Đổi hostname sau này chỉ cần cập nhật DNS, PUBLIC_ORIGIN/certificate và recreate app; không sửa database nghiệp vụ.

Lần cấp cert đầu, chưa chạy Nginx để cổng80 trống:

```bash
sudo certbot certonly --standalone -d "$APP_HOST" --email "$CERT_EMAIL" --agree-tos --no-eff-email
sudo install -d -m 700 /opt/pj-poker/tls
sudo install -m 644 "/etc/letsencrypt/live/$APP_HOST/fullchain.pem" /opt/pj-poker/tls/fullchain.pem
sudo install -m 600 "/etc/letsencrypt/live/$APP_HOST/privkey.pem" /opt/pj-poker/tls/privkey.pem
```

Set PUBLIC_ORIGIN=https://hostname và TLS_DIRECTORY=/opt/pj-poker/tls trong .env.production. Để gia hạn standalone, cấu hình pre-hook dừng **chỉ web**, post-hook khởi động web, deploy-hook copy certificate. Không dừng DB/app:

```bash
sudo certbot renew --dry-run \
 --pre-hook 'cd /opt/pj-poker && docker compose --env-file .env.production -f compose.yml stop web' \
 --post-hook 'cd /opt/pj-poker && docker compose --env-file .env.production -f compose.yml up -d web'
```

Sau khi dry-run đạt, lưu các hook tương ứng trong /etc/letsencrypt/renewal-hooks/pre và post; deploy-hook copy fullchain/privkey vào /opt/pj-poker/tls trước post-hook start. Script renew-certificate.sh dùng khi web đang chạy (webroot renewal); **không dùng reload-only hook trong standalone lúc web đã dừng**. Bật `sudo systemctl enable --now certbot.timer` và kiểm tra `systemctl list-timers`. Standalone renewal gây gián đoạn web ngắn; có thể chuyển webroot qua /var/www/acme để không gián đoạn sau khi kiểm thử. [Certbot hooks](https://eff-certbot.readthedocs.io/en/stable/using.html).

Registry: GHCR public image có thể pull không login; private package cần token read:packages riêng, nhập bằng docker login --password-stdin, không ghi token vào compose. Workflow publish chạy trên GitHub sau phê duyệt; deployment user chỉ cần pull image. Không clone D:/ hoặc copy .local/demo lên VPS; chỉ chuyển deploy/vps và release manifests được review.
