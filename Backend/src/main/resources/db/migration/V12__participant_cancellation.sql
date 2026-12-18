ALTER TABLE tournament_participants
    ADD COLUMN cancelled_at timestamptz,
    ADD COLUMN cancelled_by uuid REFERENCES users,
    ADD COLUMN cancellation_reason text;
ALTER TABLE tournament_participants ADD CONSTRAINT chk_participant_cancellation
    CHECK ((cancelled_at IS NULL AND cancelled_by IS NULL AND cancellation_reason IS NULL)
        OR (cancelled_at IS NOT NULL AND cancelled_by IS NOT NULL AND btrim(cancellation_reason) <> ''));
DROP INDEX uq_active_participant;
CREATE UNIQUE INDEX uq_active_participant ON tournament_participants(session_id,player_id)
    WHERE eliminated_at IS NULL AND cancelled_at IS NULL;
DROP INDEX uq_participant_eliminated_rank;
CREATE UNIQUE INDEX uq_participant_eliminated_rank ON tournament_participants(session_id,eliminated_rank)
    WHERE eliminated_rank IS NOT NULL AND cancelled_at IS NULL;
