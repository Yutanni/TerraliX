-- UUIDs em texto; datas em milissegundos desde 1970 (UTC); booleanos em 0/1.
-- Terrenos são retângulos que valem da base ao topo do mundo.

CREATE TABLE claims (
    id               INTEGER PRIMARY KEY AUTOINCREMENT,
    owner_uuid       TEXT    NOT NULL,
    world_uuid       TEXT    NOT NULL,
    min_x            INTEGER NOT NULL,
    min_z            INTEGER NOT NULL,
    max_x            INTEGER NOT NULL,
    max_z            INTEGER NOT NULL,
    name             TEXT    NOT NULL,
    description      TEXT    NOT NULL DEFAULT '',
    level            INTEGER NOT NULL DEFAULT 1 CHECK (level >= 1),
    access           TEXT    NOT NULL DEFAULT 'PRIVATE'
                     CHECK (access IN ('PRIVATE', 'PUBLIC', 'REQUEST', 'INVITE')),
    category         TEXT,
    welcome_message  TEXT,
    entry_x          REAL,
    entry_y          REAL,
    entry_z          REAL,
    entry_yaw        REAL,
    entry_pitch      REAL,
    created_at       INTEGER NOT NULL,
    last_activity_at INTEGER NOT NULL,
    CHECK (min_x <= max_x AND min_z <= max_z)
);
CREATE INDEX idx_claims_owner ON claims (owner_uuid);
CREATE INDEX idx_claims_area ON claims (world_uuid, min_x, max_x, min_z, max_z);
CREATE INDEX idx_claims_activity ON claims (last_activity_at);

-- O proprietário fica só em claims.owner_uuid, para não haver duas fontes.
CREATE TABLE claim_members (
    claim_id    INTEGER NOT NULL REFERENCES claims (id) ON DELETE CASCADE,
    player_uuid TEXT    NOT NULL,
    role        TEXT    NOT NULL CHECK (role IN ('ADMIN', 'MODERATOR', 'BUILDER', 'MEMBER')),
    added_by    TEXT    NOT NULL,
    added_at    INTEGER NOT NULL,
    PRIMARY KEY (claim_id, player_uuid)
);
CREATE INDEX idx_claim_members_player ON claim_members (player_uuid);

CREATE TABLE claim_subdivisions (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    claim_id   INTEGER NOT NULL REFERENCES claims (id) ON DELETE CASCADE,
    name       TEXT    NOT NULL,
    min_x      INTEGER NOT NULL,
    min_y      INTEGER NOT NULL,
    min_z      INTEGER NOT NULL,
    max_x      INTEGER NOT NULL,
    max_y      INTEGER NOT NULL,
    max_z      INTEGER NOT NULL,
    created_at INTEGER NOT NULL,
    CHECK (min_x <= max_x AND min_y <= max_y AND min_z <= max_z),
    UNIQUE (claim_id, name)
);

-- subject: nome do cargo (ROLE) ou UUID (PLAYER).
-- subdivision_id nulo: a regra vale para o terreno inteiro.
CREATE TABLE claim_permissions (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    claim_id       INTEGER NOT NULL REFERENCES claims (id) ON DELETE CASCADE,
    subdivision_id INTEGER REFERENCES claim_subdivisions (id) ON DELETE CASCADE,
    subject_type   TEXT    NOT NULL CHECK (subject_type IN ('ROLE', 'PLAYER')),
    subject        TEXT    NOT NULL,
    permission     TEXT    NOT NULL,
    allowed        INTEGER NOT NULL CHECK (allowed IN (0, 1))
);
CREATE UNIQUE INDEX uq_claim_permissions
    ON claim_permissions (claim_id, COALESCE(subdivision_id, 0), subject_type, subject, permission);
CREATE INDEX idx_claim_permissions_subdivision ON claim_permissions (subdivision_id);

CREATE TABLE homes (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    owner_uuid  TEXT    NOT NULL,
    name        TEXT    NOT NULL COLLATE NOCASE,
    description TEXT    NOT NULL DEFAULT '',
    world_uuid  TEXT    NOT NULL,
    x           REAL    NOT NULL,
    y           REAL    NOT NULL,
    z           REAL    NOT NULL,
    yaw         REAL    NOT NULL,
    pitch       REAL    NOT NULL,
    is_primary  INTEGER NOT NULL DEFAULT 0 CHECK (is_primary IN (0, 1)),
    created_at  INTEGER NOT NULL,
    UNIQUE (owner_uuid, name)
);
CREATE UNIQUE INDEX uq_homes_primary ON homes (owner_uuid) WHERE is_primary = 1;

CREATE TABLE warps (
    id               INTEGER PRIMARY KEY AUTOINCREMENT,
    name             TEXT    NOT NULL COLLATE NOCASE UNIQUE,
    description      TEXT    NOT NULL DEFAULT '',
    icon             TEXT,
    permission       TEXT,
    cost             REAL    NOT NULL DEFAULT 0 CHECK (cost >= 0),
    cooldown_seconds INTEGER NOT NULL DEFAULT 0 CHECK (cooldown_seconds >= 0),
    world_uuid       TEXT    NOT NULL,
    x                REAL    NOT NULL,
    y                REAL    NOT NULL,
    z                REAL    NOT NULL,
    yaw              REAL    NOT NULL,
    pitch            REAL    NOT NULL,
    created_by       TEXT    NOT NULL,
    created_at       INTEGER NOT NULL
);

-- Histórico: pedidos em aberto duram segundos e ficam na memória.
CREATE TABLE teleport_requests (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    requester_uuid TEXT    NOT NULL,
    target_uuid    TEXT    NOT NULL,
    type           TEXT    NOT NULL CHECK (type IN ('TO_TARGET', 'TO_REQUESTER')),
    outcome        TEXT    NOT NULL CHECK (outcome IN ('ACCEPTED', 'DENIED', 'CANCELLED', 'EXPIRED')),
    created_at     INTEGER NOT NULL,
    resolved_at    INTEGER NOT NULL
);
CREATE INDEX idx_teleport_requests_requester ON teleport_requests (requester_uuid, created_at);
CREATE INDEX idx_teleport_requests_target ON teleport_requests (target_uuid, created_at);

CREATE TABLE claim_visits (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    claim_id     INTEGER NOT NULL REFERENCES claims (id) ON DELETE CASCADE,
    visitor_uuid TEXT    NOT NULL,
    entered_at   INTEGER NOT NULL,
    left_at      INTEGER,
    CHECK (left_at IS NULL OR left_at >= entered_at)
);
CREATE INDEX idx_claim_visits_claim ON claim_visits (claim_id, entered_at);
CREATE INDEX idx_claim_visits_visitor ON claim_visits (visitor_uuid, entered_at);

-- Sem chave estrangeira de propósito: o histórico sobrevive à exclusão do terreno.
CREATE TABLE claim_logs (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    claim_id     INTEGER,
    actor_uuid   TEXT,
    action       TEXT    NOT NULL,
    world_uuid   TEXT,
    x            INTEGER,
    y            INTEGER,
    z            INTEGER,
    block_before TEXT,
    block_after  TEXT,
    details      TEXT,
    created_at   INTEGER NOT NULL
);
CREATE INDEX idx_claim_logs_claim ON claim_logs (claim_id, created_at);
CREATE INDEX idx_claim_logs_actor ON claim_logs (actor_uuid, created_at);
CREATE INDEX idx_claim_logs_position ON claim_logs (world_uuid, x, z);
CREATE INDEX idx_claim_logs_created ON claim_logs (created_at);

CREATE TABLE player_settings (
    player_uuid TEXT NOT NULL,
    setting     TEXT NOT NULL,
    value       TEXT NOT NULL,
    PRIMARY KEY (player_uuid, setting)
);

-- Contratos encerrados continuam na tabela como histórico.
CREATE TABLE claim_rentals (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    subdivision_id INTEGER NOT NULL REFERENCES claim_subdivisions (id) ON DELETE CASCADE,
    tenant_uuid    TEXT    NOT NULL,
    price          REAL    NOT NULL CHECK (price >= 0),
    period_seconds INTEGER NOT NULL CHECK (period_seconds > 0),
    auto_renew     INTEGER NOT NULL DEFAULT 0 CHECK (auto_renew IN (0, 1)),
    status         TEXT    NOT NULL CHECK (status IN ('ACTIVE', 'EXPIRED', 'CANCELLED')),
    started_at     INTEGER NOT NULL,
    expires_at     INTEGER NOT NULL
);
CREATE UNIQUE INDEX uq_claim_rentals_active ON claim_rentals (subdivision_id) WHERE status = 'ACTIVE';
CREATE INDEX idx_claim_rentals_tenant ON claim_rentals (tenant_uuid);
CREATE INDEX idx_claim_rentals_expiry ON claim_rentals (status, expires_at);

CREATE TABLE player_favorites (
    player_uuid TEXT    NOT NULL,
    claim_id    INTEGER NOT NULL REFERENCES claims (id) ON DELETE CASCADE,
    created_at  INTEGER NOT NULL,
    PRIMARY KEY (player_uuid, claim_id)
);
CREATE INDEX idx_player_favorites_claim ON player_favorites (claim_id);

-- Cada linha é um ganho ou perda; a reputação é a soma dos pontos.
CREATE TABLE player_reputation (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    player_uuid TEXT    NOT NULL,
    source      TEXT    NOT NULL,
    points      INTEGER NOT NULL,
    given_by    TEXT,
    created_at  INTEGER NOT NULL
);
CREATE INDEX idx_player_reputation_player ON player_reputation (player_uuid, created_at);

CREATE TABLE player_achievements (
    player_uuid  TEXT    NOT NULL,
    achievement  TEXT    NOT NULL,
    progress     INTEGER NOT NULL DEFAULT 0,
    completed_at INTEGER,
    PRIMARY KEY (player_uuid, achievement)
);
