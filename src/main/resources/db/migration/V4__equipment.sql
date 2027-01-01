-- V4: equipment as it is in FlowMat after its V191, without the changeover rules on item attributes, which need attributes that
-- item copies do not carry yet (docs/equipment.md). Projects stay in FlowMat and are kept by id only; items are this service's copies.
CREATE TABLE equipment (
    equipment_id character varying(50) NOT NULL,
    project_id character varying(50) NOT NULL,
    equipment_code character varying(50),
    equipment_name character varying(100) NOT NULL,
    equipment_type character varying(50) NOT NULL,
    manufacturer character varying(100),
    model_name character varying(100),
    serial_no character varying(100),
    capacity_per_hour numeric(14,4),
    power_kwh numeric(10,4),
    water_liter numeric(14,4),
    equipment_status character varying(20) DEFAULT 'active'::character varying,
    location character varying(100),
    created_by character varying(50),
    updated_by character varying(50),
    created_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    deleted_yn character(1) DEFAULT 'N'::bpchar,
    efficiency_percent numeric(5,2),
    concurrent_work_orders_yn character(1) DEFAULT 'N'::bpchar NOT NULL,
    concurrent_work_orders_limit integer,
    CONSTRAINT ck_equipment_concurrent_work_orders CHECK ((concurrent_work_orders_yn = ANY (ARRAY['Y'::bpchar, 'N'::bpchar]))),
    CONSTRAINT ck_equipment_concurrent_work_orders_limit CHECK (((concurrent_work_orders_limit IS NULL) OR ((concurrent_work_orders_yn = 'Y'::bpchar) AND ((concurrent_work_orders_limit >= 2) AND (concurrent_work_orders_limit <= 99))))),
    CONSTRAINT ck_equipment_efficiency CHECK (((efficiency_percent IS NULL) OR ((efficiency_percent > (0)::numeric) AND (efficiency_percent <= (100)::numeric))))
);
CREATE TABLE equipment_calendar (
    equipment_id character varying(50) NOT NULL,
    shift_start time without time zone NOT NULL,
    shift_end time without time zone NOT NULL,
    work_days character varying(20) NOT NULL,
    updated_by character varying(50) NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    shift_id character varying(50) NOT NULL,
    schedule_id character varying(50) NOT NULL,
    CONSTRAINT ck_equipment_calendar_days CHECK (((work_days)::text ~ '^[1-7](,[1-7])*$'::text))
);
CREATE TABLE equipment_changeover (
    changeover_id character varying(50) NOT NULL,
    project_id character varying(50) NOT NULL,
    equipment_id character varying(50) NOT NULL,
    from_item_id character varying(50),
    to_item_id character varying(50),
    changeover_minutes integer NOT NULL,
    note character varying(500),
    created_by character varying(50),
    updated_by character varying(50),
    created_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    deleted_yn character(1) DEFAULT 'N'::bpchar NOT NULL,
    CONSTRAINT ck_equipment_changeover_deleted CHECK ((deleted_yn = ANY (ARRAY['Y'::bpchar, 'N'::bpchar]))),
    CONSTRAINT ck_equipment_changeover_minutes CHECK (((changeover_minutes > 0) AND (changeover_minutes <= 10080)))
);
CREATE TABLE equipment_day_history (
    history_id character varying(50) NOT NULL,
    equipment_id character varying(50) NOT NULL,
    change_kind character varying(10) NOT NULL,
    action character varying(10) NOT NULL,
    first_date date,
    last_date date,
    days_json jsonb,
    downtime_id character varying(50),
    downtime_type character varying(20),
    starts_at timestamp with time zone,
    ends_at timestamp with time zone,
    reason character varying(500),
    copied_from character varying(50),
    saved_by character varying(50) NOT NULL,
    saved_at timestamp with time zone NOT NULL,
    CONSTRAINT ck_equipment_day_history_kind CHECK (((((change_kind)::text = 'day'::text) AND (days_json IS NOT NULL) AND (first_date IS NOT NULL) AND (last_date >= first_date) AND (downtime_id IS NULL) AND (starts_at IS NULL) AND (ends_at IS NULL)) OR (((change_kind)::text = 'downtime'::text) AND (downtime_id IS NOT NULL) AND (starts_at IS NOT NULL) AND (ends_at > starts_at) AND (days_json IS NULL) AND (first_date IS NULL) AND (last_date IS NULL) AND (copied_from IS NULL)))),
    CONSTRAINT equipment_day_history_action_check CHECK (((action)::text = ANY ((ARRAY['saved'::character varying, 'removed'::character varying])::text[]))),
    CONSTRAINT equipment_day_history_change_kind_check CHECK (((change_kind)::text = ANY ((ARRAY['day'::character varying, 'downtime'::character varying])::text[])))
);
CREATE TABLE equipment_day_override (
    override_id character varying(50) NOT NULL,
    equipment_id character varying(50) NOT NULL,
    override_date date NOT NULL,
    shifts character varying(100) NOT NULL,
    reason character varying(200),
    updated_by character varying(50) NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    CONSTRAINT ck_equipment_day_override_shifts CHECK (((shifts)::text ~ '^([0-2][0-9]:[0-5][0-9]-[0-2][0-9]:[0-5][0-9](,[0-2][0-9]:[0-5][0-9]-[0-2][0-9]:[0-5][0-9]){0,5})?$'::text))
);
CREATE TABLE equipment_downtime (
    downtime_id character varying(50) NOT NULL,
    project_id character varying(50) NOT NULL,
    equipment_id character varying(50) NOT NULL,
    downtime_type character varying(20) NOT NULL,
    starts_at timestamp with time zone NOT NULL,
    ends_at timestamp with time zone NOT NULL,
    reason character varying(500),
    created_by character varying(50),
    updated_by character varying(50),
    created_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    deleted_yn character(1) DEFAULT 'N'::bpchar NOT NULL,
    CONSTRAINT ck_equipment_downtime_deleted CHECK ((deleted_yn = ANY (ARRAY['Y'::bpchar, 'N'::bpchar]))),
    CONSTRAINT ck_equipment_downtime_period CHECK ((ends_at > starts_at)),
    CONSTRAINT ck_equipment_downtime_type CHECK (((downtime_type)::text = ANY ((ARRAY['maintenance'::character varying, 'breakdown'::character varying, 'other'::character varying])::text[])))
);
CREATE TABLE equipment_hourly_cost (
    equipment_id character varying(50) NOT NULL,
    hourly_cost numeric(14,4),
    version bigint DEFAULT 0 NOT NULL,
    updated_by character varying(50) NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    CONSTRAINT ck_equipment_hourly_cost_nonnegative CHECK (((hourly_cost IS NULL) OR (hourly_cost >= (0)::numeric))),
    CONSTRAINT equipment_hourly_cost_version_check CHECK ((version >= 0))
);
CREATE TABLE equipment_hourly_cost_history (
    equipment_hourly_cost_history_id character varying(50) NOT NULL,
    equipment_id character varying(50) NOT NULL,
    previous_hourly_cost numeric(14,4),
    hourly_cost numeric(14,4),
    version bigint NOT NULL,
    changed_by character varying(50) NOT NULL,
    changed_at timestamp with time zone NOT NULL,
    CONSTRAINT equipment_hourly_cost_history_hourly_cost_check CHECK (((hourly_cost IS NULL) OR (hourly_cost >= (0)::numeric))),
    CONSTRAINT equipment_hourly_cost_history_previous_hourly_cost_check CHECK (((previous_hourly_cost IS NULL) OR (previous_hourly_cost >= (0)::numeric))),
    CONSTRAINT equipment_hourly_cost_history_version_check CHECK ((version >= 1))
);
CREATE TABLE equipment_schedule (
    schedule_id character varying(50) NOT NULL,
    equipment_id character varying(50) NOT NULL,
    effective_from date,
    updated_by character varying(50) NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    reason character varying(200)
);
CREATE TABLE equipment_schedule_history (
    history_id character varying(50) NOT NULL,
    equipment_id character varying(50) NOT NULL,
    schedule_id character varying(50) NOT NULL,
    effective_from date,
    action character varying(10) NOT NULL,
    reason character varying(200),
    shifts_json jsonb NOT NULL,
    saved_by character varying(50) NOT NULL,
    saved_at timestamp with time zone NOT NULL,
    CONSTRAINT equipment_schedule_history_action_check CHECK (((action)::text = ANY ((ARRAY['saved'::character varying, 'removed'::character varying])::text[])))
);
CREATE TABLE equipment_status_history (
    equipment_status_history_id character varying(50) NOT NULL,
    equipment_id character varying(50) NOT NULL,
    previous_status character varying(20),
    equipment_status character varying(20) NOT NULL,
    note character varying(200),
    changed_by character varying(50) NOT NULL,
    changed_at timestamp with time zone NOT NULL,
    CONSTRAINT ck_equipment_status_history_status CHECK (((equipment_status)::text = ANY ((ARRAY['active'::character varying, 'inactive'::character varying, 'maintenance'::character varying])::text[])))
);
ALTER TABLE ONLY equipment_day_history
    ADD CONSTRAINT equipment_day_history_pkey PRIMARY KEY (history_id);
ALTER TABLE ONLY equipment_hourly_cost_history
    ADD CONSTRAINT equipment_hourly_cost_history_pkey PRIMARY KEY (equipment_hourly_cost_history_id);
ALTER TABLE ONLY equipment_hourly_cost
    ADD CONSTRAINT equipment_hourly_cost_pkey PRIMARY KEY (equipment_id);
ALTER TABLE ONLY equipment_schedule_history
    ADD CONSTRAINT equipment_schedule_history_pkey PRIMARY KEY (history_id);
ALTER TABLE ONLY equipment_schedule
    ADD CONSTRAINT equipment_schedule_pkey PRIMARY KEY (schedule_id);
ALTER TABLE ONLY equipment
    ADD CONSTRAINT pk_equipment PRIMARY KEY (equipment_id);
ALTER TABLE ONLY equipment_calendar
    ADD CONSTRAINT pk_equipment_calendar PRIMARY KEY (shift_id);
ALTER TABLE ONLY equipment_changeover
    ADD CONSTRAINT pk_equipment_changeover PRIMARY KEY (changeover_id);
ALTER TABLE ONLY equipment_day_override
    ADD CONSTRAINT pk_equipment_day_override PRIMARY KEY (override_id);
ALTER TABLE ONLY equipment_downtime
    ADD CONSTRAINT pk_equipment_downtime PRIMARY KEY (downtime_id);
ALTER TABLE ONLY equipment_status_history
    ADD CONSTRAINT pk_equipment_status_history PRIMARY KEY (equipment_status_history_id);
ALTER TABLE ONLY equipment_day_override
    ADD CONSTRAINT uq_equipment_day_override_day UNIQUE (equipment_id, override_date);
CREATE INDEX idx_equipment_calendar_equipment ON equipment_calendar USING btree (equipment_id);
CREATE INDEX idx_equipment_downtime_equipment ON equipment_downtime USING btree (equipment_id, starts_at) WHERE (deleted_yn = 'N'::bpchar);
CREATE INDEX idx_equipment_project_id ON equipment USING btree (project_id);
CREATE INDEX ix_equipment_calendar_schedule ON equipment_calendar USING btree (schedule_id);
CREATE INDEX ix_equipment_day_history_equipment ON equipment_day_history USING btree (equipment_id, saved_at);
CREATE INDEX ix_equipment_hourly_cost_history ON equipment_hourly_cost_history USING btree (equipment_id, changed_at);
CREATE INDEX ix_equipment_schedule_history_equipment ON equipment_schedule_history USING btree (equipment_id, saved_at);
CREATE INDEX ix_equipment_status_history_equipment ON equipment_status_history USING btree (equipment_id, changed_at);
CREATE UNIQUE INDEX uq_equipment_changeover_pair ON equipment_changeover USING btree (equipment_id, COALESCE(from_item_id, ''::character varying), COALESCE(to_item_id, ''::character varying)) WHERE (deleted_yn = 'N'::bpchar);
CREATE UNIQUE INDEX uq_equipment_schedule_start ON equipment_schedule USING btree (equipment_id, COALESCE(effective_from, '0001-01-01'::date));
ALTER TABLE ONLY equipment_calendar
    ADD CONSTRAINT equipment_calendar_schedule_id_fkey FOREIGN KEY (schedule_id) REFERENCES equipment_schedule(schedule_id);
ALTER TABLE ONLY equipment_day_history
    ADD CONSTRAINT equipment_day_history_equipment_id_fkey FOREIGN KEY (equipment_id) REFERENCES equipment(equipment_id);
ALTER TABLE ONLY equipment_hourly_cost
    ADD CONSTRAINT equipment_hourly_cost_equipment_id_fkey FOREIGN KEY (equipment_id) REFERENCES equipment(equipment_id);
ALTER TABLE ONLY equipment_hourly_cost_history
    ADD CONSTRAINT equipment_hourly_cost_history_equipment_id_fkey FOREIGN KEY (equipment_id) REFERENCES equipment(equipment_id);
ALTER TABLE ONLY equipment_schedule
    ADD CONSTRAINT equipment_schedule_equipment_id_fkey FOREIGN KEY (equipment_id) REFERENCES equipment(equipment_id);
ALTER TABLE ONLY equipment_schedule_history
    ADD CONSTRAINT equipment_schedule_history_equipment_id_fkey FOREIGN KEY (equipment_id) REFERENCES equipment(equipment_id);
ALTER TABLE ONLY equipment_calendar
    ADD CONSTRAINT fk_equipment_calendar_equipment FOREIGN KEY (equipment_id) REFERENCES equipment(equipment_id);
ALTER TABLE ONLY equipment_changeover
    ADD CONSTRAINT fk_equipment_changeover_equipment FOREIGN KEY (equipment_id) REFERENCES equipment(equipment_id);
ALTER TABLE ONLY equipment_changeover
    ADD CONSTRAINT fk_equipment_changeover_from_item FOREIGN KEY (from_item_id) REFERENCES item(item_id);
ALTER TABLE ONLY equipment_changeover
    ADD CONSTRAINT fk_equipment_changeover_to_item FOREIGN KEY (to_item_id) REFERENCES item(item_id);
ALTER TABLE ONLY equipment_day_override
    ADD CONSTRAINT fk_equipment_day_override_equipment FOREIGN KEY (equipment_id) REFERENCES equipment(equipment_id);
ALTER TABLE ONLY equipment_downtime
    ADD CONSTRAINT fk_equipment_downtime_equipment FOREIGN KEY (equipment_id) REFERENCES equipment(equipment_id);
ALTER TABLE ONLY equipment_status_history
    ADD CONSTRAINT fk_equipment_status_history_equipment FOREIGN KEY (equipment_id) REFERENCES equipment(equipment_id);
