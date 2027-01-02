-- V9: what a quality record's request held, so that the same request_id with anything else in it is refused (docs/quality.md).
ALTER TABLE quality_inspection ADD COLUMN request_hash char(64);
ALTER TABLE defect_log ADD COLUMN request_hash char(64);
ALTER TABLE nonconformity ADD COLUMN request_hash char(64);
