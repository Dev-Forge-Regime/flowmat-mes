-- V13: a call for help from the floor (docs/help-call.md). It is shown on this service's screens only, and nothing is sent outside.
CREATE TABLE help_call (
    call_id varchar(50) PRIMARY KEY,
    project_id varchar(50) NOT NULL,
    call_kind varchar(20) NOT NULL CHECK (call_kind IN ('material', 'maintenance', 'quality')),
    -- Where: a machine, or the work center of a step that names none.
    equipment_id varchar(50) REFERENCES equipment(equipment_id),
    work_center varchar(100),
    job_step_id varchar(50) REFERENCES job_step(job_step_id),
    note varchar(200),
    request_id varchar(100) NOT NULL,
    called_by varchar(50) NOT NULL,
    called_at timestamptz NOT NULL,
    taken_by varchar(50),
    taken_at timestamptz,
    closed_by varchar(50),
    closed_at timestamptz,
    done varchar(500),
    withdrawn_by varchar(50),
    withdrawn_at timestamptz,
    CONSTRAINT uq_help_call_request UNIQUE (project_id, request_id),
    CONSTRAINT ck_help_call_place CHECK ((equipment_id IS NULL) <> (work_center IS NULL)),
    CONSTRAINT ck_help_call_taken CHECK ((taken_by IS NULL) = (taken_at IS NULL)),
    CONSTRAINT ck_help_call_closed CHECK ((closed_by IS NULL) = (closed_at IS NULL) AND (closed_by IS NULL) = (done IS NULL)),
    CONSTRAINT ck_help_call_withdrawn CHECK ((withdrawn_by IS NULL) = (withdrawn_at IS NULL)),
    CONSTRAINT ck_help_call_one_end CHECK (closed_at IS NULL OR withdrawn_at IS NULL)
);
-- One open call at a place for the same thing, whatever happens.
CREATE UNIQUE INDEX uq_help_call_open ON help_call(project_id, coalesce(equipment_id, ''), coalesce(work_center, ''), call_kind)
    WHERE closed_at IS NULL AND withdrawn_at IS NULL;
CREATE INDEX ix_help_call_time ON help_call(project_id, called_at);
