-- V10: when a machine stopped and why, pressed on the floor (docs/equipment.md "Stops"). Planned downtime stays in equipment_downtime.
ALTER TABLE reason DROP CONSTRAINT reason_reason_kind_check;
ALTER TABLE reason ADD CONSTRAINT reason_reason_kind_check CHECK (reason_kind IN ('pause', 'defect', 'stop'));

CREATE TABLE equipment_stop (
    stop_id varchar(50) PRIMARY KEY,
    project_id varchar(50) NOT NULL,
    equipment_id varchar(50) NOT NULL REFERENCES equipment(equipment_id),
    reason_id varchar(50) REFERENCES reason(reason_id),
    note varchar(500),
    started_at timestamptz NOT NULL,
    started_by varchar(50) NOT NULL,
    request_id varchar(100) NOT NULL,
    recorded_at timestamptz NOT NULL,
    -- Null while it lasts. Who ended it, and when they said so: a forgotten stop is ended later at the time it was over.
    ended_at timestamptz,
    ended_by varchar(50),
    end_recorded_at timestamptz,
    cancelled_by varchar(50),
    cancelled_at timestamptz,
    cancel_reason varchar(500),
    CONSTRAINT uq_equipment_stop_request UNIQUE (project_id, request_id),
    CONSTRAINT ck_equipment_stop_period CHECK (ended_at > started_at),
    CONSTRAINT ck_equipment_stop_ended CHECK ((ended_at IS NULL) = (ended_by IS NULL) AND (ended_at IS NULL) = (end_recorded_at IS NULL)),
    CONSTRAINT ck_equipment_stop_cancelled CHECK ((cancelled_at IS NULL) = (cancelled_by IS NULL) AND (cancelled_at IS NULL) = (cancel_reason IS NULL))
);
-- The service keeps stops of one machine apart under a lock; this holds for the open one whatever happens.
CREATE UNIQUE INDEX uq_equipment_stop_open ON equipment_stop(equipment_id) WHERE ended_at IS NULL AND cancelled_at IS NULL;
CREATE INDEX ix_equipment_stop_time ON equipment_stop(project_id, started_at);
