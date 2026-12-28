package br.com.terralix.gui;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.commands.CommandSupport.Focus;
import br.com.terralix.economy.rental.Rental;
import br.com.terralix.economy.rental.RentalService;
import br.com.terralix.economy.rental.RentalStatus;
import br.com.terralix.economy.rental.RentalTerms;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.utils.Durations;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

/** Os menus do aluguel. O que muda alguma coisa executa o comando equivalente. */
final class RentalMenus {

    private final MenuData data;

    RentalMenus(MenuData data) {
        this.data = data;
    }

    /** O que os itens de um subterreno mostram, inclusive a situação do aluguel. */
    TagResolver about(Canvas canvas, Subdivision subdivision) {
        Subdivision.Box box = subdivision.box();
        Component situation = data.rentals().rental(subdivision)
                .map(rental -> canvas.word("alugado", unparsed("jogador", data.name(rental.tenant())),
                        component("situacao", data.support().situation(rental, data.payments()))))
                .or(() -> data.rentals().offer(subdivision).map(offer -> canvas.word("para-alugar",
                        unparsed("preco", data.payments().format(offer.price())),
                        unparsed("prazo", Durations.text(offer.period())))))
                .orElseGet(() -> canvas.word("nao-aluga"));
        return TagResolver.resolver(unparsed("subterreno", subdivision.name()),
                unparsed("largura", String.valueOf((long) box.maxX() - box.minX() + 1)),
                unparsed("comprimento", String.valueOf((long) box.maxZ() - box.minZ() + 1)),
                unparsed("de", box.minY() == Subdivision.Box.BOTTOM ? "-" : String.valueOf(box.minY())),
                unparsed("ate", box.maxY() == Subdivision.Box.TOP ? "-" : String.valueOf(box.maxY())),
                component("restrito", canvas.word(subdivision.restricted() ? "sim" : "nao")),
                component("aluguel", situation));
    }

    /** Os botões do aluguel no menu de um subterreno. */
    void buttons(Canvas canvas, Claim claim, Subdivision subdivision) {
        UUID viewer = canvas.viewerId();
        Optional<Rental> rental = data.rentals().rental(subdivision);
        boolean owner = isOwner(canvas, claim);
        TagResolver about = about(canvas, subdivision);
        if (owner) {
            canvas.button("condicoes", click -> click.open(conditions(claim.id(), subdivision.id())), about);
        }
        if (rental.isPresent() ? owner || rental.get().tenant().equals(viewer)
                : data.rentals().termsFor(viewer, subdivision).isPresent()) {
            canvas.button("contrato", click -> click.open(contract(claim.id(), subdivision.id())), about);
        }
    }

    private boolean isOwner(Canvas canvas, Claim claim) {
        return data.context().access().isAtLeast(canvas.viewer(), claim, ClaimRole.OWNER);
    }

    /** Os lugares que o jogador aluga, as propostas para ele e o caminho para achar outros. */
    Screen own() {
        return new Screen("alugueis", canvas -> {
            UUID viewer = canvas.viewerId();
            canvas.button("procurar", click -> click.open(available()),
                    unparsed("quantidade", String.valueOf(data.rentals().available().size())));
            int stored = data.rentals().storage().count(viewer);
            canvas.button("guarda-volumes", Look.glowing(stored > 0), click -> click.run("terreno aluguel buscar"),
                    unparsed("quantidade", String.valueOf(stored)));
            List<Entry> entries = new ArrayList<>();
            data.rentals().proposalsFor(viewer).forEach(proposal -> entries.add(entry("proposta", canvas, proposal)));
            data.rentals().of(viewer).forEach(rental -> entries.add(entry("contrato", canvas, rental)));
            canvas.list(entries, Function.identity());
        });
    }

    private Entry entry(String item, Canvas canvas, Rental rental) {
        String place = data.claim(rental.claim()).map(claim -> RentalService.describe(claim, rental)).orElse("?");
        return new Entry(item, Look.PLAIN, click -> click.open(contract(rental.claim(), rental.subdivision())),
                unparsed("lugar", place), unparsed("preco", data.payments().format(rental.price())),
                unparsed("prazo", Durations.text(rental.terms().period())),
                component("situacao", data.support().situation(rental, data.payments())),
                unparsed("tempo", Durations.text(Duration.between(Instant.now(), data.rentals().expiresAt(rental)))));
    }

    /** Os lugares que qualquer um pode alugar. */
    Screen available() {
        return new Screen("para-alugar", canvas -> canvas.list(data.rentals().available().entrySet(), place -> {
            Claim claim = place.getValue();
            Subdivision subdivision = place.getKey();
            return new Entry("lugar", Look.PLAIN, click -> {
                if (click.isRight()) {
                    ClaimMenus.visit(click, claim);
                } else {
                    click.open(contract(claim.id(), subdivision.id()));
                }
            }, data.about(claim), about(canvas, subdivision));
        }));
    }

    /** Um menu de um subterreno, que some junto com ele. */
    private Screen screen(String id, long claimId, long subdivisionId, Drawing drawing) {
        Supplier<TagResolver> title = () -> data.claim(claimId).flatMap(claim -> claim.subdivision(subdivisionId)
                .map(s -> (TagResolver) unparsed("lugar", claim.name() + "/" + s.name()))).orElse(TagResolver.empty());
        return new Screen(id, title, canvas -> {
            Claim claim = data.claim(claimId).orElse(null);
            Subdivision subdivision = claim == null ? null : claim.subdivision(subdivisionId).orElse(null);
            if (subdivision == null) {
                canvas.gone();
            } else {
                drawing.draw(canvas, claim, subdivision);
            }
        });
    }

    @FunctionalInterface
    private interface Drawing {

        void draw(Canvas canvas, Claim claim, Subdivision subdivision);
    }

    /** O contrato em andamento ou, em um lugar livre, as condições para quem pode alugar. */
    private Screen contract(long claimId, long subdivisionId) {
        Focus place = new Focus(claimId, subdivisionId);
        return screen("contrato", claimId, subdivisionId, (canvas, claim, subdivision) -> {
            UUID viewer = canvas.viewerId();
            Optional<Rental> rental = data.rentals().rental(subdivision);
            Optional<RentalTerms> terms = rental.map(Rental::terms).or(() -> data.rentals().termsFor(viewer, subdivision));
            if (terms.isEmpty()) {
                canvas.gone();
                return;
            }
            TagResolver about = TagResolver.resolver(about(canvas, subdivision), about(canvas, terms.get()),
                    unparsed("lugar", claim.name() + "/" + subdivision.name()), unparsed("dono", data.name(claim.owner())));
            canvas.label("condicoes", Look.text(terms.get().rules()), about);
            canvas.label("permissoes", component("permissoes", data.support().actions(terms.get().actions()::contains)));
            if (rental.isPresent()) {
                canvas.label("situacao", component("situacao", data.support().situation(rental.get(), data.payments())),
                        unparsed("jogador", data.name(rental.get().tenant())),
                        unparsed("convidados", guests(rental.get())));
                if (rental.get().tenant().equals(viewer)) {
                    tenantButtons(canvas, rental.get(), place, about);
                } else if (isOwner(canvas, claim) && rental.get().status() != RentalStatus.CLOSING) {
                    canvas.button("encerrar", click -> click.confirmCommand("confirmar-encerrar", place,
                            "terreno aluguel cancelar", "terreno aluguel cancelar confirmar", about));
                }
            } else if (!claim.isOwnedBy(viewer)) {
                canvas.button("alugar", click -> click.confirmCommand("confirmar-aluguel", place, "terreno aluguel alugar",
                        "terreno aluguel alugar confirmar", about), about);
                data.rentals().proposal(subdivision).filter(proposal -> proposal.tenant().equals(viewer)).ifPresent(
                        proposal -> canvas.button("recusar", click -> click.run("terreno aluguel recusar " + proposal.id())));
            }
        });
    }

    private void tenantButtons(Canvas canvas, Rental rental, Focus place, TagResolver about) {
        if (rental.status() == RentalStatus.CLOSING) {
            canvas.button("entregar", click -> click.confirmCommand("confirmar-entregar", place, "terreno aluguel entregar",
                    "terreno aluguel entregar confirmar", about));
            return;
        }
        TagResolver due = unparsed("preco", data.payments().format(rental.due()));
        canvas.button("pagar", Look.glowing(rental.status().isLate()), click -> click.confirm("confirmar-pagar",
                c -> c.run(place, "terreno aluguel pagar"), due), due);
        canvas.button("automatico", Look.glowing(rental.isAutomatic()), click -> click.run(place,
                "terreno aluguel automatico " + (rental.isAutomatic() ? "nao" : "sim")),
                component("automatico", canvas.word(rental.isAutomatic() ? "ligado" : "desligado")));
        if (rental.terms().sharing()) {
            canvas.button("autorizar", click -> {
                if (click.isRight()) {
                    click.pickPlayer(name -> click.run(place, "terreno aluguel desautorizar " + name));
                } else if (click.isShift()) {
                    click.pickPlayer(name -> click.ask("perguntar-tempo", time ->
                            click.run(place, "terreno aluguel autorizar " + name + " " + time)));
                } else {
                    click.pickPlayer(name -> click.run(place, "terreno aluguel autorizar " + name));
                }
            }, unparsed("convidados", guests(rental)));
        }
        canvas.button("encerrar", click -> click.confirmCommand("confirmar-deixar", place, "terreno aluguel cancelar",
                "terreno aluguel cancelar confirmar", about));
    }

    private String guests(Rental rental) {
        return rental.guests().isEmpty() ? "-"
                : rental.guests().keySet().stream().map(data::name).sorted().collect(Collectors.joining(", "));
    }

    private TagResolver about(Canvas canvas, RentalTerms terms) {
        return TagResolver.resolver(unparsed("preco", data.payments().format(terms.price())),
                unparsed("prazo", Durations.text(terms.period())), unparsed("caucao", data.payments().format(terms.deposit())),
                unparsed("inicio", data.payments().format(terms.upfront())),
                component("duracao", terms.isOpenEnded() ? canvas.word("indeterminado") : canvas.word("cobrancas",
                        unparsed("quantidade", String.valueOf(terms.payments())),
                        unparsed("tempo", Durations.text(terms.period().multipliedBy(terms.payments()))))),
                component("dividir", canvas.word(terms.sharing() ? "sim" : "nao")));
    }

    /** O que o dono pede e permite. Vale para os próximos contratos. */
    private Screen conditions(long claimId, long subdivisionId) {
        Focus place = new Focus(claimId, subdivisionId);
        return screen("condicoes-aluguel", claimId, subdivisionId, (canvas, claim, subdivision) -> {
            Optional<Rental> rental = data.rentals().rental(subdivision);
            RentalTerms terms = data.rentals().terms(subdivision);
            TagResolver about = TagResolver.resolver(about(canvas, subdivision), about(canvas, terms));
            canvas.button("oferecer", click -> click.ask("perguntar-aluguel",
                    price -> click.run(place, "terreno aluguel oferecer " + price)), about);
            if (rental.isEmpty()) {
                canvas.button("propor", click -> click.pickPlayer(name -> click.ask("perguntar-aluguel",
                        price -> click.run(place, "terreno aluguel propor " + name + " " + price))), about);
            }
            if (data.rentals().offer(subdivision).isPresent() || data.rentals().proposal(subdivision).isPresent()) {
                canvas.button("retirar", click -> click.run(place, "terreno aluguel retirar"));
            }
            canvas.button("dividir", Look.glowing(terms.sharing()), click -> click.run(place,
                    "terreno aluguel dividir " + (terms.sharing() ? "nao" : "sim")), about);
            canvas.button("regras", Look.text(terms.rules()), click -> {
                if (click.isRight()) {
                    click.run(place, "terreno aluguel regras limpar");
                } else {
                    click.ask("perguntar-regras", text -> click.run(place, "terreno aluguel regras " + text));
                }
            });
            // Durante um contrato, as permissões mostradas são as dele, e só dá para aumentar.
            Set<ClaimAction> allowed = rental.map(r -> r.terms().actions()).orElse(terms.actions());
            for (ClaimAction action : ClaimAction.values()) {
                boolean on = allowed.contains(action);
                canvas.button(action.id(), Look.glowing(on), click -> click.run(place,
                                "terreno aluguel permissao " + action.id() + (on ? " nao" : " sim")),
                        component("situacao", canvas.word(on ? "permitido" : "negado")));
            }
        });
    }
}
