-- Account fraud and lifecycle metadata.

ALTER TABLE accounts ADD COLUMN block_reason VARCHAR(255);
ALTER TABLE accounts ADD COLUMN blocked_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE accounts ADD COLUMN closed_at TIMESTAMP WITH TIME ZONE;
