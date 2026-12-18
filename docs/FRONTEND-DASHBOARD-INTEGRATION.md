# Tích hợp dashboard Phase 7E

| Khu vực | Dữ liệu Spring |
|---|---|
| Tổng quan · doanh thu hôm nay | `todayRevenue`, `todayOrderCount`, `todayComparison` |
| Tổng quan · kỳ mặc định 7 ngày | `periodRevenue`, `periodOrderCount`, `averageOrderValue`, `revenueTrend`, `cashRevenue`, `bankRevenue`, `revenueByPaymentMethod` |
| Tổng quan · hội viên và giải | `totalMembers`, `activeMembers`, `memberGrowth`, `totalTournaments`, `activeTournaments`, `tournamentStatistics`, `runningTournament` |
| Tổng quan · vận hành | `activeShift`, `activeTableCount`, `totalTableCount`, `occupiedSeatsCount`, `totalCapacitySeats`, `lowStockCount`, `pendingPointRequestCount` |
| Tổng quan · lịch sử gần đây | `recentOrders`, `pendingPointRequests` |
| Cổng hội viên | `fullName`, `memberCode`, `balance`, `tier`, `leaderboardRank`, `totalToursPlayed`, `toursWon`, `winRatePercent`, `runningTournament`, `participatedTournaments`, `recentTransactions` |

Tổng quan đọc một snapshot từ `GET /dashboard`. Bảng hạng gọn lấy `GET /leaderboard` theo quyền hiện có. Mở hóa đơn lấy chi tiết thực qua `GET /orders/{id}` khi có `POS_ORDER`. Số bàn hoạt động là số bàn được bật. Tỷ lệ sử dụng đọc từ ghế đang dùng và sức chứa.

Cổng hội viên mặc định dùng một snapshot chính chủ từ `GET /dashboard/player`. Nút Lịch sử đầy đủ dùng API riêng của Phase 7D để xem từng lần tham gia, có cả Buy-in và Re-entry. Bảng vinh danh giữ API `GET /leaderboard/me` khi mở bằng tài khoản hội viên. Sổ điểm đầy đủ vẫn dùng luồng 7D.

Dashboard và báo cáo đã bỏ các import fixture từ `initialData`, `posStore` và `shiftStore`. Dữ liệu tiền và điểm không đọc từ localStorage. Các file store/mock legacy và màn hình modal legacy chưa dùng còn trong cây source để xử lý trong 7F. Không nhập dữ liệu legacy vào PostgreSQL.
