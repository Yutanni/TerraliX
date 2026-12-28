package br.com.terralix.social.chat;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimsModule;
import br.com.terralix.config.Messages;
import br.com.terralix.core.Context;
import br.com.terralix.core.Module;
import br.com.terralix.permissions.ClaimRole;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/** O chat de cada terreno. Uma pessoa pode mandar uma mensagem só ou deixar o chat dela preso a um terreno. */
public final class ClaimChat implements Module, Listener {

    public static final String MODULE = "chat";

    /** Quem escreve só para um terreno. O chat chega fora da thread principal. */
    private final Map<UUID, Long> fixed = new ConcurrentHashMap<>();
    /** O último terreno em que cada um conversou, para responder de longe. */
    private final Map<UUID, Long> latest = new ConcurrentHashMap<>();
    private final Context context;

    public ClaimChat(Context context) {
        this.context = context;
    }

    @Override
    public String id() {
        return MODULE;
    }

    @Override
    public Set<String> dependencies() {
        return Set.of(ClaimsModule.ID);
    }

    @Override
    public void enable() {
        context.listen(this);
    }

    @Override
    public void disable() {
        HandlerList.unregisterAll(this);
        fixed.clear();
        latest.clear();
    }

    /** O terreno em que o jogador está; se não for dele, o da última conversa; se não houver, o único que ele tem. */
    public Optional<Claim> choose(Player player) {
        UUID id = player.getUniqueId();
        Claim here = context.claims().at(player.getLocation());
        if (here != null && isIn(here, id)) {
            return Optional.of(here);
        }
        Optional<Claim> last = Optional.ofNullable(latest.get(id)).flatMap(context.claims()::byId).filter(c -> isIn(c, id));
        if (last.isPresent()) {
            return last;
        }
        List<Claim> all = context.claims().all().stream().filter(claim -> isIn(claim, id)).limit(2).toList();
        return all.size() == 1 ? Optional.of(all.getFirst()) : Optional.empty();
    }

    private static boolean isIn(Claim claim, UUID player) {
        return claim.roleOf(player).isAtLeast(ClaimRole.MEMBER);
    }

    /** O terreno a que o chat do jogador está preso. */
    public Optional<Claim> fixedOn(Player player) {
        return Optional.ofNullable(fixed.get(player.getUniqueId())).flatMap(context.claims()::byId);
    }

    public void fix(Player player, Claim claim) {
        fixed.put(player.getUniqueId(), claim.id());
    }

    public void release(Player player) {
        fixed.remove(player.getUniqueId());
    }

    /** Também vai para o console, para a administração poder conferir uma denúncia. */
    public void say(Player author, Claim claim, String text) {
        latest.put(author.getUniqueId(), claim.id());
        TagResolver about = TagResolver.resolver(unparsed("terreno", claim.name()), unparsed("jogador", author.getName()),
                component("cargo", context.messages().get().get("cargo." + claim.roleOf(author.getUniqueId()).id())),
                unparsed("texto", text));
        Component line = context.messages().get().get("chat.linha", about);
        for (Player member : context.server().getOnlinePlayers()) {
            if (isIn(claim, member.getUniqueId()) && !context.players().hasBlocked(member.getUniqueId(), author.getUniqueId())) {
                context.messages().get().deliver(member, line);
            }
        }
        context.logger().info("[chat de " + claim.name() + " #" + claim.id() + "] " + author.getName() + ": " + text);
    }

    /** Depois dos plugins de silenciar, que cancelam antes, e antes dos que mostram a mensagem para todos. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        Long id = fixed.get(player.getUniqueId());
        if (id == null) {
            return;
        }
        event.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(event.message()).strip();
        context.tasks().main().execute(() -> context.claims().byId(id).filter(claim -> isIn(claim, player.getUniqueId()))
                .ifPresentOrElse(claim -> say(player, claim, text), () -> {
                    // A mensagem não vai para o chat de todos: ela era só para o terreno.
                    release(player);
                    context.messages().get().send(player, "chat.saiu-do-terreno");
                }));
    }

    @EventHandler
    void onQuit(PlayerQuitEvent event) {
        fixed.remove(event.getPlayer().getUniqueId());
        latest.remove(event.getPlayer().getUniqueId());
    }
}
