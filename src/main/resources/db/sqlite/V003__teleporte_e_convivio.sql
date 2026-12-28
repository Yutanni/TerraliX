-- Compras que somam aos limites do nível, e a cor dos limites do terreno.
ALTER TABLE claims ADD COLUMN extra_area INTEGER NOT NULL DEFAULT 0;
ALTER TABLE claims ADD COLUMN extra_members INTEGER NOT NULL DEFAULT 0;
ALTER TABLE claims ADD COLUMN extra_subdivisions INTEGER NOT NULL DEFAULT 0;
ALTER TABLE claims ADD COLUMN color TEXT;

CREATE TABLE player_extras (
    player_uuid TEXT    PRIMARY KEY,
    claims      INTEGER NOT NULL DEFAULT 0
);

-- BLOCKED: não entra no terreno. GUEST: pode visitar um terreno que só recebe convidados.
CREATE TABLE claim_access_list (
    claim_id    INTEGER NOT NULL REFERENCES claims (id) ON DELETE CASCADE,
    player_uuid TEXT    NOT NULL,
    kind        TEXT    NOT NULL CHECK (kind IN ('BLOCKED', 'GUEST')),
    added_by    TEXT    NOT NULL,
    added_at    INTEGER NOT NULL,
    PRIMARY KEY (claim_id, player_uuid)
);

-- Quem player_uuid não quer receber: pedidos de teleporte e correio.
CREATE TABLE player_blocks (
    player_uuid  TEXT NOT NULL,
    blocked_uuid TEXT NOT NULL,
    PRIMARY KEY (player_uuid, blocked_uuid)
);

CREATE TABLE home_shares (
    home_id     INTEGER NOT NULL REFERENCES homes (id) ON DELETE CASCADE,
    player_uuid TEXT    NOT NULL,
    PRIMARY KEY (home_id, player_uuid)
);
CREATE INDEX idx_home_shares_player ON home_shares (player_uuid);

CREATE TABLE home_uses (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    home_id     INTEGER NOT NULL REFERENCES homes (id) ON DELETE CASCADE,
    player_uuid TEXT    NOT NULL,
    used_at     INTEGER NOT NULL
);
CREATE INDEX idx_home_uses_home ON home_uses (home_id, used_at);

CREATE TABLE claim_ratings (
    claim_id    INTEGER NOT NULL REFERENCES claims (id) ON DELETE CASCADE,
    player_uuid TEXT    NOT NULL,
    stars       INTEGER NOT NULL CHECK (stars BETWEEN 1 AND 5),
    comment     TEXT    NOT NULL DEFAULT '',
    created_at  INTEGER NOT NULL,
    PRIMARY KEY (claim_id, player_uuid)
);

-- O portal fica em um bloco do terreno e leva à entrada de outro.
CREATE TABLE claim_portals (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    claim_id        INTEGER NOT NULL REFERENCES claims (id) ON DELETE CASCADE,
    target_claim_id INTEGER NOT NULL REFERENCES claims (id) ON DELETE CASCADE,
    x               INTEGER NOT NULL,
    y               INTEGER NOT NULL,
    z               INTEGER NOT NULL,
    created_at      INTEGER NOT NULL,
    UNIQUE (claim_id, x, y, z)
);
CREATE INDEX idx_claim_portals_target ON claim_portals (target_claim_id);

CREATE TABLE rental_offers (
    subdivision_id INTEGER PRIMARY KEY REFERENCES claim_subdivisions (id) ON DELETE CASCADE,
    price          REAL    NOT NULL CHECK (price >= 0),
    period_seconds INTEGER NOT NULL CHECK (period_seconds > 0),
    created_at     INTEGER NOT NULL
);

-- Sem chave estrangeira de propósito: o histórico sobrevive à exclusão do terreno.
CREATE TABLE rental_payments (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    rental_id     INTEGER NOT NULL,
    claim_id      INTEGER NOT NULL,
    place         TEXT    NOT NULL,
    payer_uuid    TEXT    NOT NULL,
    receiver_uuid TEXT    NOT NULL,
    amount        REAL    NOT NULL,
    kind          TEXT    NOT NULL CHECK (kind IN ('RENT', 'RENEWAL', 'REFUND')),
    paid_at       INTEGER NOT NULL
);
CREATE INDEX idx_rental_payments_payer ON rental_payments (payer_uuid, paid_at);
CREATE INDEX idx_rental_payments_receiver ON rental_payments (receiver_uuid, paid_at);

-- from_uuid nulo: aviso do próprio plugin.
CREATE TABLE player_mail (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    to_uuid    TEXT    NOT NULL,
    from_uuid  TEXT,
    body       TEXT    NOT NULL,
    created_at INTEGER NOT NULL,
    read_at    INTEGER
);
CREATE INDEX idx_player_mail_to ON player_mail (to_uuid, created_at);

-- Último aviso dado a um terreno parado, e a decisão da administração.
CREATE TABLE claim_inactivity (
    claim_id   INTEGER PRIMARY KEY REFERENCES claims (id) ON DELETE CASCADE,
    stage      TEXT    NOT NULL CHECK (stage IN ('FIRST_WARNING', 'SECOND_WARNING', 'REVIEW', 'KEPT')),
    changed_at INTEGER NOT NULL
);

-- Marca as alterações de blocos que um rollback já desfez.
ALTER TABLE claim_logs ADD COLUMN rolled_back INTEGER NOT NULL DEFAULT 0 CHECK (rolled_back IN (0, 1));
CREATE INDEX idx_claim_logs_action ON claim_logs (action, created_at);
