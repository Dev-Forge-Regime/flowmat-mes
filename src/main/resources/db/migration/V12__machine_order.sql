-- V12: the order of work a foreman gives a machine by hand (docs/machine-order.md). Each change is a whole new order, and the newest counts.
CREATE TABLE machine_order (
    order_id varchar(50) PRIMARY KEY,
    project_id varchar(50) NOT NULL,
    equipment_id varchar(50) NOT NULL REFERENCES equipment(equipment_id),
    version_no integer NOT NULL CHECK (version_no > 0),
    changed_by varchar(50) NOT NULL,
    changed_at timestamptz NOT NULL,
    CONSTRAINT uq_machine_order_version UNIQUE (equipment_id, version_no)
);

-- A step that is in no order is not lost: it follows the ones that are, by day and number.
CREATE TABLE machine_order_step (
    order_id varchar(50) NOT NULL REFERENCES machine_order(order_id),
    position integer NOT NULL CHECK (position > 0),
    job_step_id varchar(50) NOT NULL REFERENCES job_step(job_step_id),
    PRIMARY KEY (order_id, position),
    CONSTRAINT uq_machine_order_step UNIQUE (order_id, job_step_id)
);
