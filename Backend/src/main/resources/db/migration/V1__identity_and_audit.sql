CREATE TABLE roles (
    code varchar(32) PRIMARY KEY,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE permissions (
    code varchar(48) PRIMARY KEY,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE role_permissions (
    role_code varchar(32) NOT NULL REFERENCES roles,
    permission_code varchar(48) NOT NULL REFERENCES permissions,
    PRIMARY KEY (role_code, permission_code),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE users (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    username varchar(80) NOT NULL CHECK (btrim(username) <> ''),
    password_hash text NOT NULL CHECK (password_hash <> ''),
    full_name varchar(150) NOT NULL,
    email varchar(254) NOT NULL,
    phone varchar(32) NOT NULL,
    avatar_url text,
    role_code varchar(32) NOT NULL REFERENCES roles,
    active boolean NOT NULL DEFAULT true,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_username ON users (lower(username));
CREATE UNIQUE INDEX uq_email ON users (lower(email));
CREATE TABLE player_profiles (
    user_id uuid PRIMARY KEY REFERENCES users,
    balance numeric(16,2) NOT NULL DEFAULT 0 CHECK (balance >= 0),
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE refresh_tokens (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES users,
    token_digest bytea NOT NULL UNIQUE CHECK (octet_length(token_digest) = 32),
    expires_at timestamptz NOT NULL,
    revoked_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE audit_logs (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_id uuid REFERENCES users,
    action varchar(100) NOT NULL,
    target text NOT NULL,
    request_id uuid NOT NULL,
    details jsonb NOT NULL DEFAULT '{}',
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_token_user ON refresh_tokens(user_id);
CREATE INDEX ix_audit_actor_time ON audit_logs(actor_id, created_at);
INSERT INTO roles(code) VALUES ('ADMIN'), ('CASHIER'), ('PLAYER');
INSERT INTO permissions(code) VALUES
    ('POS_ORDER'), ('POS_CANCEL'), ('POS_PRODUCT_MANAGE'), ('TOUR_VIEW'), ('TOUR_OPERATE'),
    ('TOUR_MANAGE'), ('POINT_VIEW'), ('POINT_REQUEST'), ('POINT_APPROVE'), ('ACCOUNT_VIEW'),
    ('ACCOUNT_MANAGE'), ('SHIFT_VIEW'), ('SHIFT_OPERATE'), ('REPORT_VIEW'), ('REPORT_EXPORT');
INSERT INTO role_permissions(role_code, permission_code) SELECT 'ADMIN', code FROM permissions;
INSERT INTO role_permissions(role_code, permission_code)
SELECT 'CASHIER', code FROM permissions WHERE code IN
    ('POS_ORDER','POS_CANCEL','TOUR_VIEW','TOUR_OPERATE','POINT_VIEW','POINT_REQUEST','ACCOUNT_VIEW','SHIFT_VIEW','SHIFT_OPERATE');
INSERT INTO role_permissions(role_code, permission_code) VALUES ('PLAYER','TOUR_VIEW'), ('PLAYER','POINT_VIEW');
