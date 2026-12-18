# Thiết kế Giao dịch Điểm & Bảng xếp hạng (Phase 5)

## 1. Quy trình Đề xuất, Duyệt Điểm & Sổ cái Bất biến

Toàn bộ biến động điểm của hội viên đi qua 3 bảng nối tiếp nhau trong PostgreSQL:

1. **`point_requests`** (`kind`: `MANUAL_BONUS`, `EVENT`, `PENALTY`, `TOUR_REWARD`; `status`: `PENDING` → `APPROVED` | `REJECTED`).
2. **`point_request_items`** (chi tiết từng người chơi nhận `amount`, kèm `top_rank` 1..20 nếu là `TOUR_REWARD`).
3. **`point_transactions`** (`request_item_id PK FK`, `balance_after >= 0`, `created_at`).

### Bất biến dữ liệu và Kiểm soát đặc quyền

- **Không cộng điểm khi chưa duyệt**: Tạo yêu cầu `PENDING` không đụng vào `player_profiles.balance` hay `point_transactions`.
- **Ngăn tự duyệt yêu cầu thủ công**: Với các đề xuất thủ công tạo qua `POST /point-requests` (`system_generated = false`), người tạo (`requester_id`) bị từ chối (`409`) nếu tự gọi `/approve` hoặc `/reject` cho chính yêu cầu của mình. Các batch `TOUR_REWARD` sinh tự động khi `End Tournament` (`system_generated = true`) vẫn do `ADMIN` có `POINT_APPROVE` rà soát và duyệt.
- **Bảo vệ số dư không âm (`Negative Balance Protection`)**: `PENALTY` yêu cầu `amount < 0`; `MANUAL_BONUS`, `EVENT`, `TOUR_REWARD` yêu cầu `amount > 0`. Khi duyệt, service kiểm tra `balance + amount >= 0` cho từng item; nếu bị âm, ném `409 ConflictException` và **rollback toàn bộ transaction**, bảo đảm `SUM(approved amounts) == player_profiles.balance`.
- **Chống thưởng trùng giải đấu**: Partial unique index `uq_session_reward ON point_requests(session_id) WHERE session_id IS NOT NULL AND status IN ('PENDING','APPROVED')` bảo đảm mỗi phiên chỉ có tối đa 1 batch `TOUR_REWARD` đang chờ hoặc đã duyệt (chỉ cho phép đề xuất lại sau khi batch cũ bị `REJECTED`).
- **Trigger bất biến DB (`V5` + `V10`)**:
  - `immutable_review` (`V5`): Chặn sửa/xóa `point_requests` khi `status <> 'PENDING'`.
  - `immutable_point_request_items` (`V10`): Chặn chèn/sửa/xóa `point_request_items` khi request cha không còn `PENDING`.
  - `immutable_point_transaction` (`V10`): Chặn `UPDATE`/`DELETE` trên `point_transactions`.

## 2. Thứ tự khóa & Rollback khi Duyệt Điểm

Thứ tự khóa cứng khi duyệt `POST /point-requests/{id}/approve`:

`point_requests (FOR UPDATE)` → `tournament_sessions (FOR UPDATE nếu session_id != NULL)` → `player_profiles (FOR UPDATE theo thứ tự user_id ASC)` → `SecurityAudit`.

### Sequence Diagram — Duyệt Điểm & Bảo vệ Concurrency

```mermaid
sequenceDiagram
    participant A as Admin (POINT_APPROVE)
    participant PS as PointService
    participant DB as PostgreSQL

    A->>PS: POST /point-requests/{id}/approve
    PS->>DB: SELECT ... FROM point_requests WHERE id=? FOR UPDATE
    alt status != PENDING hoặc vi phạm self-approval
        PS-->>A: 409 CONFLICT
    else Hợp lệ
        opt session_id != null
            PS->>DB: SELECT status, archived_at FROM tournament_sessions WHERE id=? FOR UPDATE
        end
        PS->>DB: SELECT ... FROM point_request_items WHERE request_id=? ORDER BY player_id ASC
        PS->>DB: SELECT ... FROM player_profiles WHERE user_id=? FOR UPDATE OF p (từng player theo UUID tăng dần)
        alt Kiểm tra item bất kỳ bị âm số dư hoặc tài khoản inactive
            PS-->>DB: Throw ConflictException -> ROLLBACK toàn bộ batch
            PS-->>A: 409 CONFLICT
        else Tất cả hợp lệ
            PS->>DB: UPDATE player_profiles SET balance = balance + amount
            PS->>DB: INSERT INTO point_transactions(request_item_id, balance_after)
            PS->>DB: UPDATE point_requests SET status='APPROVED', reviewer_id=?, reviewed_at=now()
            opt session_id != null
                PS->>DB: UPDATE tournament_sessions SET archived_at = now()
            end
            PS->>DB: INSERT audit_logs('POINT_REQUEST_APPROVED')
            PS-->>A: 200 PointRequestDetail
        end
    end
```

### Sequence Diagram — Rollback khi Penalty vượt số dư

```mermaid
sequenceDiagram
    participant C as Cashier
    participant A as Admin
    participant PS as PointService
    participant DB as PostgreSQL

    C->>PS: POST /point-requests {kind: 'PENALTY', playerId, amount: -600} (balance hiện có = 500)
    PS-->>C: 201 PENDING (balance vẫn = 500)
    A->>PS: POST /point-requests/{id}/approve
    PS->>DB: BEGIN TX & Lock request, player_profiles (balance=500)
    PS->>PS: 500 + (-600) = -100 < 0 -> Throw ConflictException
    PS->>DB: ROLLBACK
    Note over DB: balance vẫn 500, 0 row trong point_transactions, request vẫn PENDING
    PS-->>A: 409 CONFLICT
```

## 3. Bảng xếp hạng (`Leaderboard`) & Privacy

- Tính trực tiếp từ SQL CTE trên `player_profiles`, `users` (`active = true`), `tournament_participants` và `point_request_items` (`status = 'APPROVED'`). Yêu cầu `PENDING` hay `REJECTED` hoàn toàn không ảnh hưởng BXH.
- Xếp hạng bằng `RANK() OVER (ORDER BY p.balance DESC, COALESCE(w.tours_won, 0) DESC)` — hai người chơi bằng điểm và số lần vô địch cùng chia sẻ một thứ hạng, sắp xếp phân trang ổn định theo `player_id ASC`.
- Phân hạng (`tier`): `BRONZE` (`< 3,000`), `SILVER` (`>= 3,000`), `GOLD` (`>= 6,000`), `PLATINUM` (`>= 10,000`), `DIAMOND` (`>= 15,000`).
- **Bảo vệ dữ liệu cá nhân**: Response công khai chỉ trả `rank, playerId, memberCode, fullName, avatarUrl, balance, tier, toursWon, totalToursPlayed`; **không** trả `phone`, `email` hay `username`. Hội viên xem lịch sử giao dịch của riêng mình qua `GET /me/point-transactions` hoặc `GET /players/{ownId}/points` (`403` nếu truy vấn người chơi khác).
