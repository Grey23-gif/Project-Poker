# ERD nền tảng

Các đường nối biểu diễn khóa ngoại thật. Payload cấu hình và kết quả thưởng đóng băng theo phiên nằm trong JSONB. Tổng cộng 27 bảng sau V10.

```mermaid
erDiagram
    roles ||--o{ users : "gán vai trò"
    roles ||--o{ role_permissions : "có"
    permissions ||--o{ role_permissions : "được gán"
    users ||--o{ refresh_tokens : "sở hữu"
    users ||--o{ auth_sessions : "đăng nhập"
    auth_sessions |o--o{ refresh_tokens : "rotation"
    users |o--o{ audit_logs : "thao tác"
    users ||--o| player_profiles : "hội viên"
    users ||--o{ shifts : "thu ngân"
    users |o--o{ shifts : "đóng ca"
    shift_templates ||--o{ shifts : "mẫu"
    shifts ||--o| cash_reconciliations : "đối soát"
    shifts |o--o{ orders : "ghi nhận"
    shifts |o--o{ payments : "thanh toán ca"
    users ||--o{ orders : "bán"
    users |o--o{ orders : "hủy"
    player_profiles |o--o{ orders : "mua"
    orders ||--o{ order_items : "gồm"
    categories ||--o{ products : "phân loại"
    products ||--o{ order_items : "sản phẩm"
    orders ||--o| payments : "thanh toán"
    users |o--o{ payments : "tạo / xác nhận"
    order_items |o--o{ inventory_transactions : "nguồn"
    products ||--o{ inventory_transactions : "biến động"
    users |o--o{ inventory_transactions : "thao tác"
    poker_tables ||--o{ table_assignments : "ghế"
    player_profiles ||--o{ table_assignments : "ngồi"
    users |o--o{ table_assignments : "gán / trả"
    tournament_templates ||--o{ tournament_sessions : "tạo phiên"
    users ||--o{ tournament_sessions : "khởi tạo"
    tournament_sessions ||--o| tournament_clock_states : "đồng hồ"
    tournament_sessions ||--o{ tournament_participants : "lượt tham gia"
    player_profiles ||--o{ tournament_participants : "đăng ký"
    tournament_sessions |o--o{ point_requests : "thưởng"
    users ||--o{ point_requests : "đề xuất"
    users |o--o{ point_requests : "duyệt"
    point_requests ||--o{ point_request_items : "phân bổ"
    player_profiles ||--o{ point_request_items : "người nhận"
    point_request_items ||--o| point_transactions : "ghi sổ"
    roles {
        varchar code PK
        timestamptz created_at
        timestamptz updated_at
    }
    permissions {
        varchar code PK
        timestamptz created_at
        timestamptz updated_at
    }
    role_permissions {
        varchar role_code PK, FK
        varchar permission_code PK, FK
        timestamptz created_at
        timestamptz updated_at
    }
    users {
        uuid id PK
        varchar username
        text password_hash
        varchar full_name
        varchar email
        varchar phone
        text avatar_url
        varchar role_code FK
        boolean active
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }
    player_profiles {
        uuid user_id PK, FK
        numeric balance
        boolean active
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }
    refresh_tokens {
        uuid id PK
        uuid session_id FK
        uuid user_id FK
        bytea token_digest UK
        timestamptz expires_at
        timestamptz revoked_at
        timestamptz created_at
        timestamptz updated_at
    }
    audit_logs {
        uuid id PK
        uuid actor_id FK
        varchar action
        text target
        uuid request_id
        jsonb details
        timestamptz created_at
        timestamptz updated_at
    }
    auth_sessions {
        uuid id PK
        uuid user_id FK
        timestamptz created_at
        timestamptz expires_at
        timestamptz revoked_at
    }
    login_limits {
        char bucket PK
        integer attempts
        timestamptz expires_at
    }
    shift_templates {
        uuid id PK
        text code UK
        text name
        time starts_at
        time ends_at
        boolean active
        timestamptz created_at
        timestamptz updated_at
    }
    shifts {
        uuid id PK
        text code UK
        uuid template_id FK
        uuid cashier_id FK
        uuid closed_by FK
        date business_date
        timestamptz opened_at
        timestamptz closed_at
        bigint opening_cash
        text notes
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }
    cash_reconciliations {
        uuid shift_id PK, FK
        bigint expected_cash_sales
        bigint expected_bank_sales
        bigint counted_cash
        text handover_notes
        timestamptz created_at
        timestamptz updated_at
    }
    categories {
        text code PK
        text name UK
        integer sort_order
        boolean active
        timestamptz created_at
        timestamptz updated_at
    }
    products {
        uuid id PK
        text code UK
        text name
        text category FK
        bigint price
        bigint cost_price
        text description
        text image_url
        boolean available
        integer stock
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }
    orders {
        uuid id PK
        text number UK
        uuid checkout_key UK
        uuid cashier_id FK
        uuid shift_id FK
        uuid customer_id FK
        text customer_name
        text customer_phone
        text table_label
        text notes
        numeric discount_percent
        bigint subtotal
        bigint total
        text status
        timestamptz paid_at
        uuid cancelled_by FK
        timestamptz cancelled_at
        text cancel_reason
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }
    order_items {
        uuid id PK
        uuid order_id FK
        uuid product_id FK
        text product_name
        bigint unit_price
        integer quantity
        text notes
        timestamptz created_at
        timestamptz updated_at
    }
    payments {
        uuid order_id PK, FK
        text method
        text status
        bigint amount_received
        bigint change_amount
        text provider_reference UK
        uuid created_by FK
        uuid confirmed_by FK
        timestamptz confirmed_at
        uuid confirm_key UK
        uuid shift_id FK
        timestamptz created_at
        timestamptz updated_at
    }
    inventory_transactions {
        uuid id PK
        uuid product_id FK
        uuid order_item_id FK
        uuid actor_id FK
        text operation
        uuid request_key
        integer quantity_delta
        integer before_stock
        integer after_stock
        text reason
        timestamptz created_at
        timestamptz updated_at
    }
    tournament_templates {
        uuid id PK
        text code UK
        text name
        jsonb configuration
        timestamptz retired_at
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }
    tournament_sessions {
        uuid id PK
        text code UK
        uuid template_id FK
        uuid created_by FK
        uuid finalized_by FK
        uuid reset_from_id FK
        text name
        text notes
        jsonb template_snapshot
        text status
        integer entries
        integer unique_players
        integer remaining
        bigint issued_chips
        timestamptz buy_in_closed_at
        timestamptz started_at
        timestamptz paused_at
        timestamptz ended_at
        timestamptz finalized_at
        jsonb final_results
        timestamptz archived_at
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }
    tournament_clock_states {
        uuid session_id PK, FK
        integer stage_index
        integer remaining_seconds
        bigint elapsed_seconds
        timestamptz running_since
        timestamptz last_synced_at
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }
    tournament_participants {
        uuid id PK
        uuid session_id FK
        uuid player_id FK
        uuid seat_assignment_id FK
        uuid registered_by FK
        uuid eliminated_by FK
        text entry_type
        bigint initial_chips
        bigint current_chips
        timestamptz checked_in_at
        timestamptz eliminated_at
        integer eliminated_rank
        timestamptz created_at
        timestamptz updated_at
    }
    point_requests {
        uuid id PK
        text code UK
        uuid requester_id FK
        uuid reviewer_id FK
        timestamptz reviewed_at
        text review_notes
        uuid session_id FK
        text kind
        text reason
        jsonb reward_snapshot
        text status
        boolean system_generated
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }
    point_request_items {
        uuid id PK
        uuid request_id FK
        uuid player_id FK
        numeric amount
        smallint top_rank
        timestamptz created_at
        timestamptz updated_at
    }
    point_transactions {
        uuid request_item_id PK, FK
        numeric balance_after
        timestamptz created_at
        timestamptz updated_at
    }
    poker_tables {
        uuid id PK
        text label UK
        integer capacity
        boolean active
        timestamptz created_at
        timestamptz updated_at
    }
    table_assignments {
        uuid id PK
        uuid table_id FK
        integer seat_number
        uuid player_id FK
        uuid assigned_by FK
        uuid released_by FK
        timestamptz created_at
        timestamptz released_at
        timestamptz updated_at
    }
```

## UAT 28/11/2026

V12 thêm cancelled_at, cancelled_by (FK users.id), cancellation_reason vào tournament_participants. Mọi lượt hủy vẫn thuộc phiên và hội viên gốc. Tổng số bảng nghiệp vụ vẫn là 27.
