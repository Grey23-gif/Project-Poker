# Hiệu năng Frontend và PostgreSQL

Chrome trên Windows, Vite preview, cùng fixture PostgreSQL và profile prod. Mỗi viewport dùng một browser context mới cho Login. Dashboard và báo cáo dùng context đã đăng nhập. Mỗi ô thời gian là số đo lab local. Số lần chạy nhỏ và hệ điều hành còn chạy tác vụ QA đồng thời.

| Chỉ số | Trước | Sau |
|---|---:|---:|
| Số chunk JS | 1 | 35 |
| Entry JS (kB) | 1.100,11 | 148,66 |
| Entry gzip (kB) | 313,55 | 46,24 |
| Chunk JS lớn nhất (kB) | 1.100,11 | 382,77 (Recharts) |
| Tổng JS minified (kB, cộng số Vite làm tròn) | 1.100,11 | 1117.95 |
| Tổng JS gzip (kB, gzip từng chunk) | 313,55 | 342.09 |
| CSS minified / gzip (kB) | 53,27 / 11,62 | 53,18 / 11,58 |
| Vite build (giây, một lần) | 5,00 | 3,65 |
| Login, resource transferSize (byte, trung vị 4 viewport) | 325577 | 137166 |
| Login, loadEventEnd (ms, trung vị) | 611.0 | 351.0 |
| Login, số API request | 2 | 2 |
| Click Dashboard → Reports (ms, trung vị desktop/laptop) | 332.5 | 146.5 |
| Request khi refresh Dashboard / Reports (1366 px) | 9 / 13 | 9 / 13 |

Entry có preload React và icons. Transfer dùng tổng resource timing trình duyệt cung cấp, loại trừ document navigation; tài nguyên cross-origin không cho đọc timing có thể trả 0. Thời gian click tính đến khi nav nhóm báo cáo hiện và Playwright quan sát trạng thái networkidle. Tổng gzip tăng vì mỗi file nén riêng. Login tải ít byte hơn vì chưa cần biểu đồ và nghiệp vụ. Build có biến động theo tải máy. Chưa đo Lighthouse, Core Web Vitals thực địa hay tải cloud.

**Phân tách và render.** App shell, login và guard tải ngay. Route nghiệp vụ dùng React.lazy, Suspense nằm trong main để giữ sidebar/header. Sau lần tách thử xuất hiện nhiều chunk icon đơn lẻ và chu trình giữa icon và UI. Build cuối nhóm icon, React/scheduler riêng; truy vết import tĩnh giữa chunk không thấy chu trình. Ticks của đồng hồ chỉ render phần số; dữ liệu giải phản ánh phiên bản Spring. Poll clock đang chạy vẫn 4 giây; useRead lõi hỗ trợ abort và debounce 250 ms; report cache tách theo user/filter và mutation chỉ invalidates nhóm liên quan.

**Chi tiết từng chunk sau tối ưu** (kB từ Vite).

| File | Minified | Gzip |
|---|---:|---:|
| PieChart-CT4ZOEJv.js | 382.77 | 109.51 |
| react-iRJfyluG.js | 218.75 | 68.26 |
| index-DDjvICuR.js | 148.66 | 46.24 |
| RevenueReportPage-4jQSg9nQ.js | 50.44 | 14.50 |
| TournamentClockPage-C99wd6GI.js | 45.72 | 14.96 |
| AdminDashboard-3nePaC_W.js | 36.13 | 10.71 |
| CafePosPage-CFtxfPaV.js | 31.11 | 8.79 |
| TourListPage-OB3fdK9Y.js | 30.67 | 8.06 |
| formatters-FSvMOIMb.js | 29.91 | 8.57 |
| icons-O9DEIEeN.js | 22.56 | 7.81 |
| CoreManager-DTLolDjg.js | 14.33 | 4.88 |
| AccountListPage-DCKmRoyU.js | 13.99 | 4.53 |
| ActiveShiftPage-BsME2OUY.js | 11.66 | 3.88 |
| ShiftListPage-BHHj51B-.js | 10.09 | 2.99 |
| LeaderboardView-CeV10yw_.js | 9.08 | 2.71 |
| PointsManagementPage-Fzap0JY8.js | 8.93 | 3.41 |
| PlayerDashboard-Y0d_94Tv.js | 8.70 | 2.69 |
| ProfilePage-CLNCtg4I.js | 7.85 | 2.78 |
| RoleMatrixPage-BtY9tNHr.js | 6.18 | 2.41 |
| ReceiptModal-DcWvGXT-.js | 5.10 | 1.56 |
| tournamentRegistration-MkqOLC7u.js | 3.97 | 1.93 |
| tournaments-DiXVomeN.js | 3.02 | 1.48 |
| Badge-r9sL6I6H.js | 2.75 | 1.03 |
| Modal-DH1QYBvH.js | 2.51 | 1.21 |
| OpenShiftModal-B-FiBT3a.js | 2.37 | 1.34 |
| reportPresentation-Bird4x3h.js | 2.19 | 1.25 |
| ReportStatus-BM4k9NyY.js | 1.78 | 1.02 |
| StatsCard-BImsTJYi.js | 1.60 | 0.75 |
| ConfirmDialog-DCAnRHtz.js | 1.22 | 0.62 |
| Select-_-Dkhwim.js | 1.18 | 0.66 |
| Card-op3slJlH.js | 1.00 | 0.44 |
| rolldown-runtime-XKyaHtl9.js | 0.72 | 0.42 |
| ServerPageControls-B7iMs4vj.js | 0.44 | 0.31 |
| points-BBHsPUc4.js | 0.40 | 0.23 |
| BlindStructurePage-Ca_mZn5_.js | 0.17 | 0.15 |

## PostgreSQL 17

Tám truy vấn đọc đại diện chạy EXPLAIN (ANALYZE, BUFFERS) trong transaction read-only, cùng fixture nhỏ. Đây là đường đọc liên quan tới nghiệp vụ. Latency HTTP toàn transaction và tranh chấp khóa không nằm trong các con số dưới đây. Hai lượt dùng cùng bản Backend đã vá.

| Đường đọc | Trước (ms) | Sau (ms) |
|---|---:|---:|
| Checkout · dòng đơn | 0.098 | 0.094 |
| Tồn kho · sản phẩm | 0.288 | 0.063 |
| Ca · nhóm trạng thái | 0.349 | 0.528 |
| Clock · session | 3.727 | 0.136 |
| Điểm · request items | 0.186 | 0.155 |
| Leaderboard · rank | 0.184 | 0.196 |
| Dashboard · ca mở | 0.135 | 0.071 |
| Doanh thu · payment/order | 0.197 | 0.124 |

Các khóa chính/FK và index V11 đã phục vụ lookup. Seq scan và sort ở tập dữ liệu một hàng chưa đủ lý do thêm index. Dashboard giới hạn các danh sách gần nhất, report phân trang và xuất tối đa 10.000 dòng. JdbcTemplate thực hiện query tập hợp; Open Session in View tắt, Hikari tối đa 10 kết nối mặc định và timeout 10 giây. Một số dịch vụ thực thi nhiều truy vấn tuần tự để tổng hợp báo cáo; cần đo với phân bố dữ liệu quán thực trước khi thay đổi. Giữ nguyên transaction, thứ tự khóa và migration.

Bộ số liệu trình duyệt sau tối ưu trong bảng được lưu riêng ở Backend/.local/7f-visual/after-measurement/metrics.json. Bản build độc lập sau npm ci mất 10,98 giây ở bước Vite; cả 39 file có SHA-256 trùng bản đã dùng để kiểm thử giao diện.
