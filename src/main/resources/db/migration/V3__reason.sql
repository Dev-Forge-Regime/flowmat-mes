-- V3: why work paused and why pieces were defective, from a short list each project keeps (docs/jobs.md).
CREATE TABLE reason (
    reason_id varchar(50) PRIMARY KEY,
    project_id varchar(50) NOT NULL,
    reason_kind varchar(20) NOT NULL CHECK (reason_kind IN ('pause', 'defect')),
    reason_name varchar(50) NOT NULL,
    active boolean NOT NULL,
    created_by varchar(50) NOT NULL,
    created_at timestamptz NOT NULL,
    CONSTRAINT uq_reason_name UNIQUE (project_id, reason_kind, reason_name)
);

-- Null when none was given, and for the presses that take none.
ALTER TABLE job_step_event ADD COLUMN reason_id varchar(50) REFERENCES reason(reason_id);
CREATE INDEX ix_job_step_event_time ON job_step_event(job_step_id, job_step_event_id);
