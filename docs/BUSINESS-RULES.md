# Nghiệp vụ đối chiếu từ frontend

| Nguồn trong Frontend/src | Quy tắc và hệ quả |
|---|---|
| `stores/authStore.ts`, `features/auth`, `routes/AppRoutes.tsx`, `mocks/initialData.ts` | Một tài khoản có một vai trò và trạng thái `ACTIVE`/`INACTIVE`. Quyền sửa ma trận quyền và các hành động chỉ dành cho Admin cần kiểm tra ở service. |
| `stores/posStore.ts`, `features/pos`, `components/shared/VietQRModal.tsx`, `ReceiptModal.tsx` | Giỏ chứa sản phẩm, số lượng và ghi chú. Checkout lấy snapshot tên và giá. Giảm 0–100%, tiền giảm làm tròn `HALF_UP` tới VND. Cash phải nhận `>= total` và trả tiền thừa; Bank Transfer tạo trạng thái chờ `PENDING_PAYMENT`, chỉ chốt khi xác nhận thủ công (`PAYMENT_CONFIRM`). |
| `stores/shiftStore.ts`, `features/shifts` | Cả quán chỉ có một ca mở tại một thời điểm (`uq_single_open_shift`). Mở ca ghi mẫu, thu ngân từ principal và tiền đầu ca (`>= 0`). Kết ca tính tổng đơn `PAID`/`COMPLETED` trong ca, đối soát tiền mặt (`openingCash + cashSales`, không tính chuyển khoản). Ca qua đêm giữ `business_date` theo ngày mở (`Asia/Ho_Chi_Minh`). |
| `stores/tournamentStore.ts`, `tournamentTemplateStore.ts`, `tournamentSessionStore.ts` | Tạo phiên sao chụp mẫu và bắt đầu `PAUSED` tại level đầu. Resume/pause và chuyển level tác động riêng từng phiên. |
| `utils/tournamentRuntime.ts`, `tournamentStatistics.ts` | Đồng hồ dựa vào mốc thời gian và thời lượng còn lại. `remaining ≤ uniquePlayers ≤ entries`. |
| `utils/tournamentPrizes.ts`, `tournamentFinalization.ts` | Quỹ bằng `GTD + max(0, entries − threshold) × điểm mỗi lượt vượt ngưỡng`. Chia đơn vị 0,01 điểm. |
| `stores/pointsStore.ts`, `utils/tournamentRewards.ts` | Yêu cầu thủ công có thể cộng/trừ. `PENDING` chưa đổi số dư. Chỉ Admin duyệt/từ chối. Số dư sau phạt chặn ở 0. |
| `features/reports`, `features/dashboard` | Tách doanh thu tiền mặt/chuyển khoản, đơn hủy, ca, sản phẩm và thu ngân theo khoảng ngày nghiệp vụ (`Asia/Ho_Chi_Minh`). |
| `utils/tournamentBackgrounds.ts` | Ảnh JPEG/PNG/WebP tối đa 8 MB, 50 MP, overlay 0–95%. |

## Quy tắc đã chốt ở Phase 2, Phase 3 & Phase 4

1. **Quản lý tài khoản & hội viên**: Username và email duy nhất không phân biệt hoa thường. Tài khoản `PLAYER` có hồ sơ `player_profiles` đi kèm, trạng thái hiệu lực là `users.active AND player_profiles.active`. Không sửa `balance` trực tiếp, không xóa tài khoản/hội viên.
2. **Danh mục, sản phẩm & tồn kho**: Danh mục quản lý động trong `categories`; chỉ gán sản phẩm vào danh mục `active`. SKU (`uq_product_code_ci`) và mã bàn (`uq_poker_table_label_ci`) duy nhất không phân biệt hoa thường. Sản phẩm tạo với `trackInventory=false` có `stock=NULL` (không bị trừ kho và không ghi ledger giả khi bán); sản phẩm theo dõi tồn kho bắt đầu `0`, mọi biến động đi qua `/inventory/*` hoặc `POS_SALE` khi checkout/xác nhận thanh toán, không âm kho, lịch sử `inventory_transactions` bất biến. Không xóa danh mục/sản phẩm/bàn đang được tham chiếu lịch sử.
3. **Ca làm việc & POS (Phase 4)**:
   - Không cho phép checkout hoặc xác nhận thanh toán nếu không có ca đang mở.
   - Không tự ý hủy đơn chưa thanh toán khi đóng ca; chặn đóng ca nếu còn đơn `PENDING_PAYMENT` thuộc ca.
   - Thu ngân (`POS_ORDER`) áp dụng giảm giá tối đa `15%` (theo 4 mức `0/5/10/15%` trên POS UI); giảm `> 15%` bắt buộc quyền `POS_DISCOUNT`.
   - Nếu giá catalog thay đổi khi đơn còn `DRAFT`, từ chối checkout (`409`) cho đến khi đơn làm mới giá (`/refresh-prices`); hóa đơn đã `PAID`/`COMPLETED` bất biến.
   - Không cho phép hủy đơn đã `PAID`/`COMPLETED` (`409`) vì quy trình hoàn tiền và hoàn kho sau kết ca chưa mở.
4. **Xếp ghế bàn Poker (Phase 4)**:
   - `table_assignments` độc lập với Tournament Lifecycle nên hỗ trợ gán, chuyển và trả ghế vật lý. Giữ nguyên assumption một hội viên chỉ giữ một ghế hoạt động tại một thời điểm (`uq_seated_player`).
5. **Giải đấu, Đồng hồ & Điểm hội viên (Phase 5)**:
   - Template lưu `configuration` JSONB chuẩn hóa (`LEVEL`/`BREAK`, `bigBlind >= smallBlind > 0`, `buyInCloseBreakId`, tổng `positions.percentage == 100.00%`); mọi phiên mới sao chụp bất biến sang `template_snapshot` và bắt đầu ở `CREATED` (tại level đầu tiên, đồng hồ dừng). Sửa/nghỉ template không ảnh hưởng phiên đã tạo; không xóa được template đã có phiên tham chiếu (`409`).
   - `BUY_IN` mỗi hội viên 1 lượt/phiên; `RE_ENTRY` chỉ sau khi bị loại hết mọi lượt đang chơi và chưa vượt `rebuyLimit`; Buy-in đóng vĩnh viễn khi vượt break đóng buy-in hoặc gọi `/close-buy-in`.
   - Loại người chơi hoặc reset/cancel/end giải chỉ tự động trả `seat_assignment_id` thuộc đúng participant đó nếu ghế vẫn chưa trả (`released_at IS NULL`); không lỗi nếu thu ngân đã trả ghế trước đó và không đụng ghế khác.
   - `End Tournament` tính quỹ thưởng theo `GTD + max(0, entries - threshold) × additionalPerEntry`, phân bổ largest remainder tới `0.01 PTS` (tie ưu tiên TOP cao hơn), đóng băng `final_results`, chuyển `status = 'COMPLETED'`, và tự động tạo tối đa 1 batch `PENDING` `TOUR_REWARD` (`uq_session_reward`).
   - Yêu cầu điểm `PENDING` chưa cộng/trừ số dư; yêu cầu thủ công bị chặn tự duyệt (`requester_id != reviewer_id`). Phê duyệt khóa theo thứ tự `point_requests -> tournament_sessions -> player_profiles (UUID ASC)`, bảo vệ **không âm số dư** (từ chối `409` và rollback toàn batch nếu `PENALTY` làm `balance < 0` để giữ toàn vẹn `SUM(approved) == balance`).
   - Bảng xếp hạng (`GET /leaderboard`) tính từ dữ liệu đã duyệt, xử lý đồng hạng (`RANK()`), phân hạng `BRONZE/SILVER/GOLD/PLATINUM/DIAMOND`, không lộ `phone`/`email`/`username`.
6. **Báo cáo, Dashboard & Xuất CSV (Phase 6)**:
   - Nguồn doanh thu duy nhất: `o.status IN ('PAID','COMPLETED') AND p.status = 'CONFIRMED'` lọc theo `COALESCE(p.confirmed_at, o.paid_at, p.created_at, o.created_at)` trên khoảng nửa mở `[fromDate, toDate+1)` theo `Asia/Ho_Chi_Minh`. Không tính `DRAFT`, `PENDING_PAYMENT`, `CANCELLED`, `openingCash` hay tiền thừa.
   - Phân bổ giảm giá cấp đơn về từng `order_items` bằng largest-remainder `+1 VND` bảo đảm `SUM(category.netRevenue) == SUM(product.netRevenue) == netRevenue`; sử dụng snapshot `product_name` và `unit_price` trong `order_items` (giới hạn: danh mục hiện hành vì `order_items` chưa snapshot `category_code`).
   - Sản phẩm `trackInventory=false` (`stock IS NULL`) phân loại `UNTRACKED`, không tính `OUT_OF_STOCK`/`LOW_STOCK`; báo cáo giải đấu tách riêng `resetHistorySessions` (`reset_from_id IS NOT NULL`) khỏi `totalSessions`/`entries`, không quy đổi chip/PTS ra VND.
   - Quyền xem (`REPORT_VIEW`, `!PLAYER`) tách khỏi quyền xuất CSV (`REPORT_EXPORT`), phạm vi ngày tối đa `366` ngày, export tối đa `10,000` dòng kèm UTF-8 BOM & trung hòa công thức CSV (`=`, `+`, `-`, `@`, `\t`, `\r`).

## Giả định cần chốt cho các phase sau

1. Khi mở rộng nhiều quán, khóa duy nhất `uq_single_open_shift` và `uq_seated_player` cần thêm `venue_id`.
2. Chính sách hoàn tiền / hoàn kho cho đơn đã thanh toán (sau kết ca và hàng tiêu thụ ngay) cần chốt trước khi mở tính năng refund.
3. Khách vãng lai đăng ký giải đấu hiện yêu cầu có tài khoản/hồ sơ `PLAYER` đang hoạt động trước khi xếp ghế hoặc nhận điểm.
4. Upload file nhị phân cho ảnh nền giải đấu chưa mở endpoint multipart riêng ở Phase 5 (hiện nhận `imageUrl` HTTP(S)/relative + `overlayOpacity` `0..95` trong cấu hình template).

## Hủy đăng ký nhầm · UAT 28/11/2026

DELETE participant hiện hủy mềm một lượt với TOUR_OPERATE và reason. Trước Start cho hủy lượt chưa bị loại. Trong RUNNING/PAUSED chỉ hủy khi chưa check-in, chip chưa đổi, không có audit chỉnh participant và phiên chưa có yêu cầu thưởng. Trạng thái FINISHED/CANCELLED bị chặn. Bản ghi hủy không tính vào lượt Buy, Re-entry limit, điểm và báo cáo. Các điều kiện này cập nhật quy tắc chỉ xóa trước Start của API cũ.
