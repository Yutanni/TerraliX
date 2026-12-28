package br.com.terralix.realestate;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.claims.ClaimArea;
import br.com.terralix.storage.Sql;
import br.com.terralix.utils.Place;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** O SQL das tabelas {@code property_*}. Todos os métodos rodam em uma transação aberta. */
final class EstateRepository {

    /** Tudo o que a imobiliária guarda na memória. */
    record Snapshot(List<Listing> listings, List<Proposal> proposals, List<Auction> auctions, List<Sale> sales,
                    List<Financing> financings, Map<UUID, Set<Long>> favorites, Map<UUID, PropertyTaxes.Account> taxes) {
    }

    private EstateRepository() {
    }

    // Leitura

    static Snapshot load(Connection connection) throws SQLException {
        Map<UUID, Set<Long>> favorites = new HashMap<>();
        Sql.list(connection, "SELECT player_uuid, claim_id FROM property_favorites", row -> favorites
                .computeIfAbsent(uuid(row, "player_uuid"), id -> new HashSet<>()).add(row.getLong("claim_id")));
        Map<UUID, PropertyTaxes.Account> taxes = new HashMap<>();
        Sql.list(connection, "SELECT player_uuid, debt, next_at FROM property_taxes", row -> taxes.put(
                uuid(row, "player_uuid"), new PropertyTaxes.Account(row.getDouble("debt"), instant(row, "next_at"))));
        return new Snapshot(listings(connection),
                Sql.list(connection, "SELECT * FROM property_proposals WHERE status = 'OPEN' ORDER BY id", row -> new Proposal(
                        row.getLong("id"), row.getLong("claim_id"), uuid(row, "buyer_uuid"), row.getDouble("price"),
                        row.getLong("blocks"), Proposal.Turn.valueOf(row.getString("turn")), instant(row, "expires_at"))),
                Sql.list(connection, "SELECT * FROM property_auctions WHERE status = 'OPEN' ORDER BY id", row -> new Auction(
                        row.getLong("id"), row.getLong("claim_id"), uuid(row, "seller_uuid"), row.getDouble("start_price"),
                        row.getDouble("increment"), row.getDouble("reserve_price"), row.getDouble("price"),
                        optionalUuid(row, "leader_uuid"), row.getDouble("leader_max"), instant(row, "ends_at"))),
                Sql.list(connection, "SELECT * FROM property_sales ORDER BY id", EstateRepository::sale),
                Sql.list(connection, "SELECT * FROM property_financings WHERE status = 'OPEN' ORDER BY id",
                        EstateRepository::financing),
                favorites, taxes);
    }

    private static List<Listing> listings(Connection connection) throws SQLException {
        Map<Long, List<Place>> points = new HashMap<>();
        Sql.list(connection, "SELECT * FROM property_viewpoints ORDER BY claim_id, position", row -> points
                .computeIfAbsent(row.getLong("claim_id"), id -> new ArrayList<>()).add(place(row)));
        return Sql.list(connection, "SELECT * FROM property_listings ORDER BY created_at", row -> {
            int installments = row.getInt("installments");
            Plan plan = installments == 0 ? null : new Plan(row.getInt("down_percent"), installments,
                    row.getInt("interval_days"), row.getInt("interest_percent"));
            long claim = row.getLong("claim_id");
            return new Listing(claim, uuid(row, "seller_uuid"), row.getInt("official") == 1,
                    row.getDouble("price"), row.getString("title"), row.getString("description"), row.getString("category"),
                    row.getInt("negotiable") == 1, plan, points.getOrDefault(claim, List.of()),
                    instant(row, "featured_until"), instant(row, "created_at"));
        });
    }

    private static Sale sale(ResultSet row) throws SQLException {
        return new Sale(row.getLong("id"), row.getLong("claim_id"), row.getString("place"),
                new ClaimArea(uuid(row, "world_uuid"), row.getInt("min_x"), row.getInt("min_z"), row.getInt("max_x"),
                        row.getInt("max_z")), uuid(row, "seller_uuid"), uuid(row, "buyer_uuid"),
                row.getInt("official") == 1, Sale.Kind.valueOf(row.getString("kind")), row.getDouble("price"),
                row.getDouble("tax"), instant(row, "sold_at"));
    }

    private static Financing financing(ResultSet row) throws SQLException {
        return new Financing(row.getLong("id"), row.getLong("sale_id"), row.getLong("claim_id"), uuid(row, "seller_uuid"),
                uuid(row, "buyer_uuid"), row.getInt("official") == 1, row.getDouble("installment"), row.getInt("installments"),
                row.getInt("paid"), row.getInt("interval_days"), instant(row, "due_at"),
                Duration.ofSeconds(row.getLong("late_seconds")), row.getInt("tax_percent"));
    }

    static Place place(ResultSet row) throws SQLException {
        return new Place(uuid(row, "world_uuid"), row.getDouble("x"), row.getDouble("y"), row.getDouble("z"),
                row.getFloat("yaw"), row.getFloat("pitch"));
    }

    static UUID uuid(ResultSet row, String column) throws SQLException {
        return UUID.fromString(row.getString(column));
    }

    private static @Nullable UUID optionalUuid(ResultSet row, String column) throws SQLException {
        String id = row.getString(column);
        return id == null ? null : UUID.fromString(id);
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        return Instant.ofEpochMilli(row.getLong(column));
    }

    // Anúncios

    static void save(Connection connection, Listing listing) throws SQLException {
        Plan plan = listing.plan();
        Sql.update(connection, "INSERT OR REPLACE INTO property_listings (claim_id, seller_uuid, official, "
                        + "price, title, description, category, negotiable, down_percent, installments, interval_days, "
                        + "interest_percent, featured_until, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                listing.claim(), listing.seller(), listing.official() ? 1 : 0, listing.price(),
                listing.title(), listing.description(), listing.category(), listing.negotiable() ? 1 : 0,
                plan == null ? 0 : plan.down(), plan == null ? 0 : plan.installments(), plan == null ? 0 : plan.days(),
                plan == null ? 0 : plan.interest(), listing.featuredUntil().toEpochMilli(), listing.createdAt().toEpochMilli());
        Sql.update(connection, "DELETE FROM property_viewpoints WHERE claim_id = ?", listing.claim());
        int position = 0;
        for (Place point : listing.points()) {
            Sql.update(connection, "INSERT INTO property_viewpoints (claim_id, position, world_uuid, x, y, z, yaw, pitch) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)", listing.claim(), ++position, point.world(), point.x(),
                    point.y(), point.z(), point.yaw(), point.pitch());
        }
    }

    /** Tira o anúncio e recusa as propostas que esperavam resposta. */
    static void withdraw(Connection connection, long claim) throws SQLException {
        Sql.update(connection, "DELETE FROM property_listings WHERE claim_id = ?", claim);
        Sql.update(connection, "UPDATE property_proposals SET status = 'CANCELLED' WHERE claim_id = ? AND status = 'OPEN'", claim);
    }

    /** O que deixa de valer quando o terreno muda de dono. */
    static void close(Connection connection, long claim) throws SQLException {
        withdraw(connection, claim);
        Sql.update(connection, "DELETE FROM property_favorites WHERE claim_id = ?", claim);
    }

    static void setFavorite(Connection connection, UUID player, long claim, boolean favorite) throws SQLException {
        Sql.update(connection, favorite ? "INSERT OR IGNORE INTO property_favorites (player_uuid, claim_id) VALUES (?, ?)"
                : "DELETE FROM property_favorites WHERE player_uuid = ? AND claim_id = ?", player, claim);
    }

    // Propostas

    static Proposal insert(Connection connection, Proposal proposal) throws SQLException {
        return proposal.withId(Sql.insert(connection, "INSERT INTO property_proposals (claim_id, buyer_uuid, price, blocks, "
                        + "turn, status, created_at, expires_at) VALUES (?, ?, ?, ?, ?, 'OPEN', ?, ?)", proposal.claim(),
                proposal.buyer(), proposal.price(), proposal.blocks(), proposal.turn().name(), System.currentTimeMillis(),
                proposal.expiresAt().toEpochMilli()));
    }

    static void update(Connection connection, Proposal proposal) throws SQLException {
        Sql.update(connection, "UPDATE property_proposals SET price = ?, blocks = ?, turn = ?, expires_at = ? WHERE id = ?",
                proposal.price(), proposal.blocks(), proposal.turn().name(), proposal.expiresAt().toEpochMilli(), proposal.id());
    }

    static void finishProposal(Connection connection, long id, String status) throws SQLException {
        Sql.update(connection, "UPDATE property_proposals SET status = ? WHERE id = ?", status, id);
    }

    // Vendas

    static Sale insert(Connection connection, Sale sale) throws SQLException {
        ClaimArea area = sale.area();
        return sale.withId(Sql.insert(connection, "INSERT INTO property_sales (claim_id, place, world_uuid, min_x, min_z, max_x, "
                        + "max_z, blocks, seller_uuid, buyer_uuid, official, kind, price, tax, sold_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", sale.claim(), sale.place(),
                area.world(), area.minX(), area.minZ(), area.maxX(), area.maxZ(), area.blocks(), sale.seller(), sale.buyer(),
                sale.official() ? 1 : 0, sale.kind().name(), sale.price(), sale.tax(), sale.soldAt().toEpochMilli()));
    }

    // Leilões

    static Auction insert(Connection connection, Auction auction) throws SQLException {
        return auction.withId(Sql.insert(connection, "INSERT INTO property_auctions (claim_id, seller_uuid, start_price, "
                        + "increment, reserve_price, status, created_at, ends_at) VALUES (?, ?, ?, ?, ?, 'OPEN', ?, ?)",
                auction.claim(), auction.seller(), auction.start(), auction.increment(), auction.reserve(),
                System.currentTimeMillis(), auction.endsAt().toEpochMilli()));
    }

    static void save(Connection connection, Auction.Result result) throws SQLException {
        Auction auction = result.auction();
        Sql.update(connection, "UPDATE property_auctions SET price = ?, leader_uuid = ?, leader_max = ?, ends_at = ? WHERE id = ?",
                auction.price(), auction.leader(), auction.held(), auction.endsAt().toEpochMilli(), auction.id());
        for (Auction.Bid bid : result.bids()) {
            Sql.update(connection, "INSERT INTO property_bids (auction_id, player_uuid, amount, created_at) VALUES (?, ?, ?, ?)",
                    auction.id(), bid.player(), bid.amount(), System.currentTimeMillis());
        }
    }

    static void finishAuction(Connection connection, long id, String status) throws SQLException {
        Sql.update(connection, "UPDATE property_auctions SET status = ? WHERE id = ?", status, id);
    }

    // Parcelas

    static Financing insert(Connection connection, Financing financing) throws SQLException {
        return financing.withId(Sql.insert(connection, "INSERT INTO property_financings (sale_id, claim_id, seller_uuid, "
                        + "buyer_uuid, official, installment, installments, interval_days, due_at, tax_percent, status) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'OPEN')", financing.sale(), financing.claim(),
                financing.seller(), financing.buyer(), financing.official() ? 1 : 0, financing.installment(),
                financing.installments(), financing.days(), financing.dueAt().toEpochMilli(), financing.tax()));
    }

    static void update(Connection connection, Financing financing) throws SQLException {
        Sql.update(connection, "UPDATE property_financings SET paid = ?, due_at = ?, late_seconds = ? WHERE id = ?",
                financing.paid(), financing.dueAt().toEpochMilli(), financing.late().toSeconds(), financing.id());
    }

    static void finishFinancing(Connection connection, long id, String status) throws SQLException {
        Sql.update(connection, "UPDATE property_financings SET status = ? WHERE id = ?", status, id);
    }

    // Impostos

    static void save(Connection connection, UUID player, PropertyTaxes.Account account) throws SQLException {
        Sql.update(connection, "INSERT OR REPLACE INTO property_taxes (player_uuid, debt, next_at) VALUES (?, ?, ?)", player,
                account.debt(), account.nextAt().toEpochMilli());
    }

    static void log(Connection connection, long claim, @Nullable UUID actor, String action, String details)
            throws SQLException {
        AuditLog.insert(connection, new AuditLog.Entry(claim, actor, action, null, details));
    }
}
