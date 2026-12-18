# Báo cáo Kiểm thử Phase 5 — Tournament Management & Player Points

Ngày cập nhật: 2026-11-26  
Cơ sở kiểm chứng: `D:\PJ-Poker\Backend` (`.\mvnw.cmd clean verify` chạy sau lần chỉnh sửa code/test cuối cùng lúc `16:12:11+07:00`).

## 1. Tổng hợp kết quả tự động (`.\mvnw.cmd clean verify`)

Toàn bộ bộ test chạy trên PostgreSQL 17 qua Testcontainers với Flyway `V1`–`V10`:

| Bộ test | Số test | Passed | Failed | Skipped | Ghi chú phạm vi |
|---|---:|---:|---:|---:|---|
| `AuthIntegrationTest` (`CoreApiCases` + `Phase4Cases` + `Phase5Cases`) | 29 | 29 | 0 | 0 | Phase 2 Auth/RBAC, Phase 3 Core, Phase 4 POS/Shift/Seat, Phase 5 Templates/Sessions/Clock/Participants/Finalize/Points/Leaderboard |
| `FoundationTest` | 5 | 5 | 0 | 0 | Migrate sạch `V1`–`V10`, nâng cấp `V6 -> V8 -> V9 -> V10` giữ dữ liệu mẫu, 27 bảng, trigger bất biến `V9`/`V10`, `401` vs `403` (`/tournaments` vs `/reports/revenue`) |
| `CoreQueriesTest` | 3 | 3 | 0 | 0 | Pagination, allowlist sort, SQL filter builder |
| `ExceptionHandlerTest` | 2 | 2 | 0 | 0 | Bean validation & JSON unknown-property rejection (`400`) |
| `PosPricingTest` | 2 | 2 | 0 | 0 | Giảm giá VND làm tròn `HALF_UP` & biên đầu vào |
| `TournamentMathTest` | 3 | 3 | 0 | 0 | `PrizeCalculator` (`0.01 PTS` + largest remainder + tie), validate cấu trúc blind/break, `TournamentClockService.project(...)` qua nhiều stage/break & `buy_in_closed_at` |
| **Tổng cộng** | **44** | **44** | **0** | **0** | `BUILD SUCCESS`, tạo `target/pokercafe-0.1.0.jar` (`02:57 min`) |

## 2. Danh sách test case Phase 5 đã xác minh

1. **Unit tests (`TournamentMathTest`)**:
   - Tính tổng quỹ điểm `GTD + max(0, entries - threshold) × additionalPerEntry`, chia `largest remainder` theo đơn vị `0.01 PTS` và ưu tiên TOP cao hơn khi dư đồng phần (`10.01` chia `50%/50%` → `5.01` và `5.00`).
   - Từ chối phần trăm giải thưởng không cộng đủ `100.00%`, `bigBlind < smallBlind`, hoặc `buyInCloseBreakId` trỏ tới stage không tồn tại (`BusinessException`).
   - Kiểm chứng chiếu thời gian đồng hồ (`TournamentClockService.project`) nhảy qua `LEVEL` + `BREAK` sau khoảng thời gian trôi qua (`+210s` → sang `Level 2`, chốt `buyInClosedAt` tại giây `180`) và dừng ở cuối stage cuối (`STAGE_END`, `0s` còn lại).
2. **Integration, Security & Concurrency (`Phase5Cases`)**:
   - `tournamentTemplatesAndSnapshotIsolation`: RBAC (`PLAYER`/`CASHIER` bị `403`, `ADMIN` toàn quyền), validate `422`/`400`, `copy`, `retire`, chặn xóa khi đã có phiên (`409`), cho phép xóa template chưa dùng (`204`), cô lập `template_snapshot` khi template gốc bị sửa/nghỉ, chặn tạo phiên từ template đã `retired` (`409`).
   - `tournamentSessionLifecycleParticipantsAndSeatIntegration`: đăng ký `BUY_IN` kèm ghế `SeatAssignmentService`, chặn `BUY_IN` trùng & `RE_ENTRY` khi chưa bị loại (`409`), loại người chơi thành công kể cả khi ghế đã được thu ngân trả thủ công trước đó hoặc tự động trả đúng ghế đang mở mà không đụng ghế khác, thực thi `rebuyLimit`, điều chỉnh thống kê + chặn vi phạm bất biến `remaining > uniquePlayers` (`422`), truy vấn `/history` và `reset` giữ bản ghi lịch sử `CANCELLED` (`archived=true`).
   - `tournamentClockTimeProjectionAndConcurrency`: `start` → tiến `MutableClock` `+130s` vượt qua `Break 1` để tự chốt đóng Buy-in (cấm đăng ký trễ `409`), `pause` giữ nguyên thời gian khi đồng hồ tiếp tục trôi, từ chối version cũ (`409`), và dùng `CyclicBarrier(2)` bắn song song 2 lệnh `next-level` cùng version → đúng `1` lệnh `200` và `1` lệnh `409`.
   - `tournamentFinalizePrizesRewardsAndImmutability`: `end` tính thưởng chính xác (`20 + 2*10 = 40.00 PTS` → `24.00 / 12.00 / 4.00`), chặn `end` lần hai (`409`), chặn sửa thống kê sau khi kết thúc (`409`), chặn tạo trùng `TOUR_REWARD` (`uq_session_reward`), từ chối batch tự động rồi tạo batch thủ công thay thế theo snapshot, duyệt thành công và ghi nhận `archived_at` + số dư các người chơi.
   - `pointRequestsSelfApprovalNegativeBalanceRollbackAndConcurrency`: kiểm tra dấu `amount` (`422`), **chặn tự phê duyệt** yêu cầu thủ công (Admin1 tạo → Admin1 duyệt bị `409`, Cashier bị `403`, Admin2 duyệt được `200`), **rollback khi `PENALTY` làm âm số dư** (`500 - 600` → `409`, số dư vẫn `500`, 0 ledger row), dùng `CyclicBarrier(4)` bắn đồng thời 4 request `/approve` → chỉ `1` request `200`, `3` request `409`, số dư cộng đúng 1 lần.
   - `leaderboardPrivacyTieHandlingAndOwnership`: đề xuất `PENDING` không tác động điểm/BXH, đồng hạng (`RANK()`) và tier (`PLATINUM`/`SILVER`), response BXH không chứa `phone`/`email`/`username`, kiểm tra ownership `PLAYER` trên `/players/{id}/points`, `/me/point-transactions`, `/leaderboard/me`, `/players/{id}/tournaments` (`403` IDOR chéo).
3. **Database Migration & Triggers (`FoundationTest`)**:
   - Xác minh `V6 -> V8 -> V9 -> V10` nâng cấp trọn vẹn dữ liệu mẫu (`tournament_templates`, `tournament_sessions` được backfill `code` & `name`).
   - Trigger `immutable_finalized_tournament`, `immutable_point_request_items`, `immutable_point_transaction` từ chối sửa/xóa bản ghi đã chốt với `SQLSTATE 23514`.

## 3. Kiểm chứng Runtime qua Docker Compose (`dev` & `prod`), Restart & PostgreSQL

Thực thi kịch bản kiểm thử HTTP đầu-cuối trên stack Docker Compose cô lập `pjpoker_p5test` (`PORT=18080`, PostgreSQL 17, mật khẩu & khóa JWT sinh ngẫu nhiên trong phiên bộ nhớ, dọn sạch bằng `docker compose -p pjpoker_p5test down -v` sau khi xong mà không chạm dữ liệu khác):

| Hạng mục kiểm chứng | Kết quả quan sát thực tế |
|---|---|
| Khởi động stack `dev` + Swagger/OpenAPI | `GET /actuator/health` → `200 UP`, `/swagger-ui/index.html` → `200`, `/v3/api-docs` → `200` |
| Template, Copy, Delete unused & **Snapshot Integrity** | Tạo template `maxPlayers=9, GTD=20.00`, tạo session `TOUR-261126-0001`, sửa template gốc sang `maxPlayers=27, GTD=999.00` → `GET /tournaments/{id}` vẫn giữ nguyên snapshot `maxPlayers=9, GTD=20.00` |
| **Tournament Clock qua Restart Container** (`docker compose restart app`, giữ nguyên DB & volume) | Trước restart: `status=RUNNING, stage=0, elapsed=4s, rem=296s, version=3`. Sau khi chỉ restart container `app` và `/actuator/health` `UP`: `status=RUNNING, stage=0, elapsed=22s, rem=278s, version=3`; lệnh dùng version cũ bị từ chối `409` |
| Participants, Seat Integration, Close Buy-in | `BUY_IN` P1/P2 kèm ghế bàn + P3; loại P3 → `RE_ENTRY` P3 → loại P2 → `close-buy-in`; sau kết thúc không còn ghế mở (`open_seats = 0`) |
| **End Tournament & Chống trùng Reward** | `POST /tournaments/{id}/end` trả `COMPLETED`, `totalPrizePoints=40.00` và sinh `PENDING TOUR_REWARD`; gọi `/end` lần 2 → `409`; tạo trùng `POST /point-requests` (`TOUR_REWARD`) cho phiên → `409` |
| **Point Approval, Rollback, Leaderboard & IDOR** | Trước duyệt số dư `0.00`; duyệt `TOUR_REWARD` (`24/12/4`) & `MANUAL_BONUS (+100)`; Cashier tự duyệt bị `403`; Admin tự duyệt request thủ công bị `409`; `PENALTY (-999)` vượt số dư bị `409` & rollback; Leaderboard hiển thị `P1=124.00 (rank=1), P2=12.00 (rank=2), P3=4.00 (rank=3)`, ẩn PII (`phone`/`email`/`username`), `/leaderboard/me` & `/me/point-transactions` → `200`, truy cập chéo `/players/{other}/points` → `403` |
| **Đối chiếu trực tiếp PostgreSQL (`psql`)** | `tournament_sessions`: `TOUR-261126-0001 \| COMPLETED \| entries=4 \| unique_players=3 \| remaining=2 \| archived=t`; `tournament_clock_states`: `stage_index=0 \| elapsed_seconds=22 \| still_running=f \| version=4`; `open_seats=0`; `point_requests`: `APPROVED MANUAL_BONUS (1)`, `APPROVED TOUR_REWARD (1)`, `PENDING MANUAL_BONUS (1)`, `PENDING PENALTY (1)`; `sum(player_profiles.balance) = sum(point_transactions ledger) = 140.00` (4 rows) |
| **Production Profile (`prod`, `COOKIE_SECURE=true`, `BOOTSTRAP_ENABLED=false`)** | `GET /actuator/health` → `200 UP`, `/swagger-ui/index.html` → `403`, `/v3/api-docs` → `403`, `/api/v1/tournaments` chưa xác thực → `401` |
| **Dọn tài nguyên Docker cô lập** | `docker compose -p pjpoker_p5test down -v` xóa sạch stack kiểm thử; `docker ps -a --filter name=pjpoker_p5test` và `docker volume ls --filter name=pjpoker_p5test` rỗng |

## 4. Lưu ý kỹ thuật khi gọi HTTP client với `@RequestBody(required = false)`

- Các endpoint có `@RequestBody(required = false)` (`/approve`, `/end`, `/close-buy-in`, `/eliminate`, `/copy`) tuân thủ đúng chuẩn JSON API: khi gửi JSON `{}` kèm `Content-Type: application/json` (hoặc không gửi body/header `Content-Type` như `curl -X POST`) hoạt động bình thường; nếu HTTP client tự gán `Content-Type: application/x-www-form-urlencoded` (mặc định của PowerShell `Invoke-WebRequest` khi không truyền `-Body`/`-ContentType`), Spring MVC trả `415 Unsupported Media Type` (`INVALID_REQUEST`). Frontend và client tích hợp cần luôn đặt `Content-Type: application/json` khi gửi POST/PATCH JSON.

