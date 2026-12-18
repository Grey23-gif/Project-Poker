CREATE SEQUENCE tournament_template_code_seq START 1;
CREATE SEQUENCE tournament_session_code_seq START 1;
CREATE SEQUENCE point_request_code_seq START 1;

CREATE UNIQUE INDEX uq_tournament_template_code_ci ON tournament_templates (lower(btrim(code)));
CREATE UNIQUE INDEX uq_tournament_template_name_ci ON tournament_templates (lower(btrim(name))) WHERE retired_at IS NULL;

ALTER TABLE tournament_sessions
    ADD COLUMN code text,
    ADD COLUMN name text,
    ADD COLUMN notes text,
    ADD COLUMN started_at timestamptz,
    ADD COLUMN ended_at timestamptz,
    ADD COLUMN paused_at timestamptz,
    ADD COLUMN finalized_by uuid REFERENCES users,
    ADD COLUMN finalized_at timestamptz,
    ADD COLUMN reset_from_id uuid REFERENCES tournament_sessions,
    ADD COLUMN issued_chips bigint NOT NULL DEFAULT 0 CHECK (issued_chips >= 0);

UPDATE tournament_sessions
SET code = COALESCE(code, 'TOUR-' || lpad(nextval('tournament_session_code_seq')::text, 6, '0')),
    name = COALESCE(NULLIF(btrim(template_snapshot->>'name'), ''), 'Tournament Session');

ALTER TABLE tournament_sessions
    ALTER COLUMN code SET DEFAULT ('TOUR-' || lpad(nextval('tournament_session_code_seq')::text, 6, '0')),
    ALTER COLUMN code SET NOT NULL,
    ALTER COLUMN name SET DEFAULT 'Tournament Session',
    ALTER COLUMN name SET NOT NULL,
    ADD CONSTRAINT uq_tournament_session_code UNIQUE (code);

CREATE INDEX ix_tournament_sessions_status_created ON tournament_sessions (status, created_at DESC);
CREATE INDEX ix_tournament_sessions_archived ON tournament_sessions (archived_at, created_at DESC);

ALTER TABLE tournament_clock_states
    ADD COLUMN version bigint NOT NULL DEFAULT 0,
    ADD COLUMN last_synced_at timestamptz NOT NULL DEFAULT now();

ALTER TABLE tournament_participants
    ADD COLUMN entry_type text NOT NULL DEFAULT 'BUY_IN' CHECK (entry_type IN ('BUY_IN', 'RE_ENTRY')),
    ADD COLUMN eliminated_rank integer CHECK (eliminated_rank > 0),
    ADD COLUMN checked_in_at timestamptz,
    ADD COLUMN seat_assignment_id uuid REFERENCES table_assignments,
    ADD COLUMN registered_by uuid REFERENCES users,
    ADD COLUMN eliminated_by uuid REFERENCES users,
    ADD CONSTRAINT chk_participant_elimination_rank
        CHECK ((eliminated_at IS NULL AND eliminated_rank IS NULL) OR eliminated_at IS NOT NULL);

CREATE UNIQUE INDEX uq_active_participant ON tournament_participants (session_id, player_id)
    WHERE eliminated_at IS NULL;
CREATE UNIQUE INDEX uq_participant_eliminated_rank ON tournament_participants (session_id, eliminated_rank)
    WHERE eliminated_rank IS NOT NULL;
CREATE UNIQUE INDEX uq_participant_seat_assignment ON tournament_participants (seat_assignment_id)
    WHERE seat_assignment_id IS NOT NULL;
CREATE INDEX ix_participants_session ON tournament_participants (session_id, created_at);
CREATE INDEX ix_participants_player ON tournament_participants (player_id, created_at DESC);

ALTER TABLE point_requests
    ADD COLUMN system_generated boolean NOT NULL DEFAULT false;

CREATE INDEX ix_point_requests_status_created ON point_requests (status, created_at DESC);
CREATE INDEX ix_point_request_items_player ON point_request_items (player_id, request_id);
CREATE INDEX ix_point_transactions_created ON point_transactions (created_at DESC);

CREATE FUNCTION guard_finalized_tournament() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status IN ('FINISHED', 'COMPLETED', 'CANCELLED') THEN
            RAISE EXCEPTION 'Finalized or cancelled tournament session cannot be deleted' USING ERRCODE = '23514';
        END IF;
        RETURN OLD;
    END IF;

    IF OLD.archived_at IS NOT NULL THEN
        RAISE EXCEPTION 'Archived tournament session is immutable' USING ERRCODE = '23514';
    END IF;

    IF OLD.status IN ('FINISHED', 'COMPLETED', 'CANCELLED') THEN
        IF NEW.status IS DISTINCT FROM OLD.status
            OR NEW.template_snapshot IS DISTINCT FROM OLD.template_snapshot
            OR NEW.entries IS DISTINCT FROM OLD.entries
            OR NEW.unique_players IS DISTINCT FROM OLD.unique_players
            OR NEW.remaining IS DISTINCT FROM OLD.remaining
            OR NEW.final_results IS DISTINCT FROM OLD.final_results THEN
            RAISE EXCEPTION 'Finalized or cancelled tournament session results are immutable' USING ERRCODE = '23514';
        END IF;
    END IF;

    RETURN NEW;
END $$;

CREATE TRIGGER immutable_finalized_tournament BEFORE UPDATE OR DELETE ON tournament_sessions
    FOR EACH ROW EXECUTE FUNCTION guard_finalized_tournament();

CREATE FUNCTION guard_immutable_point_request_items() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    parent_status text;
    target_request_id uuid;
BEGIN
    target_request_id := CASE WHEN TG_OP = 'DELETE' THEN OLD.request_id ELSE NEW.request_id END;
    SELECT status INTO parent_status FROM point_requests WHERE id = target_request_id;
    IF parent_status IS DISTINCT FROM 'PENDING' THEN
        RAISE EXCEPTION 'Reviewed point request items are immutable' USING ERRCODE = '23514';
    END IF;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END $$;

CREATE TRIGGER immutable_point_request_items BEFORE INSERT OR UPDATE OR DELETE ON point_request_items
    FOR EACH ROW EXECUTE FUNCTION guard_immutable_point_request_items();

CREATE FUNCTION guard_immutable_point_transaction() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Point ledger transactions are immutable' USING ERRCODE = '23514';
END $$;

CREATE TRIGGER immutable_point_transaction BEFORE UPDATE OR DELETE ON point_transactions
    FOR EACH ROW EXECUTE FUNCTION guard_immutable_point_transaction();
