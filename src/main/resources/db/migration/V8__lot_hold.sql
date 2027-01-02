-- V8: a failed inspection's request to FlowMat to hold its LOT, kept until FlowMat has answered (docs/quality.md "Holding a LOT").
CREATE TABLE lot_hold (
    hold_id varchar(50) PRIMARY KEY,
    project_id varchar(50) NOT NULL,
    inspection_id varchar(50) NOT NULL REFERENCES quality_inspection(inspection_id),
    lot_id varchar(50) NOT NULL,
    lot_no varchar(100),
    item_id varchar(50) NOT NULL,
    -- The stock record the request names. Chosen once: FlowMat knows a request sent again by its id and its contents.
    inventory_id varchar(50),
    -- waiting: not known to have arrived. held: the LOT is held. refused: FlowMat said no, and message says why.
    hold_status varchar(20) NOT NULL CHECK (hold_status IN ('waiting', 'held', 'refused')),
    message varchar(500),
    requested_by varchar(50) NOT NULL,
    requested_at timestamptz NOT NULL,
    answered_by varchar(50),
    answered_at timestamptz,
    CONSTRAINT uq_lot_hold_inspection UNIQUE (inspection_id),
    CONSTRAINT ck_lot_hold_answered CHECK ((hold_status = 'waiting') = (answered_at IS NULL))
);
CREATE INDEX ix_lot_hold_open ON lot_hold(project_id, requested_at) WHERE hold_status <> 'held';
