-- Evaluated on synthetic data in isolated PostgreSQL; preserve shared references.
CREATE INDEX idx_reversement_paroisse_created_active
    ON demande_reversement (paroisse_id, created_at DESC)
    WHERE status_del = false;

-- Non-unique: several accounting entries may legitimately share a reference.
CREATE INDEX idx_ecriture_reference_active
    ON ecriture_comptable (reference_externe)
    WHERE status_del = false;
