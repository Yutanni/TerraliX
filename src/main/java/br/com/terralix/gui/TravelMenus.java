package br.com.terralix.gui;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.commands.Permissions;
import br.com.terralix.players.Preference;
import br.com.terralix.teleport.home.Home;
import br.com.terralix.teleport.tpa.TpaRequest;
import br.com.terralix.utils.Durations;
import java.util.List;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Homes, warps e pedidos de teleporte. */
final class TravelMenus {

    private final MenuData data;

    TravelMenus(MenuData data) {
        this.data = data;
    }

    Screen teleports() {
        return new Screen("teleportes", canvas -> {
            Player player = canvas.viewer();
            if (player.hasPermission(Permissions.TPA)) {
                canvas.button("ir-ate", click -> click.pickPlayer(name -> click.runAndClose(null, "tpa " + name)));
                List<TpaRequest> received = data.tpa().received(player.getUniqueId());
                if (!received.isEmpty()) {
                    String name = data.name(received.getLast().requester());
                    canvas.button("responder", Look.head(received.getLast().requester()), click ->
                            click.runAndClose(null, (click.isRight() ? "tpdeny " : "tpaccept ") + name), unparsed("jogador", name));
                }
                if (!data.tpa().sent(player.getUniqueId()).isEmpty()) {
                    canvas.button("cancelar", click -> click.run("tpcancel"));
                }
                boolean on = data.context().players().isOn(player.getUniqueId(), Preference.TELEPORT_REQUESTS);
                canvas.button("receber", Look.glowing(on), click -> click.run("tptoggle"),
                        component("estado", canvas.word(on ? "ligado" : "desligado")));
                canvas.button("bloqueados", click -> click.open(blocked()), unparsed("quantidade",
                        String.valueOf(data.context().players().blockedBy(player.getUniqueId()).size())));
            }
            if (player.hasPermission(Permissions.TPA_HERE)) {
                canvas.button("chamar", click -> click.pickPlayer(name -> click.runAndClose(null, "tpahere " + name)));
            }
            if (player.hasPermission(Permissions.BACK)) {
                canvas.button("retornar", click -> click.runAndClose(null, "back"));
            }
            if (player.hasPermission(Permissions.HOME)) {
                canvas.button("homes", click -> click.open(homes()));
            }
            if (player.hasPermission(Permissions.WARP)) {
                canvas.button("warps", click -> click.open(warps()),
                        unparsed("quantidade", String.valueOf(data.warps().openTo(player).size())));
            }
        });
    }

    /** Um clique em alguém bloqueado desbloqueia. */
    private Screen blocked() {
        return new Screen("tpa-bloqueados", canvas -> {
            canvas.button("adicionar", click -> click.pickPlayer(name -> click.run("tpblock " + name)));
            canvas.list(data.context().players().blockedBy(canvas.viewerId()), player -> new Entry("jogador", Look.head(player),
                    click -> click.run("tpblock " + data.name(player)), unparsed("jogador", data.name(player))));
        });
    }

    Screen homes() {
        return new Screen("homes", canvas -> {
            Player player = canvas.viewer();
            List<Home> own = data.homes().of(player.getUniqueId());
            canvas.button("criar", click -> click.ask("perguntar-home", name -> click.run("sethome " + name)),
                    unparsed("quantidade", String.valueOf(own.size())),
                    unparsed("maximo", String.valueOf(data.homes().limit(player))));
            canvas.button("amigos", click -> click.load(data.homes().sharedWith(player.getUniqueId()), TravelMenus.this::friends));
            canvas.button("historico", click -> click.runAndClose(null, "homes historico"));
            canvas.list(own, home -> new Entry(home.primary() ? "principal" : "home", Look.text(home.description()), click -> {
                if (click.isRight()) {
                    click.open(home(home.name()));
                } else {
                    click.runAndClose(null, "home " + home.name());
                }
            }, about(home)));
        });
    }

    private TagResolver about(Home home) {
        World world = data.context().server().getWorld(home.place().world());
        return TagResolver.resolver(unparsed("home", home.name()), unparsed("dono", data.name(home.owner())),
                unparsed("mundo", world == null ? "?" : world.getName()),
                unparsed("x", String.valueOf((int) Math.floor(home.place().x()))),
                unparsed("y", String.valueOf((int) Math.floor(home.place().y()))),
                unparsed("z", String.valueOf((int) Math.floor(home.place().z()))));
    }

    private Screen friends(List<Home> shared) {
        return new Screen("homes-amigos", canvas -> canvas.list(shared, home -> new Entry("home", Look.head(home.owner())
                .withText(home.description()), click -> click.runAndClose(null, "home " + data.name(home.owner()) + " " + home.name()),
                about(home))));
    }

    private Screen home(String name) {
        return new Screen("home", unparsed("home", name), canvas -> {
            Home home = data.homes().find(canvas.viewerId(), name).orElse(null);
            if (home == null) {
                canvas.gone();
                return;
            }
            TagResolver about = about(home);
            canvas.button("ir", Look.text(home.description()), click -> click.runAndClose(null, "home " + name), about);
            canvas.button("principal", Look.glowing(home.primary()), click -> click.run("homes principal " + name));
            canvas.button("mover", click -> click.confirm("confirmar-mover-home", c -> c.run("sethome " + name), about));
            canvas.button("renomear", click -> click.ask("perguntar-home", newName -> {
                click.back();
                click.run("renamehome " + name + " " + newName);
            }));
            canvas.button("descricao", Look.text(home.description()), click -> {
                if (click.isRight()) {
                    click.run("homes descricao " + name);
                } else {
                    click.ask("perguntar-descricao", text -> click.run("homes descricao " + name + " " + text));
                }
            });
            canvas.button("compartilhar", click -> {
                String command = click.isRight() ? "homes descompartilhar " : "homes compartilhar ";
                click.pickPlayer(friend -> click.run(command + name + " " + friend));
            });
            canvas.button("deletar", click -> click.confirm("confirmar-home", c -> c.run("delhome " + name), about));
        });
    }

    Screen warps() {
        return new Screen("warps", canvas -> canvas.list(data.warps().openTo(canvas.viewer()), warp -> new Entry("warp",
                Look.text(warp.description()).withIcon(warp.icon() == null ? null : new ItemStack(warp.icon())), click -> click.runAndClose(null, "warp " + warp.name()),
                unparsed("warp", warp.name()), unparsed("preco", data.payments().format(warp.cost())),
                unparsed("espera", warp.cooldown().isZero() ? "-" : Durations.text(warp.cooldown())))));
    }
}
