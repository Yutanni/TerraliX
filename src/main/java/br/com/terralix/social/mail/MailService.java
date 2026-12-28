package br.com.terralix.social.mail;

import br.com.terralix.config.Messages;
import br.com.terralix.core.Context;
import br.com.terralix.players.PlayerSettings;
import br.com.terralix.players.Preference;
import br.com.terralix.storage.Sql;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/**
 * O correio: mensagens de um jogador para outro e avisos do plugin para quem não estava no
 * servidor. Usado na thread principal.
 */
public final class MailService {

    public static final String MODULE = "correio";
    public static final int MAX_LENGTH = 256;

    public enum Outcome { SENT, REFUSED, MAILBOX_FULL }

    private static final int PAGE = 20;

    private final Context context;

    public MailService(Context context) {
        this.context = context;
    }

    /** Avisa um jogador agora ou, se ele não estiver no servidor, pelo correio. */
    public void notify(UUID player, String key, TagResolver... placeholders) {
        Player online = context.server().getPlayer(player);
        Component text = context.messages().get().get(key, placeholders);
        if (online != null) {
            context.messages().get().deliver(online, text);
        } else if (context.isActive(MODULE)) {
            context.logFailure(context.write(connection -> insert(connection, player, null,
                    MiniMessage.miniMessage().serialize(text))), "Um aviso para " + player + " se perdeu.");
        }
    }

    /** Respeita a lista de bloqueados e a preferência de quem recebe, esteja ele no servidor ou não. */
    public CompletableFuture<Outcome> send(UUID from, UUID to, String body) {
        int maximum = context.settings().get().social().mailbox();
        return context.write(connection -> {
            boolean refused = Sql.number(connection,
                    "SELECT COUNT(*) FROM player_blocks WHERE player_uuid = ? AND blocked_uuid = ?", to, from) > 0
                    || Sql.number(connection, "SELECT COUNT(*) FROM player_settings WHERE player_uuid = ? AND setting = ? "
                    + "AND value = ?", to, Preference.MAIL.id(), PlayerSettings.OFF) > 0;
            if (refused) {
                return Outcome.REFUSED;
            }
            if (Sql.number(connection, "SELECT COUNT(*) FROM player_mail WHERE to_uuid = ? AND from_uuid IS NOT NULL",
                    to) >= maximum) {
                return Outcome.MAILBOX_FULL;
            }
            insert(connection, to, from, body);
            return Outcome.SENT;
        });
    }

    private static @Nullable Void insert(Connection connection, UUID to, @Nullable UUID from, String body)
            throws SQLException {
        Sql.update(connection, "INSERT INTO player_mail (to_uuid, from_uuid, body, created_at) VALUES (?, ?, ?, ?)",
                to, from, body, System.currentTimeMillis());
        return null;
    }

    public CompletableFuture<Long> unread(UUID player) {
        return context.read(connection -> Sql.number(connection,
                "SELECT COUNT(*) FROM player_mail WHERE to_uuid = ? AND read_at IS NULL", player));
    }

    /** As mensagens mais novas, que passam a contar como lidas. */
    public CompletableFuture<List<Mail>> read(UUID player) {
        return context.write(connection -> {
            List<Mail> mail = Sql.list(connection, "SELECT id, from_uuid, body, created_at, read_at FROM player_mail "
                    + "WHERE to_uuid = ? ORDER BY id DESC LIMIT ?", MailService::mail, player, PAGE);
            for (Mail message : mail) {
                Sql.update(connection, "UPDATE player_mail SET read_at = ? WHERE id = ? AND read_at IS NULL",
                        System.currentTimeMillis(), message.id());
            }
            return mail;
        });
    }

    private static Mail mail(ResultSet row) throws SQLException {
        String from = row.getString("from_uuid");
        long readAt = row.getLong("read_at");
        return new Mail(row.getLong("id"), from == null ? null : UUID.fromString(from), row.getString("body"),
                Instant.ofEpochMilli(row.getLong("created_at")), readAt > 0);
    }

    /** O texto pronto para mostrar. O que um jogador escreveu nunca vira formatação. */
    public static Component text(Mail mail) {
        return mail.from() == null ? MiniMessage.miniMessage().deserialize(mail.body()) : Component.text(mail.body());
    }

    /** @return falso se a mensagem não existe ou não é do jogador */
    public CompletableFuture<Boolean> delete(UUID player, long id) {
        return context.write(connection ->
                Sql.update(connection, "DELETE FROM player_mail WHERE id = ? AND to_uuid = ?", id, player) > 0);
    }

    public CompletableFuture<Integer> clear(UUID player) {
        return context.write(connection -> Sql.update(connection, "DELETE FROM player_mail WHERE to_uuid = ?", player));
    }

    void purge() {
        long limit = Instant.now().minus(context.settings().get().social().keepMail()).toEpochMilli();
        context.logFailure(context.write(connection ->
                Sql.update(connection, "DELETE FROM player_mail WHERE created_at < ?", limit)),
                "Falha ao apagar correio antigo.");
    }
}
