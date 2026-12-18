# Tài khoản demo local

| Người dùng | Mật khẩu mẫu local | Vai trò Backend |
|---|---|---|
| admin | Admin@123-Demo | ADMIN |
| cashier01 | Cashier@123-Demo | CASHIER |
| dealer01, dealer02, dealer03 | Dealer@123-Demo | CASHIER |
| player001 đến player100 | Player@123-Demo | PLAYER |

Hậu tố `-Demo` đáp ứng chính sách mật khẩu tối thiểu 12 ký tự. Dealer dùng quyền có sẵn của CASHIER. Player098–Player100 dùng để thử bộ lọc tài khoản bất hoạt. Email dùng miền example.test, số điện thoại để trống. Máy chủ tạo hash BCrypt qua luồng tài khoản hiện có.
