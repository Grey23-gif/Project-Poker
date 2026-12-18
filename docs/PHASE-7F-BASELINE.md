# Baseline 7F · 27/11/2026

Checkpoint chức năng gần nhất là 7E trong working tree. Kho cha có Git root D:/, nhánh master ở 230a1ca; kho Frontend có nhánh main ở 2b1bb78. Kiểm tra Git kho cha được giới hạn trong PJ-Poker. Cả hai kho đều có công việc chưa commit. Số liệu dưới đây lấy từ working tree, trước khi sửa mã ứng dụng.

| Kiểm tra | Kết quả |
|---|---|
| Maven Wrapper, Java 21.0.7, PostgreSQL 17 Testcontainers | 51 đạt, 0 lỗi, 0 bỏ qua, 4 phút 24 giây |
| Node 22.18.0, npm 10.9.3, Vite 8.3.8 | Typecheck và build đạt. Vite build 5,00 giây |
| Entry và tổng JS | 1.100,11 kB minified, 313,55 kB gzip. Một chunk vượt 500 kB |
| CSS | 53,27 kB, 11,62 kB gzip |
| HTML | 1,46 kB, 0,81 kB gzip |
| Unit frontend | 7 đạt, 0 lỗi, 0 bỏ qua |
| Lint | 17 cảnh báo unused, 0 lỗi |

Cảnh báo tập trung ở AccountListPage (8), ShiftListPage (3), ActiveShiftPage (2), BlindStructureEditor (2), CafePosPage (1) và generate-tokens.cjs (1). AppRoutes import đồng bộ cả POS, Recharts và Tournament Clock. Truy vết từ main.tsx đến các store chỉ thấy authStore. Các script kiểm thử thiết kế/tournament lịch sử vẫn đọc một số fixture và repository cũ qua Vite SSR.

Bản dist trước tối ưu được lưu tại Backend/.local/7f-baseline-dist. Bộ đo production dùng Chrome, dữ liệu Compose riêng, 16 màn hình và 4 viewport. Xem VISUAL-REGRESSION-REPORT.md và PHASE-7F-TEST-REPORT.md để biết số lượt chạy thành công và giới hạn.

**Chrome baseline.** Nhóm auth/core đạt 8/8 và POS đạt 4/4. Ba bài tournament trả 401 không mong đợi trong lượt đầu; runner dừng trước nhóm reports. Một số công việc QA và chỉnh sửa working tree chồng thời gian với lượt chạy này. Con số 23/23 ở checkpoint 7E là kết quả lịch sử. Kết quả trên bản cuối được ghi riêng.
