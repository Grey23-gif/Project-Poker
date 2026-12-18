# Luồng xác thực

## Đăng nhập và sử dụng access token

```mermaid
sequenceDiagram
    participant C as Trình duyệt
    participant A as Spring Security
    participant P as PostgreSQL
    C->>A: GET /auth/csrf, credentials include
    A-->>C: Cookie CSRF HttpOnly và token CSRF trong JSON
    C->>A: POST /auth/login, JSON và X-XSRF-TOKEN
    A->>P: Kiểm giới hạn, khóa tài khoản và đọc password_hash
    A->>A: AuthenticationManager kiểm BCrypt
    A->>P: Tạo family, ghi digest refresh và audit
    A-->>C: Access JWT, cookie refresh HttpOnly và xóa CSRF cookie trước login
    C->>A: GET /auth/csrf với cùng cookie jar
    A-->>C: Cookie mới và token dùng cho X-XSRF-TOKEN
    C->>A: GET /auth/me với Bearer
    A->>P: Đọc session đang hoạt động, role và quyền
    A-->>C: Hồ sơ của subject và quyền hiện tại
```

Các đường dẫn trong sơ đồ có prefix /api/v1. Token CSRF lấy từ JSON dùng kèm cookie của cùng trình duyệt. Sau login, lấy lại cặp cookie/header CSRF cho refresh và logout. Bearer GET giữ nguyên cặp này.

## Rotation, retry và logout

```mermaid
sequenceDiagram
    participant C as Client
    participant A as Backend
    participant P as PostgreSQL
    C->>A: POST /auth/refresh với cookie và CSRF
    A->>P: Tìm digest, khóa users FOR UPDATE, đọc lại bản ghi
    alt Token hiện hành và family còn hạn
        A->>P: Đánh dấu token cũ, tạo digest mới, commit
        A-->>C: 200, access mới và Set-Cookie
    else Token đã dùng trong family đang hoạt động
        A->>P: Thu hồi cả family và ghi REFRESH_REUSE, commit
        A-->>C: 401, cần đăng nhập lại
    end
    C->>A: POST /auth/logout với cookie và CSRF
    A->>P: Thu hồi family của thiết bị
    A-->>C: 204, xóa cookie
```

Hai lần refresh đồng thời có đúng một lần rotation thành công. Lần thứ hai thu hồi cả family, kể cả token vừa được cấp. Khi client mất phản hồi refresh, yêu cầu đăng nhập lại an toàn hơn gửi lại cookie cũ. Các family trên thiết bị khác vẫn dùng được. Logout-all dùng Bearer và thu hồi mọi family của subject.

## Đổi mật khẩu

```mermaid
sequenceDiagram
    participant C as Người dùng
    participant A as Backend
    participant P as PostgreSQL
    C->>A: POST /auth/change-password với Bearer và hai mật khẩu
    A->>P: Khóa users, đọc hash hiện tại
    A->>A: Kiểm mật khẩu cũ, policy và băm mật khẩu mới
    A->>P: Cập nhật hash, thu hồi mọi family, ghi audit, commit
    A-->>C: 204, xóa cookie; đăng nhập lại
```

Reset bởi Admin dùng quyền ACCOUNT_MANAGE và role ADMIN. Admin đặt mật khẩu mới qua TLS, tất cả session của tài khoản đích bị thu hồi. Việc cấp mật khẩu tạm qua kênh tin cậy và quy trình quên mật khẩu tự phục vụ thuộc phần vận hành tiếp theo.

## Tích hợp Zustand ở Phase 7

Giữ access token trong bộ nhớ, nạp hồ sơ từ /auth/me. Khi reload trang, lấy CSRF rồi refresh bằng fetch credentials include. Gom refresh thành một promise dùng chung và phối hợp nhiều tab bằng Web Locks/BroadcastChannel; chỉ retry request nghiệp vụ khi thao tác đó an toàn để gửi lại. Khi nhận 401 sau refresh, xóa state auth trong bộ nhớ. Khi nhận 403, giữ phiên và hiển thị thiếu quyền. FE dùng quyền từ server để render, backend tự kiểm mỗi lần truy cập.
