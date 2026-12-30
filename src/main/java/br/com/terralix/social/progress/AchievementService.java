package br.com.terralix.social.progress;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;

import br.com.terralix.core.Context;
import br.com.terralix.core.SimpleModule;
import br.com.terralix.social.activity.Activities;
import br.com.terralix.social.activity.Activity;
import br.com.terralix.social.mail.MailService;
import br.com.terralix.storage.Sql;
import br.com.terralix.utils.Sounds;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** Conta o progresso das conquistas, inclusive de quem não está no servidor. */
public final class AchievementService {

    public static final String MODULE = "conquistas";

    /** @param completedAt {@code null} se ainda falta */
    public record Progress(Achievement achievement, int count, @Nullable Instant completedAt) {
    }

    private final Context context;
    private final MailService mail;
    private final Activities.Listener listener = (activity, player, other) -> advance(activity, player);

    public AchievementService(Context context, MailService mail) {
        this.context = context;
        this.mail = mail;
    }

    public SimpleModule module() {
        return new SimpleModule(MODULE, Set.of(), () -> context.activities().listen(listener),
                () -> context.activities().forget(listener));
    }

    private void advance(Activity activity, UUID player) {
        List<Achievement> moving = Arrays.stream(Achievement.values()).filter(a -> a.activity() == activity).toList();
        if (moving.isEmpty()) {
            return;
        }
        context.logFailure(context.write(connection -> {
            List<Achievement> completed = new ArrayList<>();
            for (Achievement achievement : moving) {
                Sql.update(connection, "INSERT INTO player_achievements (player_uuid, achievement, progress) "
                        + "VALUES (?, ?, 1) ON CONFLICT (player_uuid, achievement) DO UPDATE SET progress = progress + 1 "
                        + "WHERE completed_at IS NULL", player, achievement.id());
                if (Sql.update(connection, "UPDATE player_achievements SET completed_at = ? WHERE player_uuid = ? "
                        + "AND achievement = ? AND completed_at IS NULL AND progress >= ?", System.currentTimeMillis(),
                        player, achievement.id(), achievement.goal()) > 0) {
                    completed.add(achievement);
                }
            }
            return completed;
        }).thenAccept(completed -> completed.forEach(achievement -> celebrate(player, achievement))),
                "Falha ao gravar o progresso de " + player + ".");
    }

    private void celebrate(UUID player, Achievement achievement) {
        Component name = context.messages().get().get("conquista.nome." + achievement.id());
        mail.notify(player, "conquista.desbloqueada", component("conquista", name));
        context.activities().record(Activity.ACHIEVEMENT_UNLOCKED, player);
        Player online = context.server().getPlayer(player);
        if (online != null) {
            Sounds.play(online, 0.6F, 1, "UI_TOAST_CHALLENGE_COMPLETE", "ENTITY_PLAYER_LEVELUP", "LEVEL_UP");
        }
    }

    /** Todas as conquistas, na ordem em que foram criadas. */
    public CompletableFuture<List<Progress>> of(UUID player) {
        return context.read(connection -> {
            Map<String, Progress> found = new HashMap<>();
            for (Achievement achievement : Achievement.values()) {
                Sql.list(connection, "SELECT progress, completed_at FROM player_achievements WHERE player_uuid = ? "
                        + "AND achievement = ?", row -> {
                            long completed = row.getLong(2);
                            return found.put(achievement.id(), new Progress(achievement, row.getInt(1),
                                    completed == 0 ? null : Instant.ofEpochMilli(completed)));
                        }, player, achievement.id());
            }
            return Arrays.stream(Achievement.values())
                    .map(a -> found.getOrDefault(a.id(), new Progress(a, 0, null))).toList();
        });
    }
}
