-- O que espera entrega é reservado antes de sair do banco, para nunca ser entregue duas vezes.
-- WAITING: espera; DELIVERING: está sendo entregue; REVIEW: não dá para saber se chegou, e a administração decide.
ALTER TABLE pending_payouts ADD COLUMN state TEXT NOT NULL DEFAULT 'WAITING';
ALTER TABLE rental_storage ADD COLUMN state TEXT NOT NULL DEFAULT 'WAITING';
