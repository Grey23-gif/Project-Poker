CREATE TABLE poker_tables (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    label text NOT NULL UNIQUE,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE table_assignments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    table_id uuid NOT NULL REFERENCES poker_tables,
    seat_number integer NOT NULL CHECK (seat_number > 0),
    player_id uuid NOT NULL REFERENCES player_profiles,
    created_at timestamptz NOT NULL DEFAULT now(),
    released_at timestamptz CHECK (released_at >= created_at),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_occupied_seat ON table_assignments(table_id, seat_number) WHERE released_at IS NULL;
CREATE UNIQUE INDEX uq_seated_player ON table_assignments(player_id) WHERE released_at IS NULL;
CREATE TRIGGER touch_poker_tables BEFORE UPDATE ON poker_tables FOR EACH ROW EXECUTE FUNCTION touch_updated_at();
CREATE TRIGGER touch_assignments BEFORE UPDATE ON table_assignments FOR EACH ROW EXECUTE FUNCTION touch_updated_at();

CREATE FUNCTION guard_closed_review() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status <> 'PENDING' THEN
        RAISE EXCEPTION 'review already closed' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER immutable_review BEFORE UPDATE OR DELETE ON point_requests
    FOR EACH ROW WHEN (OLD.status <> 'PENDING') EXECUTE FUNCTION guard_closed_review();
