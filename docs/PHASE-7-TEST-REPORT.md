# Phase 7A — 2026-11-26

| Kiểm tra | Kết quả |
|---|---|
| JDK 21, Maven Wrapper clean verify, PostgreSQL 17 Testcontainers | 51 passed, 0 failed, 0 errors, 0 skipped |
| npm ci từ lockfile trước tích hợp, baseline build | Thành công |
| Build và typecheck sau tích hợp | Thành công. Vite cảnh báo kích thước JS chunk |
| Oxlint sau tích hợp | Exit 0, còn 49 cảnh báo |
| Playwright Chrome, Vite, Spring Boot, PostgreSQL 17 | 2 passed, 0 failed, 0 skipped |
| OpenAPI dev | 127 operation, 11 migration trong source |
| Clock qua restart riêng container app | RUNNING, version 1, thời gian còn lại 1200 → 1183 giây trong lần chạy cuối |

**Chrome test 1** dùng tài khoản bootstrap tạm, truy cập trang bảo vệ trước login, đăng nhập, tạo hai phản hồi 401 có kiểm soát và quan sát đúng một refresh thật. Hai tab tải lại profile song song, logout lan sang cả hai tab, reload sau logout trở về login.

**Chrome test 2** tạo tài khoản PLAYER trong database kiểm thử, đăng nhập, kiểm tra route accounts bị chặn, mở profile, đổi mật khẩu và đăng nhập lại. Hai browser context độc lập cùng đăng nhập rồi kiểm tra logout-all thu hồi cả hai phiên.

Lần E2E đầu gặp 403 do thiếu origin của Vite trong allowlist backend QA. Sau khi đặt CORS_ORIGINS đúng origin, Chrome hoàn tất hai scenario. Giữ cấu hình bảo mật Spring hiện tại.

**Phạm vi đã sửa** gồm client HTTP, QueryClient, authStore, router, login, profile, đổi mật khẩu, header/sidebar, Vite proxy, package/lockfile, env example và bộ kiểm thử Playwright. File chạy tái lập là Frontend/scripts/verify-phase7.ps1. Browser test chưa kiểm tra PATCH profile, CASHIER, giao dịch POS, đồng bộ clock giữa các trình duyệt hay báo cáo doanh thu. So sánh giao diện bằng ảnh và kịch bản 7F còn chờ tích hợp nghiệp vụ.

**Checkpoint Git**. Thư mục gốc dùng Git worktree ở D:/, Frontend là repository lồng trên main tại 2b1bb78. Hạng mục staged, modified và untracked của các phase trước vẫn có trong workspace. Mã nguồn đang chạy là working tree.

## 7B — Core Management, 2026-11-26

| Phép kiểm | Kết quả quan sát |
|---|---|
| Maven clean verify trước và sau tích hợp | 51 passed mỗi lần, 0 failures/errors/skipped, PostgreSQL 17 Testcontainers |
| npm run typecheck / build | Thành công. Vite tiếp tục cảnh báo chunk lớn hơn 500 kB |
| npm run lint | 45 warnings, exit 0. Baseline 49; so sánh thông điệp sau khi bỏ số dòng cho thấy không thêm warning |
| npm run test:unit | 2 passed, 0 failed/skipped. Phân biệt stock null với 0 và kiểm tra field được phép cập nhật |
| Profile | PATCH hợp lệ; reload đọc đúng họ tên; SELECT ở PostgreSQL thấy đúng một bản ghi. Profile rỗng hoặc có role, active, balance bị backend trả 400 |
| Account/RBAC | Tạo, tìm kiếm, sửa, gán role, khóa, mở khóa, reset. Username trùng khác hoa thường và hạ quyền ADMIN cuối cùng trả 409. CASHIER đang mở trang mất ACCOUNT_VIEW khi admin thu hồi, API trả 403. Sau khi khóa tài khoản, tải profile buộc đăng nhập lại |
| Hội viên | Profile tự sinh cho PLAYER. Fixture tài khoản import hợp lệ chưa có profile được liên kết qua UI; PostgreSQL xác nhận đúng một profile. Tạo trùng trả 409. PLAYER đọc profile của chính mình và bị từ chối ở profile người khác |
| Catalog | Tạo/sửa danh mục, cập nhật giá, SKU trùng khác hoa thường trả 409, sản phẩm untracked hiển thị “Không theo dõi”, thao tác kho cho untracked trả 422. Kiểm tra filter và phân trang 20 + 1. Danh mục có sản phẩm không thể xóa |
| Inventory | Nhập 8, điều chỉnh +2, −3. Lần nhập đầu tiên đã commit nhưng browser mất phản hồi. Replay cùng key chỉ tạo một bản ghi. Điều chỉnh −99 trả 409. SQL xác nhận stock 7, đúng ba movement. Browser context khác đọc stock 7 |
| Bàn / ghế | Tạo bàn, đổi sức chứa và xóa bàn chưa sử dụng qua UI. Qua browser API, gán, thử phân trùng ghế, chuyển ghế, đọc assignment và trả ghế; xóa bàn có lịch sử trả 409 |
| Mất kết nối | Chặn request danh mục trong browser, thấy lỗi và không có dữ liệu giả. Khôi phục mạng và tìm kiếm lại thành công. Bài kho mô phỏng mất phản hồi sau commit |
| Phạm vi | Backend, migrations, chính sách refresh/CSRF không đổi. Regression auth bao gồm cookie thật qua Vite proxy, logout liên tab và logout mọi thiết bị |

Môi trường Chrome chạy Vite dev trên loopback nối Spring và PostgreSQL thật trong Compose project riêng. Các bài SQL chỉ thao tác fixture trong project có prefix pj7qa. Browser test phân ghế dùng HTTP client của ứng dụng vì chưa có màn hình phân ghế vật lý. E2E xác minh luồng và trạng thái hiển thị; chưa có so sánh ảnh từng pixel.

**Kết quả Chrome cuối cùng**: 8 passed trong 1,4 phút, 0 failed, 0 skipped; script exit 0 và dừng cả hai container QA. Bài 7A trước đó đôi lúc timeout khi mở hai tab ngay sau khi mô phỏng 401. Đã tách kiểm tra single-flight và kiểm tra hai tab thành hai test độc lập. Bài hai tab mở profile ở cả hai tab rồi reload đồng thời; không bỏ assertion hoặc bật retry để đánh dấu pass. Clock kiểm chứng lại trong cùng QA run giữ version 1, RUNNING, 1200 → 1177 giây.

## Phase 7C — 2026-11-26

| Kiểm tra | Kết quả |
|---|---|
| TypeScript và Vite production build | Đạt. Vite vẫn cảnh báo JS chunk trên 500 kB |
| Frontend unit test | 2 passed, 0 failed, 0 skipped |
| Oxlint | 37 warnings, giảm từ 45; không thêm cảnh báo |
| Chrome 7C với PostgreSQL 17 | 4 passed, 0 failed, 0 skipped |
| Maven clean verify trước và sau tích hợp | 51 passed mỗi lần, 0 failed, 0 skipped, PostgreSQL 17 Testcontainers |
| Chrome hồi quy 7A–7B | 8 passed, 0 failed, 0 skipped |

**Ca và CASH.** Mở ca 1.000.000, hai thiết bị đọc cùng ca, mở trùng trả 409. PostgreSQL lưu đơn PAID, payment CONFIRMED, subtotal 70.000, giảm 7.000, tổng thu 63.000, tiền thừa 37.000, còn 8 tồn. Đếm 1.062.000 và 1.064.000 hiển thị thiếu/thừa. Đóng ở 1.063.000 và SQL xác nhận cash sales 63.000, bank sales 0, counted cash 1.063.000. Checkout sau đóng trả 409.

**Chuyển khoản.** CASHIER tạo PENDING_PAYMENT. Kho và doanh thu giữ nguyên tới xác nhận. Backend trả 409 khi đóng ca còn đơn chờ, trả 403 nếu CASHIER gọi xác nhận hoặc lịch sử payment, trả 403 khi vượt 15% mà thiếu POS_DISCOUNT. ADMIN xác nhận thủ công. Một payment CONFIRMED và một movement POS_SALE. Doanh thu chuyển khoản 35.000 không cộng vào két.

**Khôi phục.** Mất phản hồi sau commit rồi reload đọc hóa đơn thật. Replay cùng key thành công, khác payload trả 409; PostgreSQL vẫn có một payment/ledger. Nếu request chưa đến backend, reload rồi dùng nút gửi lại với key cũ, xác nhận thu tiền đúng một lần.

**Đồng thời.** Hai browser context tranh cùng đơn hoặc đơn vị tồn kho cuối chỉ có một bên thành công. Đối soát PostgreSQL cho cancel/checkout, add item/checkout, close/checkout. Kiểm tra giá đổi trả 409 và làm mới giá từ POS. Đơn có một món thiếu tồn rollback cả thanh toán và trừ tồn. Món không theo dõi vẫn mua được, món hết hàng bị khóa, món vô hiệu hóa không có trong danh mục đang bán.

**Hồi quy browser.** Các bài 7A–7B kiểm tra refresh JWT, logout giữa tab, quyền của PLAYER/CASHIER, cô lập phiên, lỗi API và validation. Tổng hợp theo các Compose project QA riêng vì một tài khoản chỉ được 10 lần login trong 10 phút. Đợt chạy chung ban đầu chạm giới hạn này. Ca phục hồi đơn nháp cũng phát hiện thao tác thêm món quá sớm ở thời gian render dữ liệu đơn vừa tạo. Client dùng response xác nhận để điền cache đơn mới trước khi chuyển URL, sau đó tải lại từ backend. Các ca đã sửa đều đạt khi kiểm tra lại.

Backend và migration V1–V11 giữ nguyên. Chuyển khoản dùng đối chiếu thủ công vì chưa có cấu hình ngân hàng. Bài Chrome xác minh hành vi và hiển thị, chưa so ảnh từng pixel hay chạy trên thiết bị di động thật.

**Kết quả cuối.** Chrome 8/8 hồi quy và 4/4 POS trên hai Compose project QA, không có bài thất bại hoặc bị bỏ qua. Nhóm POS cuối chạy 57,1 giây. Mất phản hồi sau xác nhận chuyển khoản, tải lại và replay vẫn chỉ ghi nhận một payment và một lần trừ kho. Test giữ một phản hồi đọc đơn đang chạy rồi đăng xuất xác nhận client loại bỏ phản hồi thuộc phiên cũ. Hai nhóm đều dừng container khi hoàn tất. Test clock qua restart chạy trong nhóm hồi quy và giữ trạng thái RUNNING, version 1.

## Phase 7D — 2026-11-27

| Kiểm tra | Kết quả |
|---|---|
| Maven clean verify trên PostgreSQL 17 Testcontainers | 51 passed, 0 failed/errors/skipped trước và sau tích hợp |
| Typecheck và production build | Thành công. Cảnh báo kích thước JS chunk của Vite vẫn xuất hiện |
| Frontend unit | 4 passed, 0 failed/skipped. Hai bài mới kiểm tra phản hồi đến muộn và mốc monotonic |
| Lint | Exit 0, 32 warnings, giảm từ baseline 37. So nội dung cảnh báo đã bỏ vị trí dòng cho thấy không thêm cảnh báo |
| Chrome hồi quy 7A–7C | 12 passed trên hai Compose project riêng |

Sau khi gặp giới hạn subnet do các mạng QA cũ giữ địa chỉ, đã gỡ mạng và container của các project QA đã dừng trong phiên. Script mới dùng compose down ở mức project sau kiểm thử để trả subnet. Volume PostgreSQL giữ lại.

Phát hiện hai vấn đề qua kiểm thử: trình duyệt offline khiến TanStack Query tạm dừng polling mà không có lỗi HTTP, và debounce có thể tạm thời loại lựa chọn hội viên khỏi dropdown. Clock hiện dùng thêm sự kiện offline/online để báo và khóa điều khiển. Form giữ option đang chọn qua lần tải kết quả tìm kiếm.

**Tournament.** Chrome kiểm tra tạo mẫu có Level và Break, xem mẫu, sửa, sao chép, ngừng sử dụng và xóa mẫu chưa dùng. Mẫu đã có phiên trả 409 khi xóa. Sửa mẫu từ 20.000 lên 25.000 chip, SQL vẫn đọc 20.000 chip ở snapshot phiên cũ. Kiểm tra đăng ký, check-in, cập nhật chip, loại, vào lại, xóa đăng ký, đóng Buy-in, điều chỉnh, reset, lưu trữ và hủy phiên. Backend Phase5Cases tiếp tục kiểm tra giới hạn re-entry và giải phóng ghế.

**Clock.** Hai browser context đo cùng thời điểm hiển thị lệch 0 giây, với ngưỡng chấp nhận 3 giây. Chrome xác minh pause/resume lan giữa hai thiết bị, cùng version chỉ có một lệnh được ghi, các lệnh Next/Previous/Reset và reload. Đổi giờ hệ thống giả lập không làm timer nhảy. Mất mạng hiển thị thông báo và khóa lệnh. Sau restart riêng container ứng dụng, clock tiếp tục chạy với version cũ và elapsed tăng, đối chiếu cột version trong PostgreSQL. Bài backend dùng Clock có kiểm soát cho projection qua nhiều Level và Break. Hai unit test frontend xác minh mẫu cũ bị bỏ qua và tab hiển thị bù theo đồng hồ monotonic. PLAYER không thể pause bằng Space hay gọi API điều khiển.

**Kết quả và điểm.** Sau commit kết thúc giải, ngắt phản hồi rồi reload thấy finalResults. Gửi end lần hai trả 409. PostgreSQL xác nhận một audit kết thúc và một đề nghị thưởng. Phê duyệt 12,34 PTS ghi đúng một dòng ledger; yêu cầu còn chờ và bị từ chối không cộng vào số dư. Thử approve vượt số dư và tự approve trả 409. Hai ADMIN gửi approve đồng thời hoặc approve đối đầu reject có đúng một quyết định được ghi. Hai hội viên cùng 12,34 PTS có cùng rank. PLAYER bị 403 đối với điểm của người khác và API duyệt. Leaderboard không trả phone, email hoặc username.

**Bản sửa Total Stack.** Ảnh Chrome ban đầu phát hiện backend cộng chip khởi đầu lần thứ hai. Sửa TournamentSessionService ở cả danh sách, chi tiết và finalize. Chrome đối chiếu một lượt 20.000 và hai lượt 40.000. Regression Phase5Cases xác nhận bốn lượt 10.000 cộng 2.500 chip thành 42.500, cả khi phiên còn hoạt động và khi kết thúc. Snapshot đã chốt trước bản sửa giữ giá trị lịch sử. Migration V1–V11 giữ nguyên.

**Hình ảnh.** Ảnh Clock và Leaderboard sau sửa được lưu tại Backend/.local/7d-visual. Đã xem ảnh bằng mắt. Chưa có bộ ảnh baseline tiêu chuẩn trước 7D và chưa chạy so sánh từng pixel.

**Kết quả cuối.** Sau bản sửa chip, Maven 51/51 và Chrome 8/8 hồi quy, 4/4 POS, 3/3 Tournament. Các lần chạy chốt có 0 failed và 0 skipped. Bài Tournament cuối giữ request Next Level từ UI thứ hai, cho thiết bị thứ nhất gửi cùng version, rồi xác minh thiết bị thứ hai nhận 409, hiển thị thông báo tiếng Việt và đồng bộ đúng một lần chuyển level. Docker Desktop đã được khởi động lại sau khi các tiến trình QA ban đầu bị gián đoạn. Các project QA kết thúc đã gỡ container/mạng và giữ volume.

## Phase 7E — 2026-11-27

Kiểm thử với Chrome, Spring và PostgreSQL 17 trong Compose QA riêng. Chạy `./Frontend/scripts/verify-phase7.ps1 -Suite reports` từ workspace. Có thể dùng `-ReportPortOffset 1` để chạy song song suite 7E trên cổng 18080 và 15174. Cổng mặc định là 18079 và 15173.

- Maven Wrapper `clean verify` đạt 51 passed, 0 failed, 0 skipped. Bao gồm hồi quy clock, chip, bảo mật production và Flyway.
- Unit frontend đạt 7 passed, 0 failed, 0 skipped. Ba bài 7E thêm kiểm tra preset theo giờ Việt Nam, giới hạn 366 ngày, so sánh kỳ và tên tệp.
- Hồi quy Chrome 7A–7D đạt 15 passed, 0 failed, 0 skipped khi chạy lại trên các Compose project sạch. Lượt baseline đầu có 4 lỗi trong nhóm core.
- Typecheck và production build đạt. Lint còn 17 cảnh báo, từ 32 ở baseline. Cảnh báo Vite về bundle trên 500 kB vẫn xuất hiện.
- Fixture thanh toán tạo bằng API từ database QA trống. PostgreSQL đối chiếu 2 đơn đã trả, doanh số trước giảm 200.000 VND, giảm giá 15.000 VND, doanh thu 185.000 VND, AOV 92.500 VND. CASH ghi nhận 135.000 VND từ 200.000 VND tiền khách đưa, thối 65.000 VND. VietQR đã xác nhận ghi nhận 50.000 VND. Khoản chờ 50.000 VND và đơn hủy 100.000 VND hiển thị riêng. Ca mở 500.000 VND, két kỳ vọng 635.000 VND.
- Chrome chạy với timezone America/Los_Angeles. Hai giao dịch tại 2025-05-10 16:59:59 UTC và 17:00:00 UTC xuất hiện ở ngày nghiệp vụ 10 và 11 tháng 5. Kiểm tra DAY, WEEK, MONTH, kỳ rỗng, so sánh khi kỳ trước bằng 0 và range sai. Fixture thời gian lịch sử được chèn tách riêng với giao dịch trong ngày.
- Ảnh trước chỉnh sửa lưu tại `Backend/.local/7e-visual`. Đã so sánh thủ công dashboard Admin và báo cáo ở desktop. So sánh pixel tự động và baseline đa kích thước thuộc 7F.

Bốn nút đã tải tệp CSV thật trong Chrome và so khớp tên, BOM UTF-8, tiếng Việt, dấu phẩy/ngoặc kép, dòng lọc và tiền tố trung hòa công thức. CORS trả Content-Disposition cho origin đã cấu hình. Fixture tồn kho phát hiện lỗi cũ khi xuất hơn 100 sản phẩm. Sau khi sửa, CSV xuất đủ 101 dòng dữ liệu. Với 10.001 dòng, Spring trả 422 và UI hiển thị lỗi. Kiểm tra riêng bảng tồn xác nhận UNTRACKED, LOW_STOCK và OUT_OF_STOCK.

- Chrome đã xác minh ADMIN xem doanh thu, CASHIER mặc định nhận 403 và chỉ xem được sau khi cấp REPORT_VIEW. Bốn API export từ chối người chỉ có quyền xem. Sau khi thu hồi quyền trong lúc mở dashboard, số liệu cũ biến mất. PLAYER nhận 403 trên dashboard quản trị và toàn bộ báo cáo, được mở cổng chính chủ. Logout tab khác và đổi tài khoản loại bỏ cache tài chính.
- Xác nhận thêm VietQR 50.000 VND trên thiết bị A. Thiết bị B tải dashboard và thấy 235.000 VND. Kiểm tra cùng thiết bị xác nhận query dashboard đã được invalidate. Sau đóng ca, bảng hiển thị Đã chốt. SQL két kiểm đếm 635.000 VND, CASH 135.000 VND, BANK_TRANSFER 100.000 VND.
- Giải QA hoàn thành có 2 lượt, 1 người chơi duy nhất và 1 re-entry. Phiên reset được đếm riêng. Báo cáo hội viên không trả phone, email hoặc username. Sau khi duyệt 12,34 PTS, thiết bị hội viên cập nhật số dư và lịch sử; yêu cầu chờ duyệt và bị từ chối có bộ đếm riêng. PostgreSQL sổ điểm và tổng số dư cùng 12,34 PTS, chênh lệch báo cáo bằng 0.

- Cache, lỗi và hồi phục đã kiểm tra từ Chrome với HTTP 400/500, 401 trước lần refresh JWT thật, offline, phản hồi bộ lọc trả muộn và request bị giữ quá 15 giây. UI bỏ giá trị của truy vấn lỗi, cho phép thử lại, và giữ dữ liệu của bộ lọc mới khi phản hồi cũ đến.
- Checkout CASH 25.000 VND qua POS ở thiết bị A. Thiết bị B tải lại dashboard và thấy 260.000 VND. Báo cáo cùng kỳ trả 4 đơn, CASH 160.000 VND.
- Suite cuối 7E đạt 8 passed, 0 failed, 0 skipped trong khoảng 2,2 phút. Tổng hồi quy cùng Phase 7E là 23 bài Chrome đã qua. Đối chiếu OpenAPI và PostgreSQL trả 127 operation, 11 migration thành công và 27 bảng nghiệp vụ.
- Thư mục ảnh cục bộ `Backend/.local/7e-visual` có hai cặp trước/sau cho dashboard và báo cáo, cùng ảnh cổng hội viên sau tích hợp. Project Compose QA đã được dừng và container/mạng đã được gỡ. Volume vẫn được giữ.

## Phase 7F · Hồi quy cuối

Maven 51/51, unit 7/7, Chrome 24/24 (9 auth/core, 4 POS, 3 giải/điểm, 8 báo cáo). Build từ npm ci tạo lại 39 file trùng SHA-256. 64 cặp ảnh production ở 4 viewport và smoke bàn phím riêng. [Báo cáo 7F](PHASE-7F-TEST-REPORT.md).
