# API tích hợp Phase 7D

| Method | Endpoint | Giao diện | Thao tác | Permission | Request | Response | Trạng thái | Chrome | Giới hạn |
|---|---|---|---|---|---|---|---|---|---|
| GET | /api/v1/leaderboard | Bảng xếp hạng | Query | TOUR_VIEW hoặc POINT_VIEW | — | PageLeaderboardEntry | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| GET | /api/v1/leaderboard/me | Cổng hội viên | Query | PLAYER | — | LeaderboardMeView | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| GET | /api/v1/me/point-transactions | Điểm của tôi / Cổng hội viên | Query | PLAYER | — | PagePointTransactionView | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| GET | /api/v1/players/{id}/points | Cổng hội viên / Điểm của tôi | Query | PLAYER chính chủ; nhân sự POINT_VIEW | — | PlayerPointsSummary | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| GET | /api/v1/players/{id}/tournaments | Cổng hội viên / Điểm của tôi | Query | PLAYER chính chủ; nhân sự TOUR_VIEW | — | array | INTEGRATED_AND_VERIFIED | Chrome 7D | Lịch sử do backend trả theo từng lượt. |
| GET | /api/v1/point-requests | Quản lý điểm / Top Tour | Query | Nhân sự + POINT_VIEW | — | PagePointRequestSummary | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| POST | /api/v1/point-requests | Quản lý điểm / Top Tour | Mutation | POINT_REQUEST | CreatePointRequestInput | PointRequestDetail | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| GET | /api/v1/point-requests/{id} | Quản lý điểm / Top Tour | Query | Nhân sự + POINT_VIEW | — | PointRequestDetail | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| POST | /api/v1/point-requests/{id}/approve | Quản lý điểm / Top Tour | Mutation | POINT_APPROVE | ApprovePointRequestInput | PointRequestDetail | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| POST | /api/v1/point-requests/{id}/reject | Quản lý điểm / Top Tour | Mutation | POINT_APPROVE | RejectPointRequestInput | PointRequestDetail | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| GET | /api/v1/point-transactions | Quản lý điểm / Top Tour | Query | Nhân sự + POINT_VIEW | — | PagePointTransactionView | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| GET | /api/v1/tournaments | Danh sách / Tổng quan phiên | Query | TOUR_VIEW | — | PageSessionView | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| POST | /api/v1/tournaments | Danh sách / Tổng quan phiên | Mutation | TOUR_OPERATE hoặc TOUR_MANAGE | CreateSessionInput | SessionDetail | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| GET | /api/v1/tournaments/{id} | Danh sách / Tổng quan phiên | Query | TOUR_VIEW | — | SessionDetail | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| PATCH | /api/v1/tournaments/{id} | Danh sách / Tổng quan phiên | Mutation | TOUR_OPERATE hoặc TOUR_MANAGE | UpdateSessionInput | SessionDetail | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| POST | /api/v1/tournaments/{id}/cancel | Danh sách / Tổng quan phiên | Mutation | TOUR_OPERATE | CancelSessionInput | SessionDetail | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| POST | /api/v1/tournaments/{id}/close-buy-in | Danh sách / Tổng quan phiên | Mutation | TOUR_OPERATE | CloseBuyInInput | SessionDetail | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| POST | /api/v1/tournaments/{id}/end | Xác nhận kết thúc và kết quả | Mutation | TOUR_OPERATE | EndSessionInput | SessionDetail | INTEGRATED_AND_VERIFIED | Chrome 7D | Kết quả đóng băng. Đề nghị thưởng sinh trong transaction. |
| GET | /api/v1/tournaments/{id}/history | Danh sách / Tổng quan phiên | Query | TOUR_VIEW | — | array | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| POST | /api/v1/tournaments/{id}/reset | Danh sách / Tổng quan phiên | Mutation | TOUR_OPERATE | ResetSessionInput | SessionDetail | INTEGRATED_AND_VERIFIED | Chrome 7D | Phiên trước được lưu trữ. ID hiện hành giữ nguyên. |
| POST | /api/v1/tournaments/{id}/statistics-adjustments | Danh sách / Tổng quan phiên | Mutation | TOUR_OPERATE | StatisticsAdjustmentInput | SessionDetail | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| GET | /api/v1/tournaments/{sessionId}/clock | Tournament Clock | Query | TOUR_VIEW | — | ClockView | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| POST | /api/v1/tournaments/{sessionId}/clock/next-level | Tournament Clock | Mutation | TOUR_OPERATE | ClockCommandInput | ClockView | INTEGRATED_AND_VERIFIED | Chrome 7D | Gửi version hiện tại. Refetch khi 409. |
| POST | /api/v1/tournaments/{sessionId}/clock/pause | Tournament Clock | Mutation | TOUR_OPERATE | ClockCommandInput | ClockView | INTEGRATED_AND_VERIFIED | Chrome 7D | Gửi version hiện tại. Refetch khi 409. |
| POST | /api/v1/tournaments/{sessionId}/clock/previous-level | Tournament Clock | Mutation | TOUR_OPERATE | ClockCommandInput | ClockView | INTEGRATED_AND_VERIFIED | Chrome 7D | Gửi version hiện tại. Refetch khi 409. |
| POST | /api/v1/tournaments/{sessionId}/clock/reset-level | Tournament Clock | Mutation | TOUR_OPERATE | ClockCommandInput | ClockView | INTEGRATED_AND_VERIFIED | Chrome 7D | Gửi version hiện tại. Refetch khi 409. |
| POST | /api/v1/tournaments/{sessionId}/clock/resume | Tournament Clock | Mutation | TOUR_OPERATE | ClockCommandInput | ClockView | INTEGRATED_AND_VERIFIED | Chrome 7D | Gửi version hiện tại. Refetch khi 409. |
| POST | /api/v1/tournaments/{sessionId}/clock/start | Tournament Clock | Mutation | TOUR_OPERATE | ClockCommandInput | ClockView | INTEGRATED_AND_VERIFIED | Chrome 7D | Gửi version hiện tại. Refetch khi 409. |
| GET | /api/v1/tournaments/{sessionId}/participants | Danh sách người tham gia | Query | TOUR_VIEW | — | array | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| POST | /api/v1/tournaments/{sessionId}/participants | Danh sách người tham gia | Mutation | TOUR_OPERATE | RegisterParticipantInput | ParticipantView | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| DELETE | /api/v1/tournaments/{sessionId}/participants/{participantId} | Danh sách người tham gia | Mutation | TOUR_OPERATE | — | — | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| PATCH | /api/v1/tournaments/{sessionId}/participants/{participantId} | Danh sách người tham gia | Mutation | TOUR_OPERATE | UpdateParticipantInput | ParticipantView | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| POST | /api/v1/tournaments/{sessionId}/participants/{participantId}/eliminate | Danh sách người tham gia | Mutation | TOUR_OPERATE | EliminateParticipantInput | ParticipantView | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| GET | /api/v1/tournament-templates | Mẫu giải / Blind & Break | Query | TOUR_VIEW | — | PageTemplateSummary | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| POST | /api/v1/tournament-templates | Mẫu giải / Blind & Break | Mutation | TOUR_MANAGE | CreateTemplateInput | TemplateDetail | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| GET | /api/v1/tournament-templates/{id} | Mẫu giải / Blind & Break | Query | TOUR_VIEW | — | TemplateDetail | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| DELETE | /api/v1/tournament-templates/{id} | Mẫu giải / Blind & Break | Mutation | TOUR_MANAGE | — | — | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| PATCH | /api/v1/tournament-templates/{id} | Mẫu giải / Blind & Break | Mutation | TOUR_MANAGE | UpdateTemplateInput | TemplateDetail | INTEGRATED_AND_VERIFIED | Chrome 7D | — |
| POST | /api/v1/tournament-templates/{id}/copy | Mẫu giải / Blind & Break | Mutation | TOUR_MANAGE | CopyTemplateInput | TemplateDetail | INTEGRATED_AND_VERIFIED | Chrome 7D | — |

Bốn API phân ghế vật lý giữ NOT_REQUIRED_BY_CURRENT_UI. Giao diện phiên hiển thị thông tin bàn và ghế từ ParticipantView. Luồng phân bàn độc lập chưa có giao diện tương ứng.
