-- V2: jobs and the work done on their steps (docs/jobs.md). Quantities are production records: no stock moves here.

CREATE TABLE job_counter (
    project_id varchar(50) PRIMARY KEY,
    last_no integer NOT NULL
);

-- One item to make on a day, by the routing revision approved for that day. The revision never changes, and neither does this link.
CREATE TABLE job (
    job_id varchar(50) PRIMARY KEY,
    project_id varchar(50) NOT NULL,
    job_no integer NOT NULL,
    item_id varchar(50) NOT NULL REFERENCES item(item_id),
    routing_revision_id varchar(50) NOT NULL REFERENCES routing_revision(routing_revision_id),
    target_quantity numeric(18,6) NOT NULL CHECK (target_quantity > 0),
    work_date date NOT NULL,
    note varchar(500),
    job_status varchar(20) NOT NULL CHECK (job_status IN ('open', 'done', 'cancelled')),
    finished_at timestamptz,
    cancelled_by varchar(50),
    cancelled_at timestamptz,
    cancel_reason varchar(500),
    request_id varchar(100) NOT NULL,
    created_by varchar(50) NOT NULL,
    created_at timestamptz NOT NULL,
    CONSTRAINT uq_job_no UNIQUE (project_id, job_no),
    CONSTRAINT uq_job_request UNIQUE (project_id, request_id),
    CONSTRAINT ck_job_done CHECK ((job_status = 'done') = (finished_at IS NOT NULL)),
    CONSTRAINT ck_job_cancelled CHECK ((job_status = 'cancelled') = (cancelled_at IS NOT NULL AND cancel_reason IS NOT NULL))
);
CREATE INDEX ix_job_open ON job(project_id, work_date) WHERE job_status = 'open';
CREATE INDEX ix_job_finished ON job(project_id, finished_at) WHERE job_status = 'done';

-- Where a job is on one routing step. What the step says is read from the routing.
CREATE TABLE job_step (
    job_step_id varchar(50) PRIMARY KEY,
    job_id varchar(50) NOT NULL REFERENCES job(job_id),
    routing_step_id varchar(50) NOT NULL REFERENCES routing_step(routing_step_id),
    step_no integer NOT NULL,
    step_status varchar(20) NOT NULL CHECK (step_status IN ('ready', 'running', 'paused', 'done')),
    good_quantity numeric(18,6) NOT NULL CHECK (good_quantity >= 0),
    defect_quantity numeric(18,6) NOT NULL CHECK (defect_quantity >= 0),
    -- Time worked up to running_since; while running, the time since then comes on top.
    worked_seconds bigint NOT NULL CHECK (worked_seconds >= 0),
    running_since timestamptz,
    last_user_id varchar(50),
    CONSTRAINT uq_job_step_no UNIQUE (job_id, step_no),
    CONSTRAINT ck_job_step_running CHECK ((step_status = 'running') = (running_since IS NOT NULL))
);

-- Every press of a button, in order. Never changed or removed; the totals on job_step add up from here.
CREATE TABLE job_step_event (
    job_step_event_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    job_step_id varchar(50) NOT NULL REFERENCES job_step(job_step_id),
    request_id varchar(100) NOT NULL,
    event_kind varchar(20) NOT NULL CHECK (event_kind IN ('start', 'pause', 'report', 'finish', 'correct', 'reopen')),
    good_quantity numeric(18,6) NOT NULL,
    defect_quantity numeric(18,6) NOT NULL,
    user_id varchar(50) NOT NULL,
    happened_at timestamptz NOT NULL,
    CONSTRAINT uq_job_step_event_request UNIQUE (job_step_id, request_id),
    CONSTRAINT ck_job_step_event_quantity CHECK (event_kind = 'correct' OR (good_quantity >= 0 AND defect_quantity >= 0))
);
