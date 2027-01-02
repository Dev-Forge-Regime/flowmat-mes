-- V5: workers' shifts, days off, attendance, hourly rates and premiums, as they are in FlowMat after its V191 (docs/workforce.md).
-- People and projects stay in FlowMat and are kept by id only. Nobody's data is copied here.
CREATE TABLE labor_premium_rule (
    rule_id character varying(50) NOT NULL,
    project_id character varying(50) NOT NULL,
    effective_from date NOT NULL,
    overtime_after_minutes integer,
    overtime_percent integer,
    night_start time without time zone,
    night_end time without time zone,
    night_percent integer,
    holiday_percent integer,
    reason character varying(200),
    set_by character varying(50) NOT NULL,
    set_at timestamp with time zone NOT NULL,
    removed_yn character(1) DEFAULT 'N'::bpchar NOT NULL,
    removed_by character varying(50),
    removed_at timestamp with time zone,
    weekly_overtime_after_minutes integer,
    weekly_overtime_percent integer,
    week_starts_on integer,
    rest_days_as_holidays_yn character(1) DEFAULT 'N'::bpchar NOT NULL,
    holiday_overtime_after_minutes integer,
    holiday_overtime_percent integer,
    user_id character varying(50),
    follow_project_yn character(1) DEFAULT 'N'::bpchar NOT NULL,
    CONSTRAINT ck_labor_premium_rule_follow CHECK (((follow_project_yn = 'N'::bpchar) OR ((user_id IS NOT NULL) AND (overtime_after_minutes IS NULL) AND (night_start IS NULL) AND (holiday_percent IS NULL) AND (weekly_overtime_after_minutes IS NULL)))),
    CONSTRAINT ck_labor_premium_rule_holiday_overtime CHECK ((((holiday_overtime_after_minutes IS NULL) AND (holiday_overtime_percent IS NULL)) OR ((holiday_overtime_after_minutes IS NOT NULL) AND (holiday_overtime_percent IS NOT NULL) AND (holiday_percent IS NOT NULL)))),
    CONSTRAINT ck_labor_premium_rule_night CHECK ((((night_start IS NULL) AND (night_end IS NULL) AND (night_percent IS NULL)) OR ((night_start IS NOT NULL) AND (night_end IS NOT NULL) AND (night_percent IS NOT NULL) AND (night_start <> night_end)))),
    CONSTRAINT ck_labor_premium_rule_overtime CHECK (((overtime_after_minutes IS NULL) = (overtime_percent IS NULL))),
    CONSTRAINT ck_labor_premium_rule_removed CHECK ((((removed_yn = 'N'::bpchar) AND (removed_by IS NULL) AND (removed_at IS NULL)) OR ((removed_yn = 'Y'::bpchar) AND (removed_by IS NOT NULL) AND (removed_at IS NOT NULL)))),
    CONSTRAINT ck_labor_premium_rule_rest_days CHECK (((rest_days_as_holidays_yn = 'N'::bpchar) OR (holiday_percent IS NOT NULL))),
    CONSTRAINT ck_labor_premium_rule_weekly CHECK ((((weekly_overtime_after_minutes IS NULL) AND (weekly_overtime_percent IS NULL) AND (week_starts_on IS NULL)) OR ((weekly_overtime_after_minutes IS NOT NULL) AND (weekly_overtime_percent IS NOT NULL) AND (week_starts_on IS NOT NULL)))),
    CONSTRAINT labor_premium_rule_follow_project_yn_check CHECK ((follow_project_yn = ANY (ARRAY['Y'::bpchar, 'N'::bpchar]))),
    CONSTRAINT labor_premium_rule_holiday_overtime_after_minutes_check CHECK (((holiday_overtime_after_minutes >= 1) AND (holiday_overtime_after_minutes <= 1440))),
    CONSTRAINT labor_premium_rule_holiday_overtime_percent_check CHECK (((holiday_overtime_percent >= 1) AND (holiday_overtime_percent <= 500))),
    CONSTRAINT labor_premium_rule_holiday_percent_check CHECK (((holiday_percent >= 1) AND (holiday_percent <= 500))),
    CONSTRAINT labor_premium_rule_night_percent_check CHECK (((night_percent >= 1) AND (night_percent <= 500))),
    CONSTRAINT labor_premium_rule_overtime_after_minutes_check CHECK (((overtime_after_minutes >= 1) AND (overtime_after_minutes <= 1440))),
    CONSTRAINT labor_premium_rule_overtime_percent_check CHECK (((overtime_percent >= 1) AND (overtime_percent <= 500))),
    CONSTRAINT labor_premium_rule_removed_yn_check CHECK ((removed_yn = ANY (ARRAY['Y'::bpchar, 'N'::bpchar]))),
    CONSTRAINT labor_premium_rule_rest_days_as_holidays_yn_check CHECK ((rest_days_as_holidays_yn = ANY (ARRAY['Y'::bpchar, 'N'::bpchar]))),
    CONSTRAINT labor_premium_rule_week_starts_on_check CHECK (((week_starts_on >= 1) AND (week_starts_on <= 7))),
    CONSTRAINT labor_premium_rule_weekly_overtime_after_minutes_check CHECK (((weekly_overtime_after_minutes >= 1) AND (weekly_overtime_after_minutes <= 10080))),
    CONSTRAINT labor_premium_rule_weekly_overtime_percent_check CHECK (((weekly_overtime_percent >= 1) AND (weekly_overtime_percent <= 500)))
);
CREATE TABLE worker_attendance (
    attendance_id character varying(50) NOT NULL,
    project_id character varying(50) NOT NULL,
    user_id character varying(50) NOT NULL,
    request_id uuid NOT NULL,
    work_date date NOT NULL,
    clock_in timestamp with time zone NOT NULL,
    clock_out timestamp with time zone,
    note character varying(200),
    recorded_by character varying(50) NOT NULL,
    recorded_at timestamp with time zone NOT NULL,
    cancelled_yn character(1) DEFAULT 'N'::bpchar NOT NULL,
    cancelled_by character varying(50),
    cancelled_at timestamp with time zone,
    cancel_reason character varying(500),
    CONSTRAINT ck_worker_attendance_cancel CHECK ((((cancelled_yn = 'N'::bpchar) AND (cancelled_by IS NULL) AND (cancelled_at IS NULL) AND (cancel_reason IS NULL)) OR ((cancelled_yn = 'Y'::bpchar) AND (cancelled_by IS NOT NULL) AND (cancelled_at IS NOT NULL) AND (cancel_reason IS NOT NULL)))),
    CONSTRAINT ck_worker_attendance_times CHECK (((clock_out IS NULL) OR ((clock_out > clock_in) AND (clock_out <= (clock_in + '24:00:00'::interval))))),
    CONSTRAINT worker_attendance_cancelled_yn_check CHECK ((cancelled_yn = ANY (ARRAY['Y'::bpchar, 'N'::bpchar])))
);
CREATE TABLE worker_day_history (
    history_id character varying(50) NOT NULL,
    project_id character varying(50) NOT NULL,
    user_id character varying(50) NOT NULL,
    change_kind character varying(10) NOT NULL,
    action character varying(10) NOT NULL,
    first_date date NOT NULL,
    last_date date NOT NULL,
    days_json jsonb,
    day_off_id character varying(50),
    reason character varying(200),
    copied_from character varying(50),
    saved_by character varying(50) NOT NULL,
    saved_at timestamp with time zone NOT NULL,
    CONSTRAINT ck_worker_day_history_dates CHECK ((last_date >= first_date)),
    CONSTRAINT ck_worker_day_history_kind CHECK (((((change_kind)::text = 'day'::text) AND (days_json IS NOT NULL) AND (day_off_id IS NULL)) OR (((change_kind)::text = 'day_off'::text) AND (day_off_id IS NOT NULL) AND (days_json IS NULL) AND (copied_from IS NULL)))),
    CONSTRAINT worker_day_history_action_check CHECK (((action)::text = ANY ((ARRAY['saved'::character varying, 'removed'::character varying])::text[]))),
    CONSTRAINT worker_day_history_change_kind_check CHECK (((change_kind)::text = ANY ((ARRAY['day'::character varying, 'day_off'::character varying])::text[])))
);
CREATE TABLE worker_day_off (
    day_off_id character varying(50) NOT NULL,
    project_id character varying(50) NOT NULL,
    user_id character varying(50) NOT NULL,
    first_day date NOT NULL,
    last_day date NOT NULL,
    reason character varying(200),
    created_by character varying(50) NOT NULL,
    created_at timestamp with time zone NOT NULL,
    CONSTRAINT ck_worker_day_off_range CHECK (((last_day >= first_day) AND ((last_day - first_day) <= 366)))
);
CREATE TABLE worker_day_shift (
    day_shift_id character varying(50) NOT NULL,
    project_id character varying(50) NOT NULL,
    user_id character varying(50) NOT NULL,
    work_date date NOT NULL,
    shifts character varying(100) NOT NULL,
    reason character varying(200),
    updated_by character varying(50) NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    CONSTRAINT ck_worker_day_shift_shifts CHECK (((shifts)::text ~ '^([0-2][0-9]:[0-5][0-9]-[0-2][0-9]:[0-5][0-9](,[0-2][0-9]:[0-5][0-9]-[0-2][0-9]:[0-5][0-9]){0,5})?$'::text))
);
CREATE TABLE worker_labor_rate (
    rate_id character varying(50) NOT NULL,
    project_id character varying(50) NOT NULL,
    user_id character varying(50) NOT NULL,
    hourly_rate numeric(14,4),
    effective_from date,
    reason character varying(200),
    set_by character varying(50) NOT NULL,
    set_at timestamp with time zone NOT NULL,
    removed_yn character(1) DEFAULT 'N'::bpchar NOT NULL,
    removed_by character varying(50),
    removed_at timestamp with time zone,
    CONSTRAINT ck_worker_labor_rate_removed CHECK ((((removed_yn = 'N'::bpchar) AND (removed_by IS NULL) AND (removed_at IS NULL)) OR ((removed_yn = 'Y'::bpchar) AND (removed_by IS NOT NULL) AND (removed_at IS NOT NULL)))),
    CONSTRAINT worker_labor_rate_hourly_rate_check CHECK (((hourly_rate IS NULL) OR (hourly_rate >= (0)::numeric))),
    CONSTRAINT worker_labor_rate_removed_yn_check CHECK ((removed_yn = ANY (ARRAY['Y'::bpchar, 'N'::bpchar])))
);
CREATE TABLE worker_rota (
    worker_rota_id character varying(50) NOT NULL,
    project_id character varying(50) NOT NULL,
    user_id character varying(50) NOT NULL,
    cycle_weeks integer NOT NULL,
    starts_on date NOT NULL,
    updated_by character varying(50) NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    schedule_id character varying(50) NOT NULL,
    CONSTRAINT worker_rota_cycle_weeks_check CHECK (((cycle_weeks >= 2) AND (cycle_weeks <= 8))),
    CONSTRAINT worker_rota_starts_on_check CHECK ((EXTRACT(isodow FROM starts_on) = (1)::numeric))
);
CREATE TABLE worker_schedule (
    schedule_id character varying(50) NOT NULL,
    project_id character varying(50) NOT NULL,
    user_id character varying(50) NOT NULL,
    effective_from date,
    updated_by character varying(50) NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    reason character varying(200)
);
CREATE TABLE worker_schedule_history (
    history_id character varying(50) NOT NULL,
    project_id character varying(50) NOT NULL,
    user_id character varying(50) NOT NULL,
    schedule_id character varying(50) NOT NULL,
    effective_from date,
    action character varying(10) NOT NULL,
    reason character varying(200),
    shifts_json jsonb NOT NULL,
    rota_weeks integer,
    rota_starts_on date,
    saved_by character varying(50) NOT NULL,
    saved_at timestamp with time zone NOT NULL,
    CONSTRAINT worker_schedule_history_action_check CHECK (((action)::text = ANY ((ARRAY['saved'::character varying, 'removed'::character varying])::text[]))),
    CONSTRAINT worker_schedule_history_rota_weeks_check CHECK (((rota_weeks IS NULL) OR ((rota_weeks >= 2) AND (rota_weeks <= 8))))
);
CREATE TABLE worker_shift (
    worker_shift_id character varying(50) NOT NULL,
    project_id character varying(50) NOT NULL,
    user_id character varying(50) NOT NULL,
    shift_start time without time zone NOT NULL,
    shift_end time without time zone NOT NULL,
    work_days character varying(20) NOT NULL,
    updated_by character varying(50) NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    rota_week integer DEFAULT 1 NOT NULL,
    schedule_id character varying(50) NOT NULL,
    CONSTRAINT ck_worker_shift_rota_week CHECK (((rota_week >= 1) AND (rota_week <= 8))),
    CONSTRAINT worker_shift_work_days_check CHECK (((work_days)::text ~ '^[1-7](,[1-7])*$'::text))
);
ALTER TABLE ONLY labor_premium_rule
    ADD CONSTRAINT labor_premium_rule_pkey PRIMARY KEY (rule_id);
ALTER TABLE ONLY worker_attendance
    ADD CONSTRAINT uq_worker_attendance_request UNIQUE (project_id, user_id, request_id);
ALTER TABLE ONLY worker_day_shift
    ADD CONSTRAINT uq_worker_day_shift UNIQUE (project_id, user_id, work_date);
ALTER TABLE ONLY worker_rota
    ADD CONSTRAINT uq_worker_rota_schedule UNIQUE (schedule_id);
ALTER TABLE ONLY worker_attendance
    ADD CONSTRAINT worker_attendance_pkey PRIMARY KEY (attendance_id);
ALTER TABLE ONLY worker_day_history
    ADD CONSTRAINT worker_day_history_pkey PRIMARY KEY (history_id);
ALTER TABLE ONLY worker_day_off
    ADD CONSTRAINT worker_day_off_pkey PRIMARY KEY (day_off_id);
ALTER TABLE ONLY worker_day_shift
    ADD CONSTRAINT worker_day_shift_pkey PRIMARY KEY (day_shift_id);
ALTER TABLE ONLY worker_labor_rate
    ADD CONSTRAINT worker_labor_rate_pkey PRIMARY KEY (rate_id);
ALTER TABLE ONLY worker_rota
    ADD CONSTRAINT worker_rota_pkey PRIMARY KEY (worker_rota_id);
ALTER TABLE ONLY worker_schedule_history
    ADD CONSTRAINT worker_schedule_history_pkey PRIMARY KEY (history_id);
ALTER TABLE ONLY worker_schedule
    ADD CONSTRAINT worker_schedule_pkey PRIMARY KEY (schedule_id);
ALTER TABLE ONLY worker_shift
    ADD CONSTRAINT worker_shift_pkey PRIMARY KEY (worker_shift_id);
CREATE INDEX ix_labor_premium_rule_project ON labor_premium_rule USING btree (project_id, effective_from);
CREATE INDEX ix_labor_premium_rule_worker ON labor_premium_rule USING btree (project_id, user_id, effective_from) WHERE (user_id IS NOT NULL);
CREATE INDEX ix_worker_attendance_worker ON worker_attendance USING btree (project_id, user_id, clock_in);
CREATE INDEX ix_worker_day_history_worker ON worker_day_history USING btree (project_id, user_id, saved_at);
CREATE INDEX ix_worker_day_off_worker ON worker_day_off USING btree (project_id, user_id, first_day);
CREATE INDEX ix_worker_labor_rate_worker ON worker_labor_rate USING btree (project_id, user_id, effective_from);
CREATE INDEX ix_worker_schedule_history_worker ON worker_schedule_history USING btree (project_id, user_id, saved_at);
CREATE INDEX ix_worker_shift_schedule ON worker_shift USING btree (schedule_id);
CREATE INDEX ix_worker_shift_worker ON worker_shift USING btree (project_id, user_id);
CREATE UNIQUE INDEX uq_worker_schedule_start ON worker_schedule USING btree (project_id, user_id, COALESCE(effective_from, '0001-01-01'::date));
ALTER TABLE ONLY worker_rota
    ADD CONSTRAINT worker_rota_schedule_id_fkey FOREIGN KEY (schedule_id) REFERENCES worker_schedule(schedule_id);
ALTER TABLE ONLY worker_shift
    ADD CONSTRAINT worker_shift_schedule_id_fkey FOREIGN KEY (schedule_id) REFERENCES worker_schedule(schedule_id);
