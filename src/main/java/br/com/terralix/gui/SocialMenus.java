package br.com.terralix.gui;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.VisitRules.Category;
import br.com.terralix.commands.CommandSupport;
import br.com.terralix.players.Preference;
import br.com.terralix.social.mail.Mail;
import br.com.terralix.social.mail.MailService;
import br.com.terralix.social.visit.ClaimDirectory.Order;
import br.com.terralix.social.visit.ClaimDirectory.Query;
import java.util.List;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/** Visitar, favoritos, correio, perfil e preferências. */
final class SocialMenus {

    private final MenuData data;
    private final ClaimMenus claims;

    SocialMenus(MenuData data, ClaimMenus claims) {
        this.data = data;
        this.claims = claims;
    }

    /** A central de terrenos abertos. */
    Screen central(Query query) {
        return new Screen("central", canvas -> {
            canvas.button("ordem", click -> {
                Order next = MenuData.next(Order.values(), query.order());
                click.replace(central(new Query(query.name(), query.owner(), query.category(),
                        next == null ? Order.POPULARES : next)));
            }, component("ordem", canvas.word("ordem-" + query.order().id())));
            canvas.button("categoria", click -> click.replace(central(new Query(query.name(), query.owner(),
                    MenuData.next(Category.values(), query.category()), query.order()))),
                    component("categoria", query.category() == null ? canvas.word("todos") : data.category(query.category())));
            canvas.button("procurar", click -> {
                if (click.isRight()) {
                    click.replace(central(new Query("", "", query.category(), query.order())));
                } else {
                    click.ask("perguntar-procura", text -> click.replace(
                            central(new Query(text, query.owner(), query.category(), query.order()))));
                }
            }, unparsed("procura", query.name().isEmpty() ? "-" : query.name()));
            canvas.button("favoritos", click -> click.open(favorites()));
            canvas.list(data.directory().search(query), claim -> place(canvas, claim));
        });
    }

    Screen favorites() {
        return new Screen("favoritos", canvas -> canvas.list(data.visits().favorites(canvas.viewerId()),
                claim -> place(canvas, claim)));
    }

    private Entry place(Canvas canvas, Claim claim) {
        boolean favorite = data.visits().isFavorite(canvas.viewerId(), claim);
        return new Entry("terreno", Look.head(claim.owner()).withText(claim.description()), click -> {
            if (click.isShift()) {
                claims.openRatings(click, claim);
            } else if (click.isRight()) {
                click.run("terreno favorito " + (favorite ? "remover" : "adicionar") + " #" + claim.id());
            } else {
                ClaimMenus.visit(click, claim);
            }
        }, data.about(claim), component("favorito", canvas.word(favorite ? "sim" : "nao")));
    }

    Screen preferences() {
        return new Screen("configuracoes", canvas -> {
            for (Preference preference : Preference.values()) {
                boolean on = data.context().players().isOn(canvas.viewerId(), preference);
                canvas.button(preference.id(), Look.glowing(on), click -> click.run("terreno preferencias " + preference.id()),
                        component("estado", canvas.word(on ? "ligado" : "desligado")));
            }
        });
    }

    // Correio

    void openMail(Click click) {
        click.load(data.mail().read(click.player().getUniqueId()), this::mail);
    }

    private Screen mail(List<Mail> messages) {
        return new Screen("correio", canvas -> {
            canvas.button("escrever", click -> click.pickPlayer(name -> click.ask("perguntar-carta",
                    text -> click.run("correio enviar " + name + " " + text), unparsed("jogador", name))));
            canvas.button("limpar", click -> click.confirm("confirmar-limpar", c -> {
                c.runConfirmed(null, "correio limpar", "correio limpar confirmar");
                c.replace(mail(List.of()));
            }));
            canvas.list(messages, message -> {
                String text = PlainTextComponentSerializer.plainText().serialize(MailService.text(message));
                Look look = (message.from() == null ? Look.PLAIN : Look.head(message.from())).withText(text);
                return new Entry(message.from() == null ? "aviso" : "carta", look, click -> {
                    click.run("correio apagar " + message.id());
                    click.replace(mail(messages.stream().filter(other -> other.id() != message.id()).toList()));
                }, unparsed("jogador", message.from() == null ? "" : data.name(message.from())),
                        unparsed("data", CommandSupport.date(message.sentAt())));
            });
        });
    }

    // Perfil

    void openProfile(Click click) {
        click.load(data.achievements().of(click.player().getUniqueId()), all -> new Screen("perfil", canvas -> {
            int points = data.reputation().cached(canvas.viewerId());
            canvas.button("reputacao", Look.head(canvas.viewerId()), c -> c.runAndClose(null, "terreno reputacao"),
                    unparsed("jogador", canvas.viewer().getName()), unparsed("pontos", String.valueOf(points)),
                    component("titulo", data.reputation().title(points)), unparsed("quantidade", String.valueOf(
                            all.stream().filter(progress -> progress.completedAt() != null).count())),
                    unparsed("total", String.valueOf(all.size())));
            canvas.list(all, progress -> {
                String id = progress.achievement().id();
                boolean done = progress.completedAt() != null;
                return new Entry(done ? "conquista-completa" : "conquista", Look.glowing(done), Canvas.NOTHING,
                        component("conquista", data.text("conquista.nome." + id)),
                        component("descricao", data.text("conquista.descricao." + id)),
                        unparsed("atual", String.valueOf(Math.min(progress.count(), progress.achievement().goal()))),
                        unparsed("meta", String.valueOf(progress.achievement().goal())));
            });
        }));
    }

    /** Convites para terrenos. */
    Screen invites() {
        return new Screen("convites", canvas -> canvas.list(data.invites().forPlayer(canvas.viewerId()), invite -> new Entry(
                "convite", Look.head(invite.invitedBy()), click -> click.run(
                        "terreno convite " + (click.isRight() ? "recusar " : "aceitar ") + invite.id()),
                unparsed("terreno", data.claim(invite.claim()).map(Claim::name).orElse("?")),
                unparsed("jogador", data.name(invite.invitedBy())), component("cargo", data.role(invite.role())))));
    }
}
