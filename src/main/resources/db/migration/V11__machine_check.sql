-- V11: the daily check of a machine before work (docs/machine-check.md). Nothing here is changed or removed once written: a list gets a new
-- version, and a wrong answer is replaced by another one that says why.

-- What to check, by version. The latest version whose day has come is in force; one without items means that nothing is checked any more.
CREATE TABLE machine_check_list (
    list_id varchar(50) PRIMARY KEY,
    project_id varchar(50) NOT NULL,
    equipment_id varchar(50) NOT NULL REFERENCES equipment(equipment_id),
    version_no integer NOT NULL CHECK (version_no > 0),
    effective_from date NOT NULL,
    created_by varchar(50) NOT NULL,
    created_at timestamptz NOT NULL,
    CONSTRAINT uq_machine_check_list_version UNIQUE (equipment_id, version_no)
);

CREATE TABLE machine_check_item (
    item_id varchar(50) PRIMARY KEY,
    list_id varchar(50) NOT NULL REFERENCES machine_check_list(list_id),
    item_no integer NOT NULL,
    question varchar(200) NOT NULL,
    measured boolean NOT NULL,
    unit varchar(20),
    lower_limit numeric(18,6),
    upper_limit numeric(18,6),
    CONSTRAINT uq_machine_check_item_no UNIQUE (list_id, item_no),
    CONSTRAINT ck_machine_check_item_measured CHECK (measured OR (unit IS NULL AND lower_limit IS NULL AND upper_limit IS NULL)),
    CONSTRAINT ck_machine_check_item_limits CHECK (lower_limit <= upper_limit)
);

-- One machine's check on one day, with the list it was asked by. A day without a row was missed and stays so.
CREATE TABLE machine_check_sheet (
    sheet_id varchar(50) PRIMARY KEY,
    project_id varchar(50) NOT NULL,
    equipment_id varchar(50) NOT NULL REFERENCES equipment(equipment_id),
    list_id varchar(50) NOT NULL REFERENCES machine_check_list(list_id),
    check_date date NOT NULL,
    request_id varchar(100) NOT NULL,
    checked_by varchar(50) NOT NULL,
    checked_at timestamptz NOT NULL,
    CONSTRAINT uq_machine_check_sheet_day UNIQUE (equipment_id, check_date),
    CONSTRAINT uq_machine_check_sheet_request UNIQUE (project_id, request_id)
);
CREATE INDEX ix_machine_check_sheet_day ON machine_check_sheet(project_id, check_date);

CREATE TABLE machine_check_answer (
    answer_id varchar(50) PRIMARY KEY,
    sheet_id varchar(50) NOT NULL REFERENCES machine_check_sheet(sheet_id),
    item_id varchar(50) NOT NULL REFERENCES machine_check_item(item_id),
    measured_value numeric(18,6),
    passed boolean NOT NULL,
    note varchar(500),
    answered_by varchar(50) NOT NULL,
    answered_at timestamptz NOT NULL,
    -- A correction: the answer it takes the place of, and why. An answer is replaced once; the one nobody replaced counts.
    replaces_id varchar(50) REFERENCES machine_check_answer(answer_id),
    replace_reason varchar(500),
    request_id varchar(100) NOT NULL,
    CONSTRAINT uq_machine_check_answer_replaces UNIQUE (replaces_id),
    CONSTRAINT ck_machine_check_answer_replaces CHECK ((replaces_id IS NULL) = (replace_reason IS NULL))
);
CREATE UNIQUE INDEX uq_machine_check_answer_first ON machine_check_answer(sheet_id, item_id) WHERE replaces_id IS NULL;
CREATE INDEX ix_machine_check_answer_sheet ON machine_check_answer(sheet_id);
CREATE INDEX ix_machine_check_answer_wrong ON machine_check_answer(answer_id) WHERE NOT passed;

-- What was done about something wrong. Until then it stays on the progress board.
CREATE TABLE machine_check_fix (
    answer_id varchar(50) PRIMARY KEY REFERENCES machine_check_answer(answer_id),
    done varchar(500) NOT NULL,
    done_by varchar(50) NOT NULL,
    done_at timestamptz NOT NULL
);
