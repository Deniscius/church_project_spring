ALTER TABLE administrative_audit_event ADD COLUMN request_id uuid;
ALTER TABLE administrative_audit_event ADD COLUMN outcome varchar(12) NOT NULL DEFAULT 'SUCCESS'
    CHECK(outcome IN ('SUCCESS','DENIED'));
CREATE INDEX idx_admin_audit_action_date ON administrative_audit_event(action,occurred_at DESC,id DESC);
CREATE INDEX idx_admin_audit_actor_date ON administrative_audit_event(actor_public_id,occurred_at DESC,id DESC)
    WHERE actor_public_id IS NOT NULL;
CREATE INDEX idx_admin_audit_request ON administrative_audit_event(request_id) WHERE request_id IS NOT NULL;
