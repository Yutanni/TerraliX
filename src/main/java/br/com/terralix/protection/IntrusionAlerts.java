package br.com.terralix.protection;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.admin.log.LogKind;
import br.com.terralix.claims.Claim;
import br.com.terralix.config.SocialSettings;
import br.com.terralix.core.Context;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.players.Preference;
import br.com.terralix.social.visit.VisitBook;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/** Avisa quem cuida de um terreno quando alguém insiste em mexer nele. */
public final class IntrusionAlerts implements DenialListener, Listener {

    private record Pair(UUID intruder, long claim) {
    }

    /** @param alerted se o aviso deste período já saiu */
    private record Attempts(Instant since, int count, boolean alerted) {
    }

    private final Map<Pair, Attempts> attempts = new HashMap<>();
    private final Context context;

    public IntrusionAlerts(Context context) {
        this.context = context;
    }

    @Override
    public void denied(Player player, Claim claim, Location location, ClaimAction action) {
        if (!context.isActive(VisitBook.MODULE)) {
            return;
        }
        SocialSettings settings = context.settings().get().social();
        Pair pair = new Pair(player.getUniqueId(), claim.id());
        Instant now = Instant.now();
        Attempts last = attempts.get(pair);
        if (last == null || now.isAfter(last.since().plus(settings.intrusionInterval()))) {
            last = new Attempts(now, 0, false);
        }
        int count = last.count() + 1;
        boolean alert = !last.alerted() && count >= settings.intrusionAttempts();
        attempts.put(pair, new Attempts(last.since(), count, last.alerted() || alert));
        if (!alert) {
            return;
        }
        context.audit().record(new AuditLog.Entry(claim.id(), player.getUniqueId(), LogKind.INTRUSION.action(),
                AuditLog.Position.of(location), action.id()));
        Stream.concat(Stream.of(claim.owner()), claim.members().entrySet().stream()
                        .filter(entry -> entry.getValue().isAtLeast(ClaimRole.MODERATOR)).map(Map.Entry::getKey))
                .filter(id -> context.players().isOn(id, Preference.INTRUSION_ALERT))
                .map(context.server()::getPlayer).filter(Objects::nonNull)
                .forEach(guard -> context.messages().get().send(guard, "visita.invasao",
                        unparsed("jogador", player.getName()), unparsed("terreno", claim.name()),
                        unparsed("permissao", context.messages().get().word(action.id())), unparsed("x", String.valueOf(location.getBlockX())),
                        unparsed("y", String.valueOf(location.getBlockY())),
                        unparsed("z", String.valueOf(location.getBlockZ()))));
    }

    @EventHandler
    void onQuit(PlayerQuitEvent event) {
        attempts.keySet().removeIf(pair -> pair.intruder().equals(event.getPlayer().getUniqueId()));
    }
}
