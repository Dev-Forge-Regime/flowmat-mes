-- V1: the items this service knows and how each is made (docs/adr/ADR-001). Users, projects, stock and costs are not here: a project
-- or a user is kept by id only.

-- The least MES needs of an item. A row copied from FlowMat keeps FlowMat's id (FlowMat ADR-081 C2d).
CREATE TABLE item (
    item_id varchar(50) PRIMARY KEY,
    project_id varchar(50) NOT NULL,
    item_code varchar(50) NOT NULL,
    item_name varchar(200) NOT NULL,
    unit_code varchar(30) NOT NULL,
    lot_managed boolean NOT NULL,
    active boolean NOT NULL,
    -- local: kept here. flowmat: a copy that is read here and changed in FlowMat.
    source varchar(20) NOT NULL CHECK (source IN ('local', 'flowmat')),
    copied_at timestamptz,
    version bigint NOT NULL,
    created_by varchar(50) NOT NULL,
    created_at timestamptz NOT NULL,
    updated_by varchar(50),
    updated_at timestamptz,
    CONSTRAINT uq_item_code UNIQUE (project_id, item_code),
    CONSTRAINT ck_item_copied CHECK ((source = 'flowmat') = (copied_at IS NOT NULL))
);

-- How an item is made; one for each item. The revisions hold the content.
CREATE TABLE routing (
    routing_id varchar(50) PRIMARY KEY,
    project_id varchar(50) NOT NULL,
    item_id varchar(50) NOT NULL REFERENCES item(item_id),
    -- The highest number given out; a deleted draft's number is not used again.
    last_revision_no integer NOT NULL,
    created_by varchar(50) NOT NULL,
    created_at timestamptz NOT NULL,
    CONSTRAINT uq_routing_item UNIQUE (item_id)
);
CREATE INDEX ix_routing_project ON routing(project_id);

CREATE TABLE routing_revision (
    routing_revision_id varchar(50) PRIMARY KEY,
    routing_id varchar(50) NOT NULL REFERENCES routing(routing_id),
    revision_no integer NOT NULL CHECK (revision_no > 0),
    revision_status varchar(20) NOT NULL CHECK (revision_status IN ('draft', 'approved', 'retired')),
    -- What the steps' run times and materials make, in the item's unit.
    base_quantity numeric(18,6) NOT NULL CHECK (base_quantity > 0),
    -- Inclusive days; a missing end is open.
    effective_from date,
    effective_to date,
    note varchar(1000),
    -- The FlowMat workflow revision it was published from, by value (FlowMat ADR-081 decision 2); null when written here.
    source_workflow_revision_id varchar(50),
    approved_by varchar(50),
    approved_at timestamptz,
    retired_by varchar(50),
    retired_at timestamptz,
    retire_reason varchar(500),
    version bigint NOT NULL,
    created_by varchar(50) NOT NULL,
    created_at timestamptz NOT NULL,
    updated_by varchar(50),
    updated_at timestamptz,
    CONSTRAINT uq_routing_revision_no UNIQUE (routing_id, revision_no),
    CONSTRAINT ck_routing_revision_days CHECK (effective_from IS NULL OR effective_to IS NULL OR effective_from <= effective_to),
    CONSTRAINT ck_routing_revision_approved CHECK (revision_status = 'draft' OR (approved_by IS NOT NULL AND approved_at IS NOT NULL)),
    CONSTRAINT ck_routing_revision_retired CHECK ((revision_status = 'retired') = (retired_at IS NOT NULL))
);
CREATE UNIQUE INDEX uq_routing_one_draft ON routing_revision(routing_id) WHERE revision_status = 'draft';

CREATE TABLE routing_step (
    routing_step_id varchar(50) PRIMARY KEY,
    routing_revision_id varchar(50) NOT NULL REFERENCES routing_revision(routing_revision_id) ON DELETE CASCADE,
    step_no integer NOT NULL CHECK (step_no > 0),
    step_name varchar(100) NOT NULL,
    work_center varchar(100),
    -- A machine by id, with its name when it was chosen. Machines are not kept here yet.
    equipment_id varchar(50),
    equipment_name varchar(200),
    setup_minutes numeric(18,6) NOT NULL CHECK (setup_minutes >= 0),
    -- For the revision's base quantity.
    run_minutes numeric(18,6) NOT NULL CHECK (run_minutes >= 0),
    work_condition varchar(1000),
    CONSTRAINT uq_routing_step_no UNIQUE (routing_revision_id, step_no),
    CONSTRAINT ck_routing_step_equipment CHECK ((equipment_id IS NULL) = (equipment_name IS NULL))
);

CREATE TABLE routing_step_material (
    routing_step_material_id varchar(50) PRIMARY KEY,
    routing_step_id varchar(50) NOT NULL REFERENCES routing_step(routing_step_id) ON DELETE CASCADE,
    line_no integer NOT NULL CHECK (line_no > 0),
    item_id varchar(50) NOT NULL REFERENCES item(item_id),
    -- For the revision's base quantity, in the material's own unit.
    quantity numeric(18,6) NOT NULL CHECK (quantity > 0),
    CONSTRAINT uq_routing_step_material UNIQUE (routing_step_id, item_id)
);
CREATE INDEX ix_routing_step_material_item ON routing_step_material(item_id);
