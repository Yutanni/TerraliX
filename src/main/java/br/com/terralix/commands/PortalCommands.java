package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.Perk;
import br.com.terralix.core.Context;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.social.portal.Portal;
import br.com.terralix.social.portal.PortalService;
import br.com.terralix.social.visit.ClaimDirectory;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** {@code /terreno portal}. */
public final class PortalCommands implements CommandGroup {

    private final CommandSupport support;
    private final Context context;
    private final PortalService portals;
    private final ClaimDirectory directory;

    public PortalCommands(CommandSupport support, Context context, PortalService portals, ClaimDirectory directory) {
        this.support = support;
        this.context = context;
        this.portals = portals;
        this.directory = directory;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        return List.of(node("portal", this::list)
                .then(node("listar", this::list))
                .then(action("criar", Permissions.PORTAL, support.usage("/terreno portal criar <terreno>"))
                        .then(VisitCommands.claimName(directory).executes(support.run(PortalService.MODULE, (p, c) ->
                                VisitCommands.choose(support, directory, p, getString(c, "terreno"), "/terreno portal criar ",
                                        target -> create(p, target))))))
                .then(node("remover", this::remove)));
    }

    private LiteralArgumentBuilder<CommandSourceStack> node(String name, Consumer<Player> handler) {
        return action(name, Permissions.PORTAL, support.player(PortalService.MODULE, handler));
    }

    /** O portal fica onde o jogador está, então o terreno também precisa ser esse. */
    private void create(Player player, Claim target) {
        support.claimHere(player, ClaimRole.ADMIN).filter(claim -> support.hasPerk(player, claim, Perk.PORTAL)).ifPresent(claim -> {
            Location at = player.getLocation();
            int maximum = context.settings().get().social().portalsPerClaim();
            if (!claim.equals(context.claims().at(at))) {
                support.send(player, "terreno.fora");
            } else if (claim.id() == target.id()) {
                support.send(player, "portal.mesmo");
            } else if (portals.of(claim).size() >= maximum) {
                support.send(player, "portal.limite", unparsed("maximo", String.valueOf(maximum)));
            } else if (portals.at(at).isPresent()) {
                support.send(player, "portal.ocupado");
            } else {
                support.whenDone(player, portals.create(claim, at, target, player.getUniqueId()), portal ->
                        support.send(player, "portal.criado", unparsed("terreno", target.name())));
            }
        });
    }

    private void list(Player player) {
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim -> {
            List<Portal> here = portals.of(claim);
            support.send(player, here.isEmpty() ? "portal.vazio" : "portal.titulo", unparsed("terreno", claim.name()));
            here.forEach(portal -> support.send(player, "portal.linha", unparsed("terreno",
                            context.claims().byId(portal.target()).map(Claim::name).orElse("?")),
                    unparsed("x", String.valueOf(portal.x())), unparsed("y", String.valueOf(portal.y())),
                    unparsed("z", String.valueOf(portal.z()))));
        });
    }

    private void remove(Player player) {
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim -> portals.of(claim).stream()
                .min(Comparator.comparingDouble(portal -> player.getLocation().toVector().distanceSquared(
                        new Vector(portal.x() + 0.5, portal.y(), portal.z() + 0.5))))
                .ifPresentOrElse(portal -> support.whenDone(player, portals.remove(portal, player.getUniqueId()), ignored ->
                                support.send(player, "portal.removido", unparsed("terreno",
                                        context.claims().byId(portal.target()).map(Claim::name).orElse("?")))),
                        () -> support.send(player, "portal.vazio", unparsed("terreno", claim.name()))));
    }
}
