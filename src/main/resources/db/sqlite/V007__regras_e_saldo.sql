-- Regras de cada terreno que o dono mudou, como o PvP. Sem linha, vale o padrão do config.yml.
CREATE TABLE claim_flags (
    claim_id INTEGER NOT NULL REFERENCES claims (id) ON DELETE CASCADE,
    flag     TEXT    NOT NULL,
    enabled  INTEGER NOT NULL CHECK (enabled IN (0, 1)),
    PRIMARY KEY (claim_id, flag)
);

-- De onde vem o saldo de blocos de cada jogador, além do que todos têm no começo.
CREATE TABLE block_balances (
    player_uuid TEXT    PRIMARY KEY,
    played      REAL    NOT NULL DEFAULT 0 CHECK (played >= 0),
    bought      INTEGER NOT NULL DEFAULT 0 CHECK (bought >= 0),
    granted     INTEGER NOT NULL DEFAULT 0
);

-- Quem já tinha terrenos ganha os blocos que ocupa, para o saldo não começar no vermelho. Cada terreno
-- dá no máximo 10000: os maiores costumam estar em um nível sem limite de área, que não gasta saldo.
INSERT INTO block_balances (player_uuid, granted)
SELECT owner_uuid, SUM(MAX(0, MIN(10000, (max_x - min_x + 1) * (max_z - min_z + 1) - extra_area)))
FROM claims WHERE abandoned_at IS NULL GROUP BY owner_uuid;
