CREATE TABLE auth_sessions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES users,
    created_at timestamptz NOT NULL DEFAULT now(),
    expires_at timestamptz NOT NULL,
    revoked_at timestamptz,
    UNIQUE (id, user_id)
);
CREATE INDEX ix_session_owner ON auth_sessions(user_id) WHERE revoked_at IS NULL;

-- Any legacy token without a verifiable family is retired in place.
ALTER TABLE refresh_tokens ADD COLUMN session_id uuid;
UPDATE refresh_tokens SET revoked_at = now() WHERE revoked_at IS NULL;
ALTER TABLE refresh_tokens ADD FOREIGN KEY (session_id,user_id) REFERENCES auth_sessions(id,user_id);
ALTER TABLE refresh_tokens ADD CHECK (session_id IS NOT NULL OR revoked_at IS NOT NULL);
CREATE UNIQUE INDEX uq_current_refresh ON refresh_tokens(session_id) WHERE revoked_at IS NULL;

CREATE TABLE login_limits (
    bucket char(64) PRIMARY KEY,
    attempts integer NOT NULL CHECK (attempts > 0),
    expires_at timestamptz NOT NULL
);
CREATE INDEX ix_login_limit_expiration ON login_limits(expires_at);
