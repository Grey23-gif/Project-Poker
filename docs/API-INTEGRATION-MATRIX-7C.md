# API tích hợp Phase 7C

| Method | Endpoint | Giao diện | Thao tác | Permission | Request | Response | Trạng thái | Chrome | Giới hạn |
|---|---|---|---|---|---|---|---|---|---|
| GET | /api/v1/orders | Giỏ hàng POS / Lịch sử hóa đơn | Query | POS_ORDER | — | PageOrderView | INTEGRATED_AND_VERIFIED | Chrome POS 7C | — |
| POST | /api/v1/orders | Giỏ hàng POS / Lịch sử hóa đơn | Mutation | POS_ORDER | CreateOrderInput | OrderDetail | INTEGRATED_AND_VERIFIED | Chrome POS 7C | — |
| GET | /api/v1/orders/{id} | Giỏ hàng POS / Lịch sử hóa đơn | Query | POS_ORDER | — | OrderDetail | INTEGRATED_AND_VERIFIED | Chrome POS 7C | — |
| PATCH | /api/v1/orders/{id} | Giỏ hàng POS / Lịch sử hóa đơn | Mutation | POS_ORDER | UpdateOrderInput | OrderDetail | INTEGRATED_AND_VERIFIED | Chrome POS 7C | — |
| POST | /api/v1/orders/{id}/cancel | Giỏ hàng POS / Lịch sử hóa đơn | Mutation | POS_CANCEL | CancelInput | OrderDetail | INTEGRATED_AND_VERIFIED | Chrome POS 7C | — |
| POST | /api/v1/orders/{id}/checkout | Giỏ hàng POS / Lịch sử hóa đơn | Mutation | POS_ORDER | CheckoutInput | OrderDetail | INTEGRATED_AND_VERIFIED | Chrome POS 7C | Idempotency-Key; chuyển khoản đối chiếu thủ công. |
| POST | /api/v1/orders/{id}/items | Giỏ hàng POS / Lịch sử hóa đơn | Mutation | POS_ORDER | OrderItemInput | OrderDetail | INTEGRATED_AND_VERIFIED | Chrome POS 7C | — |
| DELETE | /api/v1/orders/{id}/items/{itemId} | Giỏ hàng POS / Lịch sử hóa đơn | Mutation | POS_ORDER | — | OrderDetail | INTEGRATED_AND_VERIFIED | Chrome POS 7C | — |
| PATCH | /api/v1/orders/{id}/items/{itemId} | Giỏ hàng POS / Lịch sử hóa đơn | Mutation | POS_ORDER | UpdateItemInput | OrderDetail | INTEGRATED_AND_VERIFIED | Chrome POS 7C | — |
| POST | /api/v1/orders/{id}/payment/confirm | Giỏ hàng POS / Lịch sử hóa đơn | Mutation | PAYMENT_CONFIRM | ConfirmPaymentInput | OrderDetail | INTEGRATED_AND_VERIFIED | Chrome POS 7C | Idempotency-Key; chuyển khoản đối chiếu thủ công. |
| POST | /api/v1/orders/{id}/refresh-prices | Giỏ hàng POS / Lịch sử hóa đơn | Mutation | POS_ORDER | — | OrderDetail | INTEGRATED_AND_VERIFIED | Chrome POS 7C | — |
| GET | /api/v1/payments | Lịch sử hóa đơn → Thanh toán | Query | PAYMENT_VIEW | — | PagePaymentView | INTEGRATED_AND_VERIFIED | Chrome POS 7C | — |
| GET | /api/v1/shifts | Ca đang hoạt động / Lịch sử ca | Query | SHIFT_VIEW | — | PageShiftView | INTEGRATED_AND_VERIFIED | Chrome POS 7C | — |
| GET | /api/v1/shifts/{id} | Ca đang hoạt động / Lịch sử ca | Query | SHIFT_VIEW | — | ShiftView | INTEGRATED_AND_VERIFIED | Chrome POS 7C | — |
| POST | /api/v1/shifts/{id}/close | Ca đang hoạt động / Lịch sử ca | Mutation | SHIFT_OPERATE | CloseInput | ShiftView | INTEGRATED_AND_VERIFIED | Chrome POS 7C | Chặn khi còn PENDING_PAYMENT. |
| GET | /api/v1/shifts/{id}/orders | Ca đang hoạt động / Lịch sử ca | Query | SHIFT_VIEW | — | PageOrderView | INTEGRATED_AND_VERIFIED | Chrome POS 7C | Danh sách phân trang; item chi tiết yêu cầu POS_ORDER. |
| GET | /api/v1/shifts/{id}/summary | Ca đang hoạt động / Lịch sử ca | Query | SHIFT_VIEW | — | ShiftSummary | INTEGRATED_AND_VERIFIED | Chrome POS 7C | — |
| GET | /api/v1/shifts/current | Header / POS / Ca làm việc | Query | SHIFT_VIEW | — | ShiftView | INTEGRATED_AND_VERIFIED | Chrome POS 7C | 404 nghĩa là chưa có ca đang mở. |
| POST | /api/v1/shifts/open | Mẫu ca / Mở ca | Mutation | SHIFT_OPERATE | OpenInput | ShiftView | INTEGRATED_AND_VERIFIED | Chrome POS 7C | — |
| GET | /api/v1/shift-templates | Mẫu ca / Mở ca | Query | SHIFT_VIEW | — | array | INTEGRATED_AND_VERIFIED | Chrome POS 7C | — |
