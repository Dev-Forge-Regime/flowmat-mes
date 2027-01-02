-- V14: the shift handover (docs/handover.md). {lines} is the page as it was when it was handed over; it is never changed. Whatever is said
-- later is a note of its own.
CREATE TABLE handover (
    handover_id varchar(50) PRIMARY KEY,
    project_id varchar(50) NOT NULL,
    shift_date date NOT NULL,
    shift_start timestamptz NOT NULL,
    shift_end timestamptz NOT NULL,
    -- No shifts were known: the day as a whole.
    whole_day boolean NOT NULL,
    lines jsonb NOT NULL,
    note varchar(1000),
    request_id varchar(100) NOT NULL,
    handed_by varchar(50) NOT NULL,
    handed_at timestamptz NOT NULL,
    confirmed_by varchar(50),
    confirmed_at timestamptz,
    CONSTRAINT uq_handover_shift UNIQUE (project_id, shift_start),
    CONSTRAINT uq_handover_request UNIQUE (project_id, request_id),
    CONSTRAINT ck_handover_period CHECK (shift_end > shift_start),
    CONSTRAINT ck_handover_confirmed CHECK ((confirmed_by IS NULL) = (confirmed_at IS NULL))
);

CREATE TABLE handover_note (
    note_id varchar(50) PRIMARY KEY,
    handover_id varchar(50) NOT NULL REFERENCES handover(handover_id),
    note varchar(1000) NOT NULL,
    request_id varchar(100) NOT NULL,
    added_by varchar(50) NOT NULL,
    added_at timestamptz NOT NULL,
    CONSTRAINT uq_handover_note_request UNIQUE (handover_id, request_id)
);
