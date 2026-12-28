package br.com.terralix.social.visit;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.claims.Claim;
import br.com.terralix.claims.VisitRules;
import br.com.terralix.core.Context;
import br.com.terralix.storage.Sql;
import br.com.terralix.utils.Place;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Muda quem pode visitar um terreno e como ele se apresenta. */
public final class VisitRulesService {

    public static final int MAX_WELCOME_LENGTH = 150;

    private final Context context;

    public VisitRulesService(Context context) {
        this.context = context;
    }

    /** @param what o que mudou, para a auditoria */
    public CompletableFuture<Void> change(Claim claim, VisitRules rules, UUID actor, String what) {
        return context.claims().change(claim, () -> context.database().transaction(connection -> {
            save(connection, claim.id(), rules, actor);
            AuditLog.insert(connection, new AuditLog.Entry(claim.id(), actor, "VISIT_RULES_CHANGED", null, what));
            return null;
        }), current -> current.withVisiting(rules));
    }

    private static void save(Connection connection, long claim, VisitRules rules, UUID actor) throws SQLException {
        Place entry = rules.entry();
        Sql.update(connection, "UPDATE claims SET access = ?, category = ?, welcome_message = ?, entry_x = ?, entry_y = ?, "
                        + "entry_z = ?, entry_yaw = ?, entry_pitch = ? WHERE id = ?", rules.mode().name(),
                rules.category() == null ? null : rules.category().name(), rules.welcome(),
                entry == null ? null : entry.x(), entry == null ? null : entry.y(), entry == null ? null : entry.z(),
                entry == null ? null : entry.yaw(), entry == null ? null : entry.pitch(), claim);
        Set<UUID> listed = new HashSet<>(rules.blocked());
        listed.addAll(rules.guests());
        for (UUID old : Sql.list(connection, "SELECT player_uuid FROM claim_access_list WHERE claim_id = ?",
                row -> UUID.fromString(row.getString(1)), claim)) {
            if (!listed.contains(old)) {
                Sql.update(connection, "DELETE FROM claim_access_list WHERE claim_id = ? AND player_uuid = ?", claim, old);
            }
        }
        for (UUID player : listed) {
            Sql.update(connection, "INSERT INTO claim_access_list (claim_id, player_uuid, kind, added_by, added_at) "
                            + "VALUES (?, ?, ?, ?, ?) ON CONFLICT (claim_id, player_uuid) DO UPDATE SET kind = excluded.kind",
                    claim, player, rules.blocked().contains(player) ? "BLOCKED" : "GUEST", actor, System.currentTimeMillis());
        }
    }
}
