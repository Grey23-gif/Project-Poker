# Thiết kế Tournament Clock & Xử lý Concurrency (Phase 5)

## 1. Nguyên lý tính toán theo mốc thời gian (Zero In-Memory Timer)

Đồng hồ giải đấu hoàn toàn không dùng `ScheduledExecutorService`, vòng lặp `while` hay cập nhật DB mỗi giây. Toàn bộ trạng thái được lưu trên `tournament_clock_states`:

- `stage_index`: Chỉ số giai đoạn hiện hành trong `template_snapshot.structure.stages`.
- `remaining_seconds`: Số giây còn lại tại thời điểm đồng bộ gần nhất (`last_synced_at` / `running_since`).
- `elapsed_seconds`: Tổng thời gian thực đã chạy tích lũy trước mốc `running_since`.
- `running_since`: Mốc UTC bắt đầu chạy liên tục; bằng `NULL` khi `CREATED`, `PAUSED`, `COMPLETED` hoặc `CANCELLED`.
- `version`: Bộ đếm optimistic locking cho mọi lệnh điều khiển đồng hồ.

Khi client gọi `GET /api/v1/tournaments/{id}/clock`, backend tiêm bean `java.time.Clock` để chiếu (`project`) thời gian thực tại `now = clock.instant()` qua nhiều level và break mà **không ghi DB**:

1. Nếu `status = 'RUNNING'` và `running_since != NULL`, tính `delta = max(0, now - running_since)`.
2. Nếu `delta < remaining_seconds`: giảm `remaining_seconds -= delta`, tăng `elapsed_seconds += delta`.
3. Nếu `delta >= remaining_seconds`: trừ hết phần còn lại của stage hiện hành, tiến qua các stage kế tiếp trong `template_snapshot`, tự động chốt mốc `buy_in_closed_at` tại đúng thời điểm vượt qua `buyInCloseBreakId` (hoặc `registrationEndStageId`), dừng sạch tại cuối stage cuối (`STAGE_END`, `remainingSeconds = 0`).
4. Khi backend **restart** hoặc container khởi động lại sau khoảng thời gian dài, DB vẫn giữ `running_since`, nên request đầu tiên lập tức chiếu đúng stage và số giây còn lại.
5. Khi có lệnh ghi (`pause`, `next-level`, `previous-level`, `reset-level`, `register`, `close-buy-in`), `syncLockedClock` tính bước chuyển tương tự bên trong `@Transactional` và chốt trạng thái mới xuống DB.

## 2. Optimistic Locking & Row-Locking chống Race Condition

Mọi endpoint điều khiển (`start`, `pause`, `resume`, `next-level`, `previous-level`, `reset-level`) bắt buộc nhận `version` hiện tại trong payload:

1. Khóa `tournament_sessions FOR UPDATE`.
2. Khóa `tournament_clock_states FOR UPDATE`.
3. So sánh `clockRow.version() == input.version()`. Nếu lệch, ném `409 CONFLICT` (`Tournament clock state changed concurrently; refresh and retry`).
4. Cập nhật trạng thái mới và tăng `version = version + 1`, trả `ClockView` kèm `serverTime` và `version` mới.

### Sequence Diagram — Concurrent Pause / Next-Level

```mermaid
sequenceDiagram
    participant C1 as Client A (v=3)
    participant C2 as Client B (v=3)
    participant S as TournamentClockService
    participant DB as PostgreSQL

    par Hai request cùng version=3 tới đồng thời
        C1->>S: POST /clock/pause {version: 3}
        C2->>S: POST /clock/next-level {version: 3}
    end
    S->>DB: Thread A: SELECT ... FROM tournament_sessions/clock FOR UPDATE
    Note over DB: Thread B chờ lock trên cùng row
    S->>DB: Thread A kiểm v==3 OK -> UPDATE remaining, running_since=NULL, version=4 -> COMMIT
    S-->>C1: 200 OK (version=4, status=PAUSED)
    DB-->>S: Thread B nhận lock với row version=4
    S->>S: Thread B kiểm 4 != 3 -> Throw ConflictException
    S-->>C2: 409 CONFLICT (dữ liệu đã thay đổi)
```
