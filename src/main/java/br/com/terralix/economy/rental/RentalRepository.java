package br.com.terralix.economy.rental;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.permissions.PermissionRules;
import br.com.terralix.permissions.RuleSubject;
import br.com.terralix.storage.Sql;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** Grava ofertas, contratos e pagamentos. Todos os métodos rodam em uma transação aberta. */
final class RentalRepository {

    private static final String LIVE = "('ACTIVE', 'PAYMENT_DUE', 'DEFAULTED', 'CLOSING')";

    /** As condições que o dono deixou em um subterreno, e se qualquer um pode alugar. */
    record Offer(RentalTerms terms, boolean open) {
    }

    private RentalRepository() {
    }

    // Leitura

    static Map<Long, Offer> offers(Connection connection) throws SQLException {
        Map<Long, Offer> offers = new HashMap<>();
        Sql.list(connection, "SELECT * FROM rental_offers", row -> offers.put(row.getLong("subdivision_id"),
                new Offer(terms(row), row.getInt("is_open") == 1)));
        return offers;
    }

    /** Os contratos em andamento e as propostas sem resposta. */
    static List<Rental> open(Connection connection) throws SQLException {
        Map<Long, Map<UUID, Instant>> guests = new HashMap<>();
        Sql.list(connection, "SELECT contract_id, player_uuid, expires_at FROM rental_guests", row -> {
            long expiresAt = row.getLong(3);
            Instant until = row.wasNull() ? Rental.FOREVER : Instant.ofEpochMilli(expiresAt);
            return guests.computeIfAbsent(row.getLong(1), id -> new HashMap<>()).put(UUID.fromString(row.getString(2)), until);
        });
        return Sql.list(connection, "SELECT r.*, s.claim_id FROM rental_contracts r JOIN claim_subdivisions s "
                + "ON s.id = r.subdivision_id WHERE r.status = 'PENDING' OR r.status IN " + LIVE, row -> rental(row,
                guests.getOrDefault(row.getLong("id"), Map.of())));
    }

    private static Rental rental(ResultSet row, Map<UUID, Instant> guests) throws SQLException {
        long endsAt = row.getLong("ends_at");
        Instant end = row.wasNull() ? null : Instant.ofEpochMilli(endsAt);
        String outcome = row.getString("outcome");
        Rental.State state = new Rental.State(RentalStatus.valueOf(row.getString("status")),
                Instant.ofEpochMilli(row.getLong("paid_until")), end, row.getDouble("deposit_held"), row.getDouble("fine"),
                Duration.ofSeconds(row.getLong("clock_seconds")), row.getInt("auto_renew") == 1, row.getInt("renewable") == 1,
                outcome == null ? null : RentalStatus.valueOf(outcome));
        return new Rental(row.getLong("id"), row.getLong("claim_id"), row.getLong("subdivision_id"),
                UUID.fromString(row.getString("tenant_uuid")), terms(row), Instant.ofEpochMilli(row.getLong("created_at")),
                state, guests);
    }

    /** As colunas das condições têm os mesmos nomes na oferta e no contrato. */
    private static RentalTerms terms(ResultSet row) throws SQLException {
        String actions = row.getString("actions");
        Set<ClaimAction> allowed = actions.isEmpty() ? Set.of()
                : Arrays.stream(actions.split(",")).map(ClaimAction::valueOf).collect(Collectors.toSet());
        return new RentalTerms(row.getDouble("price"), Duration.ofSeconds(row.getLong("period_seconds")),
                row.getInt("payments"), row.getDouble("deposit"), allowed, row.getInt("sharing") == 1, row.getString("rules"));
    }

    private static String actions(RentalTerms terms) {
        return terms.actions().stream().sorted().map(ClaimAction::name).collect(Collectors.joining(","));
    }

    static List<RentalPayment> payments(Connection connection, UUID player, int limit) throws SQLException {
        return Sql.list(connection, "SELECT place, payer_uuid, receiver_uuid, amount, kind, paid_at FROM rental_payments "
                + "WHERE payer_uuid = ? OR receiver_uuid = ? ORDER BY id DESC LIMIT ?", row -> new RentalPayment(
                row.getString(1), UUID.fromString(row.getString(2)), UUID.fromString(row.getString(3)), row.getDouble(4),
                RentalPayment.Kind.valueOf(row.getString(5)), Instant.ofEpochMilli(row.getLong(6))), player, player, limit);
    }

    // Ofertas

    static void saveOffer(Connection connection, long subdivision, Offer offer) throws SQLException {
        RentalTerms terms = offer.terms();
        Sql.update(connection, "INSERT OR REPLACE INTO rental_offers (subdivision_id, price, period_seconds, payments, "
                        + "deposit, actions, sharing, rules, is_open, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                subdivision, terms.price(), terms.period().toSeconds(), terms.payments(), terms.deposit(), actions(terms),
                terms.sharing() ? 1 : 0, terms.rules(), offer.open() ? 1 : 0, System.currentTimeMillis());
    }

    static void clearOffers(Connection connection, long claim) throws SQLException {
        String places = "subdivision_id IN (SELECT id FROM claim_subdivisions WHERE claim_id = ?)";
        Sql.update(connection, "DELETE FROM rental_offers WHERE " + places, claim);
        Sql.update(connection, "UPDATE rental_contracts SET status = 'CANCELLED' WHERE status = 'PENDING' AND " + places, claim);
    }

    // Contratos

    static Rental insert(Connection connection, Rental rental) throws SQLException {
        RentalTerms terms = rental.terms();
        long id = Sql.insert(connection, "INSERT INTO rental_contracts (subdivision_id, tenant_uuid, status, price, "
                        + "period_seconds, payments, deposit, actions, sharing, rules, created_at, paid_until) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", rental.subdivision(), rental.tenant(),
                rental.status().name(), terms.price(), terms.period().toSeconds(), terms.payments(), terms.deposit(),
                actions(terms), terms.sharing() ? 1 : 0, terms.rules(), rental.createdAt().toEpochMilli(),
                rental.paidUntil().toEpochMilli());
        Rental saved = rental.withId(id);
        update(connection, saved);
        return saved;
    }

    /** Grava tudo o que pode mudar em um contrato. */
    static void update(Connection connection, Rental rental) throws SQLException {
        Rental.State state = rental.state();
        Instant end = state.endsAt();
        RentalStatus outcome = state.outcome();
        Sql.update(connection, "UPDATE rental_contracts SET status = ?, actions = ?, created_at = ?, paid_until = ?, "
                        + "ends_at = ?, deposit_held = ?, fine = ?, clock_seconds = ?, auto_renew = ?, renewable = ?, "
                        + "outcome = ? WHERE id = ?", state.status().name(), actions(rental.terms()),
                rental.createdAt().toEpochMilli(), state.paidUntil().toEpochMilli(), end == null ? null : end.toEpochMilli(),
                state.deposit(), state.fine(), state.clock().toSeconds(), state.autoRenew() ? 1 : 0, state.renewable() ? 1 : 0,
                outcome == null ? null : outcome.name(), rental.id());
        Sql.update(connection, "DELETE FROM rental_guests WHERE contract_id = ?", rental.id());
        for (Map.Entry<UUID, Instant> guest : rental.guests().entrySet()) {
            Sql.update(connection, "INSERT INTO rental_guests (contract_id, player_uuid, expires_at) VALUES (?, ?, ?)",
                    rental.id(), guest.getKey(), guest.getValue().equals(Rental.FOREVER) ? null : guest.getValue().toEpochMilli());
        }
    }

    static void finish(Connection connection, long rental, RentalStatus outcome) throws SQLException {
        Sql.update(connection, "UPDATE rental_contracts SET status = ? WHERE id = ?", outcome.name(), rental);
        Sql.update(connection, "DELETE FROM rental_guests WHERE contract_id = ?", rental);
    }

    static void delete(Connection connection, long rental) throws SQLException {
        Sql.update(connection, "DELETE FROM rental_contracts WHERE id = ?", rental);
    }

    /** Troca as regras individuais do subterreno, que fica restrito. */
    static void saveRules(Connection connection, Rental rental, PermissionRules rules) throws SQLException {
        Sql.update(connection, "UPDATE claim_subdivisions SET restricted = 1 WHERE id = ?", rental.subdivision());
        Sql.update(connection, "DELETE FROM claim_permissions WHERE subdivision_id = ? AND subject_type = 'PLAYER'",
                rental.subdivision());
        for (UUID player : rules.players()) {
            for (ClaimAction action : ClaimAction.values()) {
                Boolean allowed = rules.get(new RuleSubject.Player(player), action);
                if (allowed != null) {
                    Sql.update(connection, "INSERT INTO claim_permissions (claim_id, subdivision_id, subject_type, subject, "
                                    + "permission, allowed) VALUES (?, ?, 'PLAYER', ?, ?, ?)", rental.claim(),
                            rental.subdivision(), player, action.name(), allowed ? 1 : 0);
                }
            }
        }
    }

    static void pay(Connection connection, Rental rental, String place, UUID payer, UUID receiver, double amount,
                    RentalPayment.Kind kind) throws SQLException {
        Sql.update(connection, "INSERT INTO rental_payments (rental_id, claim_id, place, payer_uuid, receiver_uuid, "
                + "amount, kind, paid_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)", rental.id(), rental.claim(), place, payer,
                receiver, amount, kind.name(), System.currentTimeMillis());
    }

    static void log(Connection connection, long claim, @Nullable UUID actor, String action, String details)
            throws SQLException {
        AuditLog.insert(connection, new AuditLog.Entry(claim, actor, action, null, details));
    }
}
