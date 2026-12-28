package br.com.terralix.permissions.invite;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.config.Messages;
import br.com.terralix.utils.PlayerNames;
import br.com.terralix.utils.Tasks;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/** Avisa os jogadores sobre convites: na hora, ao entrar no servidor e quando vencem. */
public final class InviteNotifier implements Listener {

    /** Para o aviso não se perder entre as mensagens de entrada. */
    private static final Duration JOIN_DELAY = Duration.ofSeconds(2);

    private final Server server;
    private final InviteService invites;
    private final ClaimService claims;
    private final PlayerNames names;
    private final Tasks tasks;
    private final Supplier<Messages> messages;

    public InviteNotifier(Server server, InviteService invites, ClaimService claims, PlayerNames names, Tasks tasks,
                          Supplier<Messages> messages) {
        this.server = server;
        this.invites = invites;
        this.claims = claims;
        this.names = names;
        this.tasks = tasks;
        this.messages = messages;
    }

    @EventHandler
    void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        tasks.later(JOIN_DELAY, () -> {
            if (player.isOnline()) {
                invites.forPlayer(player.getUniqueId()).forEach(invite -> show(player, invite));
            }
        });
    }

    /** Mostra o convite com os botões de aceitar e recusar. */
    public void show(Player player, Invite invite) {
        Messages texts = messages.get();
        texts.send(player, "convite.recebido",
                unparsed("terreno", claims.byId(invite.claim()).map(Claim::name).orElse("?")),
                unparsed("jogador", names.of(invite.invitedBy())),
                component("cargo", texts.get("cargo." + invite.role().id())),
                unparsed("horas", String.valueOf(hoursLeft(invite))),
                component("aceitar", texts.get("convite.botao-aceitar")
                        .clickEvent(ClickEvent.runCommand("/terreno convite aceitar " + invite.id()))),
                component("recusar", texts.get("convite.botao-recusar")
                        .clickEvent(ClickEvent.runCommand("/terreno convite recusar " + invite.id()))));
    }

    /** Envia uma mensagem a um jogador, se ele estiver no servidor. */
    public void tell(UUID id, String key, TagResolver... placeholders) {
        Player player = server.getPlayer(id);
        if (player != null) {
            messages.get().send(player, key, placeholders);
        }
    }

    void expired(Invite invite) {
        TagResolver claim = unparsed("terreno", claims.byId(invite.claim()).map(Claim::name).orElse("?"));
        tell(invite.player(), "convite.expirou", claim);
        tell(invite.invitedBy(), "convite.expirou-enviado", claim, unparsed("jogador", names.of(invite.player())));
    }

    private static long hoursLeft(Invite invite) {
        return Math.max(1, Math.ceilDiv(Duration.between(Instant.now(), invite.expiresAt()).toMinutes(), 60L));
    }
}
