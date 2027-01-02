-- V7: inspection standards, inspections, defects and nonconformities, as they are in FlowMat after its V191 (docs/quality.md).
-- A job stands where FlowMat has a production run. A LOT stays in FlowMat and is kept by id, with its number at the time.
CREATE TABLE corrective_action (
    corrective_action_id character varying(50) NOT NULL,
    nonconformity_id character varying(50) NOT NULL,
    action_no integer NOT NULL,
    action_type character varying(20) NOT NULL,
    description character varying(1000) NOT NULL,
    owner_id character varying(50),
    due_date date,
    status character varying(20) DEFAULT 'open'::character varying NOT NULL,
    result_note character varying(1000),
    created_by character varying(50) NOT NULL,
    created_at timestamp with time zone NOT NULL,
    finished_by character varying(50),
    finished_at timestamp with time zone,
    CONSTRAINT ck_corrective_action_finished CHECK ((((status)::text = 'open'::text) = (finished_at IS NULL))),
    CONSTRAINT ck_corrective_action_status CHECK (((status)::text = ANY ((ARRAY['open'::character varying, 'done'::character varying, 'cancelled'::character varying])::text[]))),
    CONSTRAINT ck_corrective_action_type CHECK (((action_type)::text = ANY ((ARRAY['correction'::character varying, 'corrective'::character varying, 'preventive'::character varying])::text[])))
);
CREATE TABLE defect_log (
    defect_log_id character varying(50) NOT NULL,
    project_id character varying(50) NOT NULL,
    request_id character varying(100),
    job_id character varying(50),
    item_id character varying(50) NOT NULL,
    lot_id character varying(50),
    lot_no character varying(100),
    inspection_id character varying(50),
    defect_code character varying(50),
    defect_type character varying(50),
    defect_location character varying(100),
    quantity numeric(14,4) NOT NULL,
    severity character varying(20) DEFAULT 'minor'::character varying,
    reason text,
    action_taken text,
    image_url character varying(255),
    resolved_yn character(1) DEFAULT 'N'::bpchar,
    resolved_at timestamp with time zone,
    detected_at timestamp with time zone,
    logged_by character varying(50),
    resolved_by character varying(50),
    logged_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE inspection_standard (
    standard_id character varying(50) NOT NULL,
    project_id character varying(50) NOT NULL,
    item_id character varying(50) NOT NULL,
    inspection_type character varying(50) NOT NULL,
    stage character varying(20) DEFAULT 'production'::character varying NOT NULL,
    standard_min numeric(14,4),
    standard_max numeric(14,4),
    unit character varying(20),
    required_yn character(1) DEFAULT 'N'::bpchar NOT NULL,
    active_yn character(1) DEFAULT 'Y'::bpchar NOT NULL,
    note character varying(500),
    created_by character varying(50),
    updated_by character varying(50),
    created_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    deleted_yn character(1) DEFAULT 'N'::bpchar NOT NULL,
    CONSTRAINT ck_inspection_standard_active CHECK ((active_yn = ANY (ARRAY['Y'::bpchar, 'N'::bpchar]))),
    CONSTRAINT ck_inspection_standard_deleted CHECK ((deleted_yn = ANY (ARRAY['Y'::bpchar, 'N'::bpchar]))),
    CONSTRAINT ck_inspection_standard_limits CHECK (((standard_min IS NULL) OR (standard_max IS NULL) OR (standard_min <= standard_max))),
    CONSTRAINT ck_inspection_standard_required CHECK ((required_yn = ANY (ARRAY['Y'::bpchar, 'N'::bpchar]))),
    CONSTRAINT ck_inspection_standard_stage CHECK (((stage)::text = ANY ((ARRAY['receipt'::character varying, 'production'::character varying, 'any'::character varying])::text[])))
);
CREATE TABLE nonconformity (
    nonconformity_id character varying(50) NOT NULL,
    project_id character varying(50) NOT NULL,
    request_id character varying(100),
    ncr_no character varying(20) NOT NULL,
    title character varying(200) NOT NULL,
    description character varying(2000),
    severity character varying(20) NOT NULL,
    status character varying(20) DEFAULT 'open'::character varying NOT NULL,
    item_id character varying(50),
    lot_id character varying(50),
    lot_no character varying(100),
    job_id character varying(50),
    root_cause character varying(2000),
    disposition character varying(30) DEFAULT 'pending'::character varying NOT NULL,
    raised_by character varying(50) NOT NULL,
    raised_at timestamp with time zone NOT NULL,
    closed_by character varying(50),
    closed_at timestamp with time zone,
    closure_note character varying(1000),
    verification_result character varying(20),
    verification_note character varying(1000),
    verified_by character varying(50),
    verified_at timestamp with time zone,
    verification_due_date date,
    CONSTRAINT ck_nonconformity_closed CHECK ((((status)::text = 'open'::text) = (closed_at IS NULL))),
    CONSTRAINT ck_nonconformity_disposition CHECK (((disposition)::text = ANY ((ARRAY['pending'::character varying, 'use_as_is'::character varying, 'rework'::character varying, 'scrap'::character varying, 'return_to_supplier'::character varying])::text[]))),
    CONSTRAINT ck_nonconformity_severity CHECK (((severity)::text = ANY ((ARRAY['minor'::character varying, 'major'::character varying, 'critical'::character varying])::text[]))),
    CONSTRAINT ck_nonconformity_status CHECK (((status)::text = ANY ((ARRAY['open'::character varying, 'closed'::character varying, 'cancelled'::character varying])::text[]))),
    CONSTRAINT ck_nonconformity_verification CHECK ((((verification_result IS NULL) AND (verified_by IS NULL) AND (verified_at IS NULL)) OR (((verification_result)::text = ANY ((ARRAY['effective'::character varying, 'not_effective'::character varying])::text[])) AND (verified_by IS NOT NULL) AND (verified_at IS NOT NULL) AND ((status)::text = 'closed'::text)))),
    CONSTRAINT ck_nonconformity_verification_due CHECK (((verification_due_date IS NULL) OR ((status)::text = 'closed'::text)))
);
CREATE TABLE nonconformity_defect (
    nonconformity_defect_id character varying(50) NOT NULL,
    nonconformity_id character varying(50) NOT NULL,
    defect_log_id character varying(50) NOT NULL
);
CREATE TABLE quality_inspection (
    inspection_id character varying(50) NOT NULL,
    project_id character varying(50) NOT NULL,
    request_id character varying(100),
    job_id character varying(50),
    item_id character varying(50),
    lot_id character varying(50),
    lot_no character varying(100),
    inspection_type character varying(50),
    result_status character varying(20) DEFAULT 'pending'::character varying,
    measured_value numeric(14,4),
    standard_min numeric(14,4),
    standard_max numeric(14,4),
    unit character varying(20),
    note text,
    inspected_by character varying(50),
    inspected_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    standard_id character varying(50)
);
ALTER TABLE ONLY corrective_action
    ADD CONSTRAINT pk_corrective_action PRIMARY KEY (corrective_action_id);
ALTER TABLE ONLY defect_log
    ADD CONSTRAINT pk_defect_log PRIMARY KEY (defect_log_id);
ALTER TABLE ONLY inspection_standard
    ADD CONSTRAINT pk_inspection_standard PRIMARY KEY (standard_id);
ALTER TABLE ONLY nonconformity
    ADD CONSTRAINT pk_nonconformity PRIMARY KEY (nonconformity_id);
ALTER TABLE ONLY nonconformity_defect
    ADD CONSTRAINT pk_nonconformity_defect PRIMARY KEY (nonconformity_defect_id);
ALTER TABLE ONLY quality_inspection
    ADD CONSTRAINT pk_quality_inspection PRIMARY KEY (inspection_id);
ALTER TABLE ONLY corrective_action
    ADD CONSTRAINT uq_corrective_action_no UNIQUE (nonconformity_id, action_no);
ALTER TABLE ONLY nonconformity_defect
    ADD CONSTRAINT uq_nonconformity_defect UNIQUE (defect_log_id);
CREATE INDEX idx_defect_log_inspection_id ON defect_log USING btree (inspection_id);
CREATE INDEX idx_defect_log_item_id ON defect_log USING btree (item_id);
CREATE INDEX idx_defect_log_logged_by ON defect_log USING btree (logged_by);
CREATE INDEX idx_defect_log_lot_id ON defect_log USING btree (lot_id);
CREATE INDEX idx_defect_log_job_id ON defect_log USING btree (job_id);
CREATE INDEX idx_defect_log_project_id ON defect_log USING btree (project_id);
CREATE INDEX idx_defect_log_resolved_by ON defect_log USING btree (resolved_by);
CREATE INDEX idx_inspection_standard_project ON inspection_standard USING btree (project_id);
CREATE INDEX idx_nonconformity_defect_ncr ON nonconformity_defect USING btree (nonconformity_id);
CREATE INDEX idx_quality_inspection_inspected_by ON quality_inspection USING btree (inspected_by);
CREATE INDEX idx_quality_inspection_item_id ON quality_inspection USING btree (item_id);
CREATE INDEX idx_quality_inspection_lot_id ON quality_inspection USING btree (lot_id);
CREATE INDEX idx_quality_inspection_job_id ON quality_inspection USING btree (job_id);
CREATE INDEX idx_quality_inspection_project_id ON quality_inspection USING btree (project_id);
CREATE UNIQUE INDEX uq_inspection_standard_check ON inspection_standard USING btree (item_id, lower((inspection_type)::text), stage) WHERE (deleted_yn = 'N'::bpchar);
CREATE UNIQUE INDEX uq_nonconformity_no ON nonconformity USING btree (project_id, ncr_no);
ALTER TABLE ONLY corrective_action
    ADD CONSTRAINT fk_corrective_action_ncr FOREIGN KEY (nonconformity_id) REFERENCES nonconformity(nonconformity_id);
ALTER TABLE ONLY inspection_standard
    ADD CONSTRAINT fk_inspection_standard_item FOREIGN KEY (item_id) REFERENCES item(item_id);
ALTER TABLE ONLY nonconformity_defect
    ADD CONSTRAINT fk_nonconformity_defect_defect FOREIGN KEY (defect_log_id) REFERENCES defect_log(defect_log_id);
ALTER TABLE ONLY nonconformity_defect
    ADD CONSTRAINT fk_nonconformity_defect_ncr FOREIGN KEY (nonconformity_id) REFERENCES nonconformity(nonconformity_id);
ALTER TABLE ONLY nonconformity
    ADD CONSTRAINT fk_nonconformity_item FOREIGN KEY (item_id) REFERENCES item(item_id);
ALTER TABLE ONLY quality_inspection
    ADD CONSTRAINT fk_quality_inspection_standard FOREIGN KEY (standard_id) REFERENCES inspection_standard(standard_id);
CREATE UNIQUE INDEX uq_quality_inspection_request ON quality_inspection (project_id, request_id);
ALTER TABLE ONLY quality_inspection
    ADD CONSTRAINT fk_quality_inspection_job FOREIGN KEY (job_id) REFERENCES job(job_id);
CREATE UNIQUE INDEX uq_defect_log_request ON defect_log (project_id, request_id);
ALTER TABLE ONLY defect_log
    ADD CONSTRAINT fk_defect_log_job FOREIGN KEY (job_id) REFERENCES job(job_id);
CREATE UNIQUE INDEX uq_nonconformity_request ON nonconformity (project_id, request_id);
ALTER TABLE ONLY nonconformity
    ADD CONSTRAINT fk_nonconformity_job FOREIGN KEY (job_id) REFERENCES job(job_id);
CREATE INDEX idx_quality_inspection_page ON quality_inspection (project_id, inspected_at, inspection_id);
CREATE INDEX idx_defect_log_page ON defect_log (project_id, logged_at, defect_log_id);
CREATE INDEX idx_nonconformity_page ON nonconformity (project_id, raised_at, nonconformity_id);
