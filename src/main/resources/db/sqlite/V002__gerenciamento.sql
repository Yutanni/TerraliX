-- Terrenos abandonados liberam a área, mas os dados ficam por um prazo para a administração restaurar.
ALTER TABLE claims ADD COLUMN abandoned_at INTEGER;
CREATE INDEX idx_claims_abandoned ON claims (abandoned_at);

-- Restrita: o cargo no terreno não dá acesso à subdivisão, só as regras dela.
ALTER TABLE claim_subdivisions ADD COLUMN restricted INTEGER NOT NULL DEFAULT 0 CHECK (restricted IN (0, 1));

-- Convites resolvidos continuam na tabela como histórico.
CREATE TABLE claim_invites (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    claim_id    INTEGER NOT NULL REFERENCES claims (id) ON DELETE CASCADE,
    player_uuid TEXT    NOT NULL,
    invited_by  TEXT    NOT NULL,
    role        TEXT    NOT NULL CHECK (role IN ('ADMIN', 'MODERATOR', 'BUILDER', 'MEMBER')),
    status      TEXT    NOT NULL DEFAULT 'PENDING'
                CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELLED', 'EXPIRED')),
    created_at  INTEGER NOT NULL,
    expires_at  INTEGER NOT NULL,
    resolved_at INTEGER
);
CREATE UNIQUE INDEX uq_claim_invites_pending ON claim_invites (claim_id, player_uuid) WHERE status = 'PENDING';
CREATE INDEX idx_claim_invites_status ON claim_invites (status, expires_at);
CREATE INDEX idx_claim_invites_claim ON claim_invites (claim_id, created_at);
