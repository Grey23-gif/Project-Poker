# Phase8 VPS — checkpoint đang thực hiện

Yêu cầu VPS mới thay thế Cloud Run/Pages/Neon. Đã thêm Frontend multi-stage image, Compose toàn stack, Nginx HTTPS/same-origin, env template và script lifecycle/backup/restore-QA/rollback không xóa volume. Compose config --quiet đã đạt. Frontend image build đang chạy tại checkpoint này.

Regression trước khi đổi phương án có90/90 đạt sau nâng cấp Boot4.1.3, OSV/npm0 và container HIGH/CRITICAL0. Chưa coi đó là kiểm chứng ingress/benchmark/CI của VPS mới. Cần hoàn tất build image, HTTPS runtime, trusted proxy spoof+login throttle, regression mới, secret scan Git/source, resource benchmark toàn stack, restore drill và CI publish/manual deployment.

Chưa SSH/deploy/push/commit. Không sửa migration hoặc dữ liệu demo. Không báo Phase8 VPS hoàn tất cho tới khi các mục trên có bằng chứng.

### VPS QA ingress checkpoint

Frontend image build and CSP hash validation passed. Compose stack pj-vps-qa started with isolated PostgreSQL volume. Nginx nginx -t passed; HTTPS15443 /login200, /api/v1/auth/csrf200, /v3/api-docs404. docker port confirms no app8080 or db5432 publish. Network uses10.88.30.0/24 after avoiding an existing172.30/16 network. Regression first attempt blocked by exhausted Docker automatic pools; rerun uses ignored explicit10.88.31/24 override, not deletion of old networks. Fresh Maven and Chrome runs are ongoing in Backend/.local/vps-qa/maven.log and regression.log. These are not yet reported pass. Resource benchmark, secrets audit, full trusted-peer test and new restore/CI operations verification remain outstanding.
