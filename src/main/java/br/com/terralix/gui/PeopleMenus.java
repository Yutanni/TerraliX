package br.com.terralix.gui;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.commands.CommandSupport.Focus;
import br.com.terralix.commands.Permissions;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.permissions.RuleSubject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.jspecify.annotations.Nullable;

/** Os menus de quem pode o quê em um terreno: membros, permissões, bloqueados e convidados. */
final class PeopleMenus {

    private final MenuData data;

    PeopleMenus(MenuData data) {
        this.data = data;
    }

    private Screen screen(String id, long claimId, BiConsumer<Canvas, Claim> drawing) {
        Supplier<TagResolver> title = () -> data.claim(claimId).map(data::about).orElse(TagResolver.empty());
        return new Screen(id, title, canvas -> data.claim(claimId).ifPresentOrElse(
                claim -> drawing.accept(canvas, claim), canvas::gone));
    }

    // Membros

    Screen members(long id) {
        Focus place = new Focus(id, null);
        return screen("membros", id, (canvas, claim) -> {
            canvas.button("adicionar", click -> click.pickPlayer(name -> click.open(newMember(place, name))), data.about(claim));
            List<Entry> entries = new ArrayList<>();
            claim.members().entrySet().stream().sorted(Map.Entry.<UUID, ClaimRole>comparingByValue().reversed())
                    .map(member -> new Entry("membro", Look.head(member.getKey()),
                            click -> click.open(member(id, member.getKey())), unparsed("jogador", data.name(member.getKey())),
                            component("cargo", data.role(member.getValue())))).forEach(entries::add);
            data.invites().forClaim(id).stream().map(invite -> new Entry("convite", Look.head(invite.player()),
                    click -> click.run(place, "terreno membro cancelar " + data.name(invite.player())),
                    unparsed("jogador", data.name(invite.player())), component("cargo", data.role(invite.role()))))
                    .forEach(entries::add);
            canvas.list(entries, Function.identity());
        });
    }

    /** Escolhe o cargo de quem vai ser convidado. */
    private Screen newMember(Focus place, String name) {
        return new Screen("cargos", unparsed("jogador", name), canvas -> canvas.list(ClaimRole.ASSIGNABLE, role ->
                new Entry(role.id(), Look.PLAIN, click -> {
                    click.back();
                    click.run(place, "terreno membro adicionar " + name + " " + role.id());
                }, component("cargo", data.role(role)))));
    }

    private Screen member(long id, UUID member) {
        Focus place = new Focus(id, null);
        String name = data.name(member);
        return new Screen("membro", unparsed("jogador", name), canvas -> {
            Claim claim = data.claim(id).filter(c -> c.members().containsKey(member)).orElse(null);
            if (claim == null) {
                canvas.gone();
                return;
            }
            TagResolver about = TagResolver.resolver(data.about(claim), unparsed("jogador", name),
                    component("cargo", data.role(claim.roleOf(member))));
            canvas.label("informacoes", Look.head(member), about);
            canvas.button("promover", click -> click.run(place, "terreno membro promover " + name), about);
            canvas.button("rebaixar", click -> click.run(place, "terreno membro rebaixar " + name), about);
            canvas.button("remover", click -> click.confirm("confirmar-remover-membro",
                    c -> c.run(place, "terreno membro remover " + name), about), about);
            if (data.may(canvas.viewer(), claim, ClaimRole.MODERATOR, Permissions.CLAIM_PERMISSION)) {
                canvas.button("permissoes", click -> click.open(subject(id, null, new RuleSubject.Player(member))));
            }
        });
    }

    // Permissões

    /** @param subdivision {@code null} para o terreno inteiro */
    Screen rules(long id, @Nullable Long subdivision) {
        return screen("permissoes", id, (canvas, claim) -> {
            Subdivision place = subdivision == null ? null : claim.subdivision(subdivision).orElse(null);
            if (subdivision != null && place == null) {
                canvas.gone();
                return;
            }
            canvas.label("lugar", unparsed("lugar", place == null ? claim.name() : claim.name() + "/" + place.name()));
            canvas.button("jogador-novo", click -> click.pickPlayer(name -> data.context().names().find(name)
                    .ifPresentOrElse(player -> click.open(subject(id, subdivision, new RuleSubject.Player(player))),
                            () -> data.context().messages().get().send(click.player(), "jogador-desconhecido",
                                    unparsed("jogador", name)))));
            List<Entry> entries = new ArrayList<>();
            for (ClaimRole role : ClaimRole.CONFIGURABLE) {
                entries.add(new Entry(role.id(), Look.PLAIN,
                        click -> click.open(subject(id, subdivision, new RuleSubject.Role(role))),
                        component("cargo", data.role(role)), component("permissoes", data.support().actions(action ->
                                data.context().access().roleAllows(claim, place, role, action)))));
            }
            Set<UUID> players = new TreeSet<>(claim.rules().players());
            if (place != null) {
                players.addAll(place.rules().players());
            }
            players.forEach(player -> entries.add(new Entry("jogador", Look.head(player),
                    click -> click.open(subject(id, subdivision, new RuleSubject.Player(player))),
                    unparsed("jogador", data.name(player)), component("permissoes", data.support().actions(action ->
                            data.context().access().allows(claim, place, player, action))))));
            canvas.list(entries, Function.identity());
        });
    }

    /** Cada permissão de um cargo ou jogador. */
    private Screen subject(long id, @Nullable Long subdivision, RuleSubject subject) {
        Focus focus = new Focus(id, subdivision);
        Component who = switch (subject) {
            case RuleSubject.Role(ClaimRole role) -> data.role(role);
            case RuleSubject.Player(UUID player) -> Component.text(data.name(player));
        };
        String command = "terreno " + (subdivision == null ? "" : "sub ") + "permissao " + switch (subject) {
            case RuleSubject.Role(ClaimRole role) -> "cargo " + role.id();
            case RuleSubject.Player(UUID player) -> "jogador " + data.name(player);
        } + " ";
        return new Screen("permissoes-de", component("alvo", who), canvas -> {
            Claim claim = data.claim(id).orElse(null);
            Subdivision place = claim == null || subdivision == null ? null : claim.subdivision(subdivision).orElse(null);
            if (claim == null || subdivision != null && place == null) {
                canvas.gone();
                return;
            }
            for (ClaimAction action : ClaimAction.values()) {
                boolean allowed = switch (subject) {
                    case RuleSubject.Role(ClaimRole role) -> data.context().access().roleAllows(claim, place, role, action);
                    case RuleSubject.Player(UUID player) -> data.context().access().allows(claim, place, player, action);
                };
                Boolean rule = (place == null ? claim.rules() : place.rules()).get(subject, action);
                canvas.button(action.id(), Look.glowing(allowed), click -> click.run(focus, command + action.id() + value(click)),
                        component("situacao", canvas.word(allowed ? "permitido" : "negado")),
                        component("origem", canvas.word(rule == null ? "regra-padrao" : "regra-propria")));
            }
            canvas.button("tudo", click -> click.run(focus, command + "tudo" + value(click)), component("alvo", who));
        });
    }

    private static String value(Click click) {
        return click.isShift() ? " padrao" : click.isRight() ? " negar" : " permitir";
    }

    // Visitação

    /** @param blocked falso para a lista de convidados */
    Screen visitors(long id, boolean blocked) {
        Focus place = new Focus(id, null);
        String add = blocked ? "terreno bloquear " : "terreno convidado adicionar ";
        String remove = blocked ? "terreno desbloquear " : "terreno convidado remover ";
        return screen(blocked ? "bloqueados" : "convidados", id, (canvas, claim) -> {
            canvas.button("adicionar", click -> click.pickPlayer(name -> click.run(place, add + name)));
            canvas.list(blocked ? claim.visiting().blocked() : claim.visiting().guests(), player ->
                    new Entry("jogador", Look.head(player), click -> click.run(place, remove + data.name(player)),
                            unparsed("jogador", data.name(player))));
        });
    }
}
