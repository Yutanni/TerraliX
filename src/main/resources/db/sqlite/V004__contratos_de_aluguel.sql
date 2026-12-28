-- Contratos de aluguel, de qualquer situação: propostas, em andamento e encerrados.
CREATE TABLE rental_contracts (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    subdivision_id INTEGER NOT NULL REFERENCES claim_subdivisions (id) ON DELETE CASCADE,
    tenant_uuid    TEXT    NOT NULL,
    status         TEXT    NOT NULL CHECK (status IN
                       ('PENDING', 'ACTIVE', 'PAYMENT_DUE', 'DEFAULTED', 'CLOSING', 'COMPLETED', 'CANCELLED')),
    price          REAL    NOT NULL CHECK (price >= 0),
    period_seconds INTEGER NOT NULL CHECK (period_seconds > 0),
    -- Quantas cobranças o contrato tem; 0 é por tempo indeterminado.
    payments       INTEGER NOT NULL CHECK (payments >= 0),
    -- A caução combinada, e quanto dela o plugin ainda guarda.
    deposit        REAL    NOT NULL DEFAULT 0 CHECK (deposit >= 0),
    deposit_held   REAL    NOT NULL DEFAULT 0 CHECK (deposit_held >= 0),
    actions        TEXT    NOT NULL,
    sharing        INTEGER NOT NULL DEFAULT 1 CHECK (sharing IN (0, 1)),
    rules          TEXT    NOT NULL DEFAULT '',
    auto_renew     INTEGER NOT NULL DEFAULT 0 CHECK (auto_renew IN (0, 1)),
    -- Se o dono aceita que o contrato continue depois do que foi combinado.
    renewable      INTEGER NOT NULL DEFAULT 1 CHECK (renewable IN (0, 1)),
    created_at     INTEGER NOT NULL,
    paid_until     INTEGER NOT NULL,
    ends_at        INTEGER,
    fine           REAL    NOT NULL DEFAULT 0 CHECK (fine >= 0),
    -- Há quanto tempo está em atraso ou em encerramento, sem contar o servidor desligado.
    clock_seconds  INTEGER NOT NULL DEFAULT 0,
    -- Como termina um contrato que está em encerramento.
    outcome        TEXT CHECK (outcome IN ('COMPLETED', 'CANCELLED'))
);

INSERT INTO rental_contracts (id, subdivision_id, tenant_uuid, status, price, period_seconds, payments, actions,
                              auto_renew, renewable, created_at, paid_until, ends_at)
SELECT r.id, r.subdivision_id, r.tenant_uuid, CASE r.status WHEN 'EXPIRED' THEN 'COMPLETED' ELSE r.status END,
       r.price, r.period_seconds, 1 - r.auto_renew,
       'BUILD,BREAK,CONTAINER,FURNACE,ANIMAL,DOOR,REDSTONE,VEHICLE,HARVEST,MECHANISM', 0,
       EXISTS (SELECT 1 FROM rental_offers o WHERE o.subdivision_id = r.subdivision_id), r.started_at, r.expires_at,
       CASE r.auto_renew WHEN 1 THEN NULL ELSE r.expires_at END
FROM claim_rentals r;

DROP TABLE claim_rentals;

CREATE UNIQUE INDEX uq_rental_contracts_live ON rental_contracts (subdivision_id)
    WHERE status IN ('ACTIVE', 'PAYMENT_DUE', 'DEFAULTED', 'CLOSING');
CREATE UNIQUE INDEX uq_rental_contracts_pending ON rental_contracts (subdivision_id) WHERE status = 'PENDING';
CREATE INDEX idx_rental_contracts_tenant ON rental_contracts (tenant_uuid);

-- Quem o inquilino autorizou. expires_at nulo: até o fim do contrato.
CREATE TABLE rental_guests (
    contract_id INTEGER NOT NULL REFERENCES rental_contracts (id) ON DELETE CASCADE,
    player_uuid TEXT    NOT NULL,
    expires_at  INTEGER,
    PRIMARY KEY (contract_id, player_uuid)
);

INSERT INTO rental_guests (contract_id, player_uuid)
SELECT DISTINCT c.id, p.subject
FROM rental_contracts c JOIN claim_permissions p ON p.subdivision_id = c.subdivision_id
WHERE c.status = 'ACTIVE' AND p.subject_type = 'PLAYER' AND p.allowed = 1 AND p.subject <> c.tenant_uuid;

-- As condições escolhidas pelo dono continuam guardadas quando ele tira o lugar do aluguel.
ALTER TABLE rental_offers ADD COLUMN payments INTEGER NOT NULL DEFAULT 1 CHECK (payments >= 0);
ALTER TABLE rental_offers ADD COLUMN deposit REAL NOT NULL DEFAULT 0 CHECK (deposit >= 0);
ALTER TABLE rental_offers ADD COLUMN actions TEXT NOT NULL
    DEFAULT 'BUILD,BREAK,CONTAINER,FURNACE,ANIMAL,DOOR,REDSTONE,VEHICLE,HARVEST,MECHANISM';
ALTER TABLE rental_offers ADD COLUMN sharing INTEGER NOT NULL DEFAULT 1 CHECK (sharing IN (0, 1));
ALTER TABLE rental_offers ADD COLUMN rules TEXT NOT NULL DEFAULT '';
ALTER TABLE rental_offers ADD COLUMN is_open INTEGER NOT NULL DEFAULT 1 CHECK (is_open IN (0, 1));

-- Dinheiro que o plugin ainda precisa entregar a alguém, como uma caução devolvida.
CREATE TABLE rental_payouts (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    player_uuid TEXT    NOT NULL,
    amount      REAL    NOT NULL CHECK (amount > 0),
    reason      TEXT    NOT NULL,
    created_at  INTEGER NOT NULL
);

-- O guarda-volumes: uma linha para cada pilha de itens.
CREATE TABLE rental_storage (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    player_uuid TEXT    NOT NULL,
    place       TEXT    NOT NULL,
    item        BLOB    NOT NULL,
    created_at  INTEGER NOT NULL
);
CREATE INDEX idx_rental_storage_player ON rental_storage (player_uuid);

-- Novos tipos de pagamento. Sem chave estrangeira de propósito: o histórico sobrevive à exclusão do terreno.
CREATE TABLE rental_payments_new (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    rental_id     INTEGER NOT NULL,
    claim_id      INTEGER NOT NULL,
    place         TEXT    NOT NULL,
    payer_uuid    TEXT    NOT NULL,
    receiver_uuid TEXT    NOT NULL,
    amount        REAL    NOT NULL,
    kind          TEXT    NOT NULL CHECK (kind IN
                      ('RENT', 'RENEWAL', 'REFUND', 'FINE', 'DEPOSIT', 'DEPOSIT_RETURN', 'DEPOSIT_KEPT')),
    paid_at       INTEGER NOT NULL
);
INSERT INTO rental_payments_new SELECT id, rental_id, claim_id, place, payer_uuid, receiver_uuid, amount, kind, paid_at
FROM rental_payments;
DROP TABLE rental_payments;
ALTER TABLE rental_payments_new RENAME TO rental_payments;
CREATE INDEX idx_rental_payments_payer ON rental_payments (payer_uuid, paid_at);
CREATE INDEX idx_rental_payments_receiver ON rental_payments (receiver_uuid, paid_at);
