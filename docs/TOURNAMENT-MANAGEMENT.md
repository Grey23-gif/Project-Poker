# Thiết kế Quản lý Giải đấu (Phase 5)

PJ-Poker quản lý vận hành giải đấu Poker trực tiếp tại quán vật lý: mẫu giải đấu (`tournament_templates`), phiên giải đấu (`tournament_sessions` với `template_snapshot`), lượt tham gia (`tournament_participants`), đồng hồ (`tournament_clock_states`), tích hợp ghế bàn (`table_assignments`), đóng băng kết quả thưởng (`final_results`) và đề xuất điểm TOP. Hệ thống **không** xử lý đặt cược trực tuyến hay rút tiền thật.

## 1. Máy trạng thái Tournament Session

```mermaid
stateDiagram-v2
    [*] --> CREATED: POST /tournaments (tạo từ template active)
    CREATED --> RUNNING: POST /tournaments/{id}/clock/start
    CREATED --> CANCELLED: POST /tournaments/{id}/cancel
    CREATED --> COMPLETED: POST /tournaments/{id}/end
    RUNNING --> PAUSED: POST /tournaments/{id}/clock/pause
    PAUSED --> RUNNING: POST /tournaments/{id}/clock/resume
    RUNNING --> COMPLETED: POST /tournaments/{id}/end
    PAUSED --> COMPLETED: POST /tournaments/{id}/end
    RUNNING --> CANCELLED: POST /tournaments/{id}/cancel
    PAUSED --> CANCELLED: POST /tournaments/{id}/cancel
    COMPLETED --> COMPLETED: PointRequest TOUR_REWARD APPROVED -> set archived_at
```

### Ràng buộc chuyển trạng thái và bất biến

1. **Snapshot bất biến theo phiên**: Khi tạo phiên từ template chưa `retired`, toàn bộ cấu trúc blind/break, `startingChips`, `maxPlayers`, `buyInCloseBreakId`, `prizeConfiguration` và `background` được chuẩn hóa và sao chép vào `tournament_sessions.template_snapshot`. Sửa hoặc ngừng dùng (`retired=true`) template gốc không làm đổi phiên đang chạy hoặc đã kết thúc.
2. **Reset có lưu lịch sử**: `POST /tournaments/{id}/reset` (chỉ trước khi `FINISHED`/`COMPLETED`/`CANCELLED`) giải phóng các ghế đang gắn với phiên, sao chép trạng thái và lượt tham gia hiện hữu sang một bản ghi lịch sử `status = 'CANCELLED'`, `archived_at = now()`, `reset_from_id = session.id`, rồi đưa phiên hiện hành về `CREATED`, `entries = 0`, `unique_players = 0`, `remaining = 0`, `buy_in_closed_at = NULL`, đồng hồ về level đầu tiên.
3. **Bất biến thống kê**: Trong toàn bộ vòng đời và khi điều chỉnh thủ công (`POST /tournaments/{id}/statistics-adjustments`), luôn giữ `0 <= remaining <= unique_players <= entries` (`422` nếu vi phạm), mọi thay đổi ghi `before`/`after`/`reason` vào `audit_logs` để truy xuất qua `GET /tournaments/{id}/history`.
4. **Trigger bất biến DB (`V10`)**: `immutable_finalized_tournament` cấm xóa phiên `FINISHED`/`COMPLETED`/`CANCELLED`, cấm sửa `archived_at IS NOT NULL`, và cấm thay đổi `status`/`entries`/`unique_players`/`remaining`/`final_results`/`template_snapshot` sau khi kết thúc.

## 2. Tham gia giải đấu & Tích hợp xếp ghế

- **`BUY_IN`**: Mỗi hội viên chỉ được đăng ký tối đa 1 lượt `BUY_IN` trong cùng phiên (`409` nếu trùng). Yêu cầu phiên đang mở (`CREATED`/`PAUSED`/`RUNNING`), `buy_in_closed = false`, `remaining < maxPlayers`, và tài khoản `users.active AND player_profiles.active`.
- **`RE_ENTRY`**: Chỉ cho phép khi hội viên đã từng tham gia phiên nhưng **tất cả** các lượt trước đều đã bị loại (`uq_active_participant`), chưa vượt `rebuyLimit` (nếu cấu hình), và Buy-in chưa đóng. `RE_ENTRY` tăng `entries` và `remaining` thêm 1, **không** tăng `unique_players`.
- **Tích hợp `SeatAssignmentService`**:
  - Có thể truyền `tableId + seatNumber` khi đăng ký (`POST /tournaments/{sessionId}/participants`).
  - Thứ tự khóa chuẩn: `tournament_sessions FOR UPDATE` → `tournament_participants` → `SeatAssignmentService` (`poker_tables` → `player_profiles`). Rollback toàn bộ nếu trùng ghế hoặc vi phạm quy tắc giải.
  - Khi loại hội viên (`eliminate`), reset, cancel hoặc `end`, `SeatAssignmentService.releaseIfActive(...)` chỉ trả `seat_assignment_id` thuộc đúng lượt tham gia đó nếu ghế vẫn chưa trả (`released_at IS NULL`); nếu thu ngân đã trả ghế thủ công trước đó thì không lỗi và không động vào ghế khác.

## 3. Sequence Diagram — End Tournament & Tạo Đề xuất Thưởng

```mermaid
sequenceDiagram
    participant Staff as Cashier / Admin
    participant Svc as TournamentSessionService
    participant Clk as TournamentClockService
    participant Seat as SeatAssignmentService
    participant Pts as PointService
    participant DB as PostgreSQL

    Staff->>Svc: POST /tournaments/{id}/end {rankAssignments?}
    Svc->>DB: SELECT ... FROM tournament_sessions WHERE id=? FOR UPDATE
    alt Đã FINISHED / COMPLETED / CANCELLED
        Svc-->>Staff: 409 CONFLICT
    else Hợp lệ
        Svc->>Clk: Dừng đồng hồ (running_since = NULL)
        Svc->>Seat: releaseIfActive() cho các ghế còn gắn phiên
        Svc->>Svc: Tính pool & payouts bằng PrizeCalculator (đơn vị 0.01 PTS)
        Svc->>DB: UPDATE tournament_sessions SET status='COMPLETED', final_results=jsonb, ended_at=now
        opt Có winner nhận thưởng
            Svc->>Pts: createSystemTourRewardRequest() -> INSERT point_requests(status='PENDING', system_generated=true) + items
        end
        Svc->>DB: INSERT audit_logs ('TOURNAMENT_COMPLETED', 'POINT_REQUEST_CREATED')
        Svc-->>Staff: 200 SessionDetail (finalResults + rewardRequest)
    end
```
