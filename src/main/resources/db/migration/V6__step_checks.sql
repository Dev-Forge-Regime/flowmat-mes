-- V6: what an operator checks on a step, and what they found (docs/jobs.md "Checks").
CREATE TABLE routing_step_check (
    routing_step_check_id varchar(50) PRIMARY KEY,
    routing_step_id varchar(50) NOT NULL REFERENCES routing_step(routing_step_id) ON DELETE CASCADE,
    check_no integer NOT NULL CHECK (check_no > 0),
    check_name varchar(200) NOT NULL,
    -- measured: a number is written down, in the unit. Otherwise the operator says whether it is right.
    measured boolean NOT NULL,
    unit varchar(30),
    lower_limit numeric(18,6),
    upper_limit numeric(18,6),
    -- The step cannot be finished without it.
    required boolean NOT NULL,
    CONSTRAINT uq_routing_step_check_no UNIQUE (routing_step_id, check_no),
    CONSTRAINT uq_routing_step_check_name UNIQUE (routing_step_id, check_name),
    CONSTRAINT ck_routing_step_check_measured CHECK (measured OR (unit IS NULL AND lower_limit IS NULL AND upper_limit IS NULL)),
    CONSTRAINT ck_routing_step_check_limits CHECK (lower_limit <= upper_limit)
);

-- Every check made, in order. Never changed or removed; the last one of each check counts.
CREATE TABLE job_step_check (
    job_step_check_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    job_step_id varchar(50) NOT NULL REFERENCES job_step(job_step_id),
    routing_step_check_id varchar(50) NOT NULL REFERENCES routing_step_check(routing_step_check_id),
    request_id varchar(100) NOT NULL,
    measured_value numeric(18,6),
    passed boolean NOT NULL,
    note varchar(500),
    user_id varchar(50) NOT NULL,
    happened_at timestamptz NOT NULL,
    CONSTRAINT uq_job_step_check_request UNIQUE (job_step_id, request_id)
);
CREATE INDEX ix_job_step_check_latest ON job_step_check(job_step_id, routing_step_check_id, job_step_check_id DESC);
