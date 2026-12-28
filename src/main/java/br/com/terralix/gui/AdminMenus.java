package br.com.terralix.gui;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.admin.inactivity.Inactivity;
import br.com.terralix.admin.inactivity.InactivityService;
import br.com.terralix.claims.Claim;
import br.com.terralix.commands.Permissions;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;

/** Os menus da administração. */
final class AdminMenus {

    private final MenuData data;
    private final ClaimMenus claims;

    AdminMenus(MenuData data, ClaimMenus claims) {
        this.data = data;
        this.claims = claims;
    }

    /** Se a pessoa pode usar ao menos uma parte. */
    static boolean isOpenTo(Player player) {
        return Stream.of(Permissions.ADMIN_CLAIMS, Permissions.ADMIN_INACTIVE, Permissions.ADMIN_RESTORE,
                Permissions.ADMIN_BYPASS, Permissions.ADMIN_RELOAD, Permissions.ADMIN_BACKUP, Permissions.ADMIN_STATUS)
                .anyMatch(player::hasPermission);
    }

    Screen main() {
        return new Screen("administracao", canvas -> {
            Player player = canvas.viewer();
            if (player.hasPermission(Permissions.ADMIN_CLAIMS)) {
                canvas.button("terrenos", click -> click.open(all("")),
                        unparsed("quantidade", String.valueOf(data.context().claims().all().size())));
                canvas.button("estatisticas", click -> click.runAndClose(null, "terreno admin estatisticas"));
                canvas.button("historico", click -> click.runAndClose(null, "terreno admin historico"));
                canvas.button("sobreposicoes", click -> click.runAndClose(null, "terreno admin sobreposicoes"));
            }
            if (player.hasPermission(Permissions.ADMIN_INACTIVE) && data.context().isActive(InactivityService.MODULE)) {
                canvas.button("inativos", click -> click.load(data.inactivity().list(), this::inactive));
            }
            if (player.hasPermission(Permissions.ADMIN_RESTORE)) {
                canvas.button("abandonados", click -> click.load(data.context().claims().abandoned(), this::abandoned));
            }
            if (player.hasPermission(Permissions.ADMIN_EDIT)) {
                canvas.button("mundos", click -> click.runAndClose(null, "terreno admin mundos"));
            }
            if (player.hasPermission(Permissions.ADMIN_BYPASS)) {
                boolean on = data.context().access().isBypassing(player);
                canvas.button("bypass", Look.glowing(on), click -> click.run("terreno admin bypass"),
                        component("estado", canvas.word(on ? "ligado" : "desligado")));
            }
            if (player.hasPermission(Permissions.ADMIN_STATUS)) {
                canvas.button("situacao", click -> click.runAndClose(null, "terreno admin status"));
            }
            if (player.hasPermission(Permissions.ADMIN_BACKUP)) {
                canvas.button("backup", click -> click.runAndClose(null, "terreno admin backup"));
            }
            if (player.hasPermission(Permissions.ADMIN_RELOAD)) {
                canvas.button("recarregar", click -> click.runAndClose(null, "terreno admin reload"));
            }
        });
    }

    /** @param search parte do nome do terreno ou do dono */
    private Screen all(String search) {
        String text = search.toLowerCase(Locale.ROOT);
        return new Screen("todos-terrenos", canvas -> {
            canvas.button("procurar", click -> {
                if (click.isRight()) {
                    click.replace(all(""));
                } else {
                    click.ask("perguntar-procura", typed -> click.replace(all(typed)));
                }
            }, unparsed("procura", search.isEmpty() ? "-" : search));
            canvas.list(data.context().claims().all().stream()
                    .filter(claim -> text.isEmpty() || claim.name().toLowerCase(Locale.ROOT).contains(text)
                            || data.name(claim.owner()).toLowerCase(Locale.ROOT).contains(text))
                    .sorted(Comparator.comparingLong(Claim::id)).toList(), claim -> new Entry("terreno",
                    Look.head(claim.owner()).withText(claim.description()), click -> {
                        if (click.isRight()) {
                            click.runAndClose(null, "terreno admin ir " + claim.id());
                        } else {
                            click.open(one(claim.id()));
                        }
                    }, data.about(claim)));
        });
    }

    private Screen one(long id) {
        return new Screen("admin-terreno", () -> data.claim(id).map(data::about).orElse(TagResolver.empty()), canvas -> {
            Claim claim = data.claim(id).orElse(null);
            if (claim == null) {
                canvas.gone();
                return;
            }
            Player player = canvas.viewer();
            TagResolver about = data.about(claim);
            canvas.label("informacoes", Look.text(claim.description()), about);
            canvas.button("ir", click -> click.runAndClose(null, "terreno admin ir " + id), about);
            // Só mostra os botões que o cargo ou o bypass de quem abriu permite.
            canvas.button("gerenciar", click -> click.open(claims.manage(id)), about);
            if (player.hasPermission(Permissions.ADMIN_EDIT)) {
                canvas.button("expandir", click -> click.ask("perguntar-expandir",
                        blocks -> click.run("terreno admin expandir " + id + " " + blocks)), about);
                canvas.button("transferir", click -> click.pickPlayer(name -> click.confirm("confirmar-transferencia",
                        c -> c.run("terreno admin transferir " + id + " " + name), about, unparsed("jogador", name))));
                canvas.button("levar", click -> click.pickPlayer(
                        name -> click.run("terreno admin forcarentrada " + name + " " + id)));
            }
            if (player.hasPermission(Permissions.ADMIN_DELETE)) {
                canvas.button("deletar", click -> click.confirmCommand("confirmar-remocao", null,
                        "terreno admin deletar " + id, "terreno admin deletar confirmar", about,
                        unparsed("dias", String.valueOf(data.settings().claims().keepAbandoned().toDays()))));
            }
        });
    }

    private Screen inactive(List<Inactivity> all) {
        return new Screen("inativos", canvas -> canvas.list(all, idle -> {
            long id = idle.claim().id();
            boolean review = idle.stage() == Inactivity.Stage.REVIEW;
            return new Entry(review ? "revisao" : "parado", Look.head(idle.claim().owner()), click -> {
                if (click.isShift()) {
                    if (review) {
                        click.runAndClose(null, "terreno admin inativo liberar " + id);
                    }
                } else if (click.isRight()) {
                    click.run("terreno admin inativo manter " + id);
                    click.replace(inactive(all.stream().filter(other -> other != idle).toList()));
                } else {
                    click.runAndClose(null, "terreno admin ir " + id);
                }
            }, data.about(idle.claim()), component("situacao", data.text("inatividade.situacao." + idle.stage().id())),
                    unparsed("dias", String.valueOf(Duration.between(idle.lastActivity(), Instant.now()).toDays())));
        }));
    }

    private Screen abandoned(List<Claim> all) {
        return new Screen("abandonados", canvas -> canvas.list(all, claim -> new Entry("terreno",
                Look.head(claim.owner()).withText(claim.description()), click -> click.confirm("confirmar-restaurar", c -> {
                    c.run("terreno admin restaurar " + claim.id());
                    c.replace(abandoned(all.stream().filter(other -> other != claim).toList()));
                }, data.about(claim)), data.about(claim))));
    }
}
