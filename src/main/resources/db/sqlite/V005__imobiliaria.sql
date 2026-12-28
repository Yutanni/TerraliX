-- O dinheiro que espera entrega agora também vem da imobiliária.
ALTER TABLE rental_payouts RENAME TO pending_payouts;

-- Terrenos à venda. O aluguel continua nas tabelas rental_*.
CREATE TABLE property_listings (
    claim_id         INTEGER PRIMARY KEY REFERENCES claims (id) ON DELETE CASCADE,
    seller_uuid      TEXT    NOT NULL,
    announcer_uuid   TEXT    NOT NULL,
    -- 1 quando quem vende é o servidor: o dinheiro sai de circulação.
    official         INTEGER NOT NULL DEFAULT 0 CHECK (official IN (0, 1)),
    price            REAL    NOT NULL CHECK (price > 0),
    title            TEXT    NOT NULL DEFAULT '',
    description      TEXT    NOT NULL DEFAULT '',
    category         TEXT    NOT NULL,
    negotiable       INTEGER NOT NULL DEFAULT 1 CHECK (negotiable IN (0, 1)),
    -- Condições do parcelamento; installments = 0 é só à vista.
    down_percent     INTEGER NOT NULL DEFAULT 0,
    installments     INTEGER NOT NULL DEFAULT 0 CHECK (installments >= 0),
    interval_days    INTEGER NOT NULL DEFAULT 0,
    interest_percent INTEGER NOT NULL DEFAULT 0,
    featured_until   INTEGER NOT NULL DEFAULT 0,
    created_at       INTEGER NOT NULL
);

-- Os lugares que uma visita guiada mostra.
CREATE TABLE property_viewpoints (
    claim_id INTEGER NOT NULL REFERENCES property_listings (claim_id) ON DELETE CASCADE,
    position INTEGER NOT NULL,
    world_uuid TEXT  NOT NULL,
    x REAL NOT NULL, y REAL NOT NULL, z REAL NOT NULL, yaw REAL NOT NULL, pitch REAL NOT NULL,
    PRIMARY KEY (claim_id, position)
);

CREATE TABLE property_proposals (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    claim_id   INTEGER NOT NULL REFERENCES claims (id) ON DELETE CASCADE,
    buyer_uuid TEXT    NOT NULL,
    price      REAL    NOT NULL CHECK (price > 0),
    -- Tamanho do terreno quando o valor foi oferecido: se mudar, a proposta não pode ser aceita.
    blocks     INTEGER NOT NULL,
    -- De quem é a vez de responder.
    turn       TEXT    NOT NULL CHECK (turn IN ('SELLER', 'BUYER')),
    status     TEXT    NOT NULL CHECK (status IN ('OPEN', 'ACCEPTED', 'REFUSED', 'EXPIRED', 'CANCELLED')),
    created_at INTEGER NOT NULL,
    expires_at INTEGER NOT NULL
);
CREATE UNIQUE INDEX uq_property_proposals_open ON property_proposals (claim_id, buyer_uuid) WHERE status = 'OPEN';

-- Sem chave estrangeira de propósito: vendas, leilões e parcelas sobrevivem à exclusão do terreno.
CREATE TABLE property_sales (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    claim_id    INTEGER NOT NULL,
    place       TEXT    NOT NULL,
    world_uuid  TEXT    NOT NULL,
    min_x INTEGER NOT NULL, min_z INTEGER NOT NULL, max_x INTEGER NOT NULL, max_z INTEGER NOT NULL,
    blocks      INTEGER NOT NULL,
    seller_uuid TEXT    NOT NULL,
    buyer_uuid  TEXT    NOT NULL,
    broker_uuid TEXT,
    official    INTEGER NOT NULL DEFAULT 0 CHECK (official IN (0, 1)),
    kind        TEXT    NOT NULL CHECK (kind IN ('DIRECT', 'PROPOSAL', 'AUCTION', 'FINANCED')),
    price       REAL    NOT NULL,
    tax         REAL    NOT NULL,
    commission  REAL    NOT NULL,
    sold_at     INTEGER NOT NULL
);
CREATE INDEX idx_property_sales_claim ON property_sales (claim_id);
CREATE INDEX idx_property_sales_seller ON property_sales (seller_uuid);
CREATE INDEX idx_property_sales_buyer ON property_sales (buyer_uuid);

CREATE TABLE property_commissions (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    sale_id     INTEGER NOT NULL REFERENCES property_sales (id),
    player_uuid TEXT    NOT NULL,
    amount      REAL    NOT NULL,
    paid_at     INTEGER NOT NULL
);
CREATE INDEX idx_property_commissions_player ON property_commissions (player_uuid);

CREATE TABLE property_auctions (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    claim_id      INTEGER NOT NULL,
    seller_uuid   TEXT    NOT NULL,
    start_price   REAL    NOT NULL CHECK (start_price > 0),
    increment     REAL    NOT NULL CHECK (increment > 0),
    reserve_price REAL    NOT NULL DEFAULT 0,
    -- O lance que está ganhando. leader_max é o dinheiro que o plugin guarda de quem o deu.
    price         REAL    NOT NULL DEFAULT 0,
    leader_uuid   TEXT,
    leader_max    REAL    NOT NULL DEFAULT 0,
    status        TEXT    NOT NULL CHECK (status IN ('OPEN', 'SOLD', 'UNSOLD', 'CANCELLED')),
    created_at    INTEGER NOT NULL,
    ends_at       INTEGER NOT NULL
);
CREATE UNIQUE INDEX uq_property_auctions_open ON property_auctions (claim_id) WHERE status = 'OPEN';

CREATE TABLE property_bids (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    auction_id  INTEGER NOT NULL REFERENCES property_auctions (id),
    player_uuid TEXT    NOT NULL,
    amount      REAL    NOT NULL,
    created_at  INTEGER NOT NULL
);
CREATE INDEX idx_property_bids_auction ON property_bids (auction_id);

CREATE TABLE property_brokers (
    player_uuid    TEXT PRIMARY KEY,
    registered_at  INTEGER NOT NULL,
    -- 0 é uma licença sem prazo.
    licensed_until INTEGER NOT NULL,
    suspended      INTEGER NOT NULL DEFAULT 0 CHECK (suspended IN (0, 1))
);

-- A autorização que o dono dá a um corretor. Só vale enquanto o terreno for dele.
CREATE TABLE property_mandates (
    claim_id    INTEGER PRIMARY KEY REFERENCES claims (id) ON DELETE CASCADE,
    owner_uuid  TEXT    NOT NULL,
    broker_uuid TEXT    NOT NULL,
    percent     INTEGER NOT NULL CHECK (percent BETWEEN 0 AND 100),
    minimum     REAL    NOT NULL DEFAULT 0,
    created_at  INTEGER NOT NULL
);

CREATE TABLE property_reviews (
    sale_id     INTEGER NOT NULL REFERENCES property_sales (id),
    author_uuid TEXT    NOT NULL,
    broker_uuid TEXT    NOT NULL,
    stars       INTEGER NOT NULL CHECK (stars BETWEEN 1 AND 5),
    comment     TEXT    NOT NULL DEFAULT '',
    created_at  INTEGER NOT NULL,
    PRIMARY KEY (sale_id, author_uuid)
);

CREATE TABLE property_agencies (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    name          TEXT    NOT NULL UNIQUE COLLATE NOCASE,
    leader_uuid   TEXT    NOT NULL,
    -- Quanto da comissão dos corretores fica com o líder.
    share_percent INTEGER NOT NULL DEFAULT 0 CHECK (share_percent BETWEEN 0 AND 100),
    created_at    INTEGER NOT NULL
);
CREATE TABLE property_agency_members (
    agency_id   INTEGER NOT NULL REFERENCES property_agencies (id) ON DELETE CASCADE,
    player_uuid TEXT    NOT NULL,
    -- 0 é um convite sem resposta.
    accepted    INTEGER NOT NULL CHECK (accepted IN (0, 1)),
    PRIMARY KEY (agency_id, player_uuid)
);

CREATE TABLE property_financings (
    id                 INTEGER PRIMARY KEY AUTOINCREMENT,
    sale_id            INTEGER NOT NULL REFERENCES property_sales (id),
    claim_id           INTEGER NOT NULL,
    seller_uuid        TEXT    NOT NULL,
    buyer_uuid         TEXT    NOT NULL,
    official           INTEGER NOT NULL CHECK (official IN (0, 1)),
    installment        REAL    NOT NULL CHECK (installment > 0),
    installments       INTEGER NOT NULL,
    paid               INTEGER NOT NULL DEFAULT 0,
    interval_days      INTEGER NOT NULL,
    due_at             INTEGER NOT NULL,
    -- Há quanto tempo está em atraso, sem contar o servidor desligado.
    late_seconds       INTEGER NOT NULL DEFAULT 0,
    -- Como cada pagamento é dividido, combinado no dia da venda.
    tax_percent        INTEGER NOT NULL,
    broker_uuid        TEXT,
    commission_percent INTEGER NOT NULL,
    leader_uuid        TEXT,
    leader_percent     INTEGER NOT NULL,
    status             TEXT    NOT NULL CHECK (status IN ('OPEN', 'PAID', 'DEFAULTED', 'CANCELLED'))
);
CREATE UNIQUE INDEX uq_property_financings_open ON property_financings (claim_id) WHERE status = 'OPEN';

-- Para onde levar de volta quem está em uma visita guiada, mesmo que o servidor caia.
CREATE TABLE property_visits (
    player_uuid TEXT PRIMARY KEY,
    claim_id    INTEGER NOT NULL,
    world_uuid  TEXT NOT NULL,
    x REAL NOT NULL, y REAL NOT NULL, z REAL NOT NULL, yaw REAL NOT NULL, pitch REAL NOT NULL
);

CREATE TABLE property_favorites (
    player_uuid TEXT    NOT NULL,
    claim_id    INTEGER NOT NULL REFERENCES claims (id) ON DELETE CASCADE,
    PRIMARY KEY (player_uuid, claim_id)
);

-- O imposto de propriedade que cada dono ainda deve.
CREATE TABLE property_taxes (
    player_uuid TEXT PRIMARY KEY,
    debt        REAL    NOT NULL DEFAULT 0 CHECK (debt >= 0),
    next_at     INTEGER NOT NULL
);
