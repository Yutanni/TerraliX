package br.com.terralix.social.mail;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.core.Context;
import br.com.terralix.core.Module;
import java.time.Duration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.scheduler.BukkitTask;
import org.jspecify.annotations.Nullable;

/** Avisa quem entra com correio por ler e apaga o correio antigo. */
public final class MailModule implements Module, Listener {

    /** Para o aviso não se perder entre as mensagens de entrada. */
    private static final Duration JOIN_DELAY = Duration.ofSeconds(3);
    private static final Duration PURGE_INTERVAL = Duration.ofHours(6);

    private final Context context;
    private final MailService mail;

    private @Nullable BukkitTask purge;

    public MailModule(Context context, MailService mail) {
        this.context = context;
        this.mail = mail;
    }

    @Override
    public String id() {
        return MailService.MODULE;
    }

    @Override
    public void enable() {
        context.listen(this);
        mail.purge();
        purge = context.tasks().repeat(PURGE_INTERVAL, mail::purge);
    }

    @Override
    public void disable() {
        HandlerList.unregisterAll(this);
        if (purge != null) {
            purge.cancel();
            purge = null;
        }
    }

    @EventHandler
    void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        context.tasks().later(JOIN_DELAY, () -> context.logFailure(mail.unread(player.getUniqueId())
                .thenAccept(unread -> {
                    if (unread > 0 && player.isOnline()) {
                        context.messages().get().send(player, "correio.por-ler",
                                unparsed("quantidade", String.valueOf(unread)));
                    }
                }), "Falha ao ler o correio de " + player.getName() + "."));
    }
}
