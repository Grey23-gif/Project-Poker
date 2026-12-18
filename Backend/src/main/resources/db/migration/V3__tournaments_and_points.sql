CREATE TABLE tournament_templates (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code text UNIQUE NOT NULL,
    name text NOT NULL,
    configuration jsonb NOT NULL CHECK (jsonb_typeof(configuration) = 'object'),
    retired_at timestamptz,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE tournament_sessions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    template_id uuid NOT NULL REFERENCES tournament_templates,
    created_by uuid NOT NULL REFERENCES users,
    template_snapshot jsonb NOT NULL CHECK (jsonb_typeof(template_snapshot) = 'object'),
    status text NOT NULL CHECK (status IN ('CREATED','PAUSED','RUNNING','FINISHED','COMPLETED','CANCELLED')),
    entries integer NOT NULL DEFAULT 0 CHECK (entries >= 0),
    unique_players integer NOT NULL DEFAULT 0 CHECK (unique_players BETWEEN 0 AND entries),
    remaining integer NOT NULL DEFAULT 0 CHECK (remaining BETWEEN 0 AND unique_players),
    buy_in_closed_at timestamptz,
    final_results jsonb,
    archived_at timestamptz,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE tournament_clock_states (
    session_id uuid PRIMARY KEY REFERENCES tournament_sessions,
    stage_index integer NOT NULL CHECK (stage_index >= 0),
    remaining_seconds integer NOT NULL CHECK (remaining_seconds >= 0),
    elapsed_seconds bigint NOT NULL CHECK (elapsed_seconds >= 0),
    running_since timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE tournament_participants (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id uuid NOT NULL REFERENCES tournament_sessions,
    player_id uuid NOT NULL REFERENCES player_profiles,
    initial_chips bigint NOT NULL CHECK (initial_chips >= 0),
    current_chips bigint NOT NULL CHECK (current_chips >= 0),
    eliminated_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE point_requests (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code text NOT NULL UNIQUE,
    requester_id uuid NOT NULL REFERENCES users,
    reviewer_id uuid REFERENCES users,
    reviewed_at timestamptz,
    review_notes text,
    session_id uuid REFERENCES tournament_sessions,
    kind text NOT NULL CHECK (kind IN ('TOUR_REWARD','MANUAL_BONUS','EVENT','PENALTY')),
    reason text NOT NULL,
    reward_snapshot jsonb,
    status text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','APPROVED','REJECTED')),
    CHECK (session_id IS NULL OR kind = 'TOUR_REWARD'),
    CHECK ((status = 'PENDING' AND reviewed_at IS NULL AND reviewer_id IS NULL)
        OR (status <> 'PENDING' AND reviewed_at IS NOT NULL AND reviewer_id IS NOT NULL)),
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_session_reward ON point_requests(session_id)
    WHERE session_id IS NOT NULL AND status IN ('PENDING','APPROVED');
CREATE TABLE point_request_items (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    request_id uuid NOT NULL REFERENCES point_requests,
    player_id uuid NOT NULL REFERENCES player_profiles,
    amount numeric(16,2) NOT NULL,
    top_rank smallint CHECK (top_rank BETWEEN 1 AND 20),
    UNIQUE (request_id, player_id),
    UNIQUE (request_id, top_rank),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE point_transactions (
    request_item_id uuid PRIMARY KEY REFERENCES point_request_items,
    balance_after numeric(16,2) NOT NULL CHECK (balance_after >= 0),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_request_queue ON point_requests(status, created_at);
CREATE INDEX ix_point_player ON point_request_items(player_id);
CREATE INDEX ix_participant_session ON tournament_participants(session_id);
CREATE INDEX ix_session_template ON tournament_sessions(template_id);
