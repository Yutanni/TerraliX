-- O dinheiro que os membros juntam para cada terreno. Sem linha, o cofre está vazio.
CREATE TABLE claim_vaults (
    claim_id INTEGER PRIMARY KEY REFERENCES claims (id) ON DELETE CASCADE,
    balance  REAL    NOT NULL CHECK (balance >= 0)
);

-- Cada entrada (positiva) e saída (negativa) de um cofre.
CREATE TABLE claim_vault_entries (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    claim_id    INTEGER NOT NULL REFERENCES claim_vaults (claim_id) ON DELETE CASCADE,
    player_uuid TEXT    NOT NULL,
    amount      REAL    NOT NULL CHECK (amount <> 0),
    created_at  INTEGER NOT NULL
);
CREATE INDEX idx_claim_vault_entries_claim ON claim_vault_entries (claim_id, id);

-- O que já veio de outros plugins, para não vir de novo.
CREATE TABLE imports (
    source TEXT NOT NULL,
    item   TEXT NOT NULL,
    PRIMARY KEY (source, item)
);
