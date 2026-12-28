package br.com.terralix.gui;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.admin.log.BlockLog;
import br.com.terralix.admin.log.LogEntry;
import br.com.terralix.admin.log.LogFilter;
import br.com.terralix.admin.log.LogKind;
import br.com.terralix.claims.BlockBalance;
import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimColor;
import br.com.terralix.claims.ClaimFlag;
import br.com.terralix.claims.VisitRules;
import br.com.terralix.claims.VisitRules.Category;
import br.com.terralix.claims.flight.FlightService;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.commands.CommandSupport;
import br.com.terralix.commands.CommandSupport.Focus;
import br.com.terralix.commands.FlagCommands;
import br.com.terralix.commands.Permissions;
import br.com.terralix.commands.PromotionCommands;
import br.com.terralix.config.FlagSettings;
import br.com.terralix.config.Settings;
import br.com.terralix.economy.Payments;
import br.com.terralix.economy.ShopItem;
import br.com.terralix.economy.rental.RentalService;
import br.com.terralix.economy.vault.VaultService;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.protection.ProtectionModule;
import br.com.terralix.social.chat.ClaimChat;
import br.com.terralix.social.portal.PortalService;
import br.com.terralix.social.visit.VisitBook;
import br.com.terralix.utils.Durations;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.Supplier;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** Os menus de um terreno. */
final class ClaimMenus {

    private static final int LOG_ENTRIES = 280;
    private static final int GUESTS = 280;
    private static final int RATINGS = 280;
    private static final int VAULT_ENTRIES = 280;

    private final MenuData data;
    private final PeopleMenus people;
    private final RentalMenus rentals;
    private final EstateMenus estate;

    ClaimMenus(MenuData data, PeopleMenus people, RentalMenus rentals, EstateMenus estate) {
        this.data = data;
        this.people = people;
        this.rentals = rentals;
        this.estate = estate;
    }

    /** Um menu de um terreno, que some junto com ele. */
    private Screen screen(String id, long claimId, BiConsumer<Canvas, Claim> drawing) {
        Supplier<TagResolver> title = () -> data.claim(claimId).map(data::about).orElse(TagResolver.empty());
        return new Screen(id, title, canvas -> data.claim(claimId).ifPresentOrElse(
                claim -> drawing.accept(canvas, claim), canvas::gone));
    }

    // Escolher um terreno

    Screen own() {
        return new Screen("meus-terrenos", canvas -> {
            UUID id = canvas.viewerId();
            canvas.label("resumo", unparsed("quantidade", String.valueOf(data.context().claims().ownedBy(id).size())),
                    unparsed("maximo", String.valueOf(data.context().claims().maxClaims(id))),
                    unparsed("blocos", String.valueOf(data.context().claims().usedBlocks(id))));
            canvas.list(joined(canvas.viewer(), ClaimRole.MEMBER), claim -> entry(canvas, claim, click -> {
                if (click.isRight()) {
                    visit(click, claim);
                } else {
                    click.open(manage(claim.id()));
                }
            }));
        });
    }

    /** Abre {@code next} para o terreno em que a pessoa está ou para um que ela escolher. */
    void choose(Click click, ClaimRole role, LongFunction<Screen> next) {
        Player player = click.player();
        Claim here = data.context().claims().at(player.getLocation());
        List<Claim> all = joined(player, role);
        if (here != null && data.context().access().isAtLeast(player, here, role)) {
            click.open(next.apply(here.id()));
        } else if (all.size() == 1) {
            click.open(next.apply(all.getFirst().id()));
        } else {
            click.open(new Screen("escolher-terreno", canvas -> canvas.list(joined(player, role),
                    claim -> entry(canvas, claim, c -> c.replace(next.apply(claim.id()))))));
        }
    }

    /** Os terrenos em que o jogador tem ao menos o cargo, com os dele primeiro. */
    private List<Claim> joined(Player player, ClaimRole role) {
        UUID id = player.getUniqueId();
        return data.context().claims().all().stream().filter(claim -> claim.roleOf(id).isAtLeast(role))
                .sorted(Comparator.comparing((Claim claim) -> !claim.isOwnedBy(id)).thenComparingLong(Claim::id)).toList();
    }

    private Entry entry(Canvas canvas, Claim claim, Consumer<Click> action) {
        ClaimRole role = claim.roleOf(canvas.viewerId());
        return new Entry(role == ClaimRole.OWNER ? "terreno" : "participa", Look.text(claim.description()), action,
                data.about(claim), component("cargo", data.role(role)));
    }

    static void visit(Click click, Claim claim) {
        click.runAndClose(null, "terreno visitar #" + claim.id());
    }

    // Um terreno

    /** Não passa pelo comando, que escolhe o terreno em que a pessoa está. */
    private void toggleChat(Click click, Claim claim) {
        Player player = click.player();
        if (data.chat().fixedOn(player).filter(fixed -> fixed.id() == claim.id()).isPresent()) {
            data.chat().release(player);
        } else {
            data.chat().fix(player, claim);
        }
        click.refresh();
    }

    private Screen vault(long id, VaultService.Statement found) {
        Focus place = new Focus(id, null);
        return screen("cofre", id, (canvas, claim) -> {
            canvas.label("saldo", unparsed("valor", data.payments().format(found.balance())));
            canvas.button("depositar", click -> click.ask("perguntar-deposito", amount ->
                    click.runAndClose(place, "terreno cofre depositar " + amount)));
            if (data.context().access().isAtLeast(canvas.viewer(), claim, data.settings().economy().vaultRole())) {
                canvas.button("retirar", click -> click.ask("perguntar-retirada", amount ->
                        click.runAndClose(place, "terreno cofre retirar " + amount)));
            }
            canvas.list(found.entries(), entry -> new Entry(entry.amount() >= 0 ? "entrou" : "saiu", Look.PLAIN, null,
                    unparsed("valor", data.payments().format(Math.abs(entry.amount()))),
                    unparsed("jogador", data.name(entry.player())), unparsed("data", CommandSupport.date(entry.when()))));
        });
    }

    Screen manage(long id) {
        Focus place = new Focus(id, null);
        return screen("terreno", id, (canvas, claim) -> {
            Player player = canvas.viewer();
            TagResolver about = data.about(claim);
            canvas.label("informacoes", Look.text(claim.description()), about,
                    component("cargo", data.role(claim.roleOf(player.getUniqueId()))));
            canvas.button("ir", click -> visit(click, claim), about);
            if (data.may(player, claim, ClaimRole.MODERATOR, Permissions.CLAIM_MEMBER)) {
                canvas.button("membros", click -> click.open(people.members(id)), about);
            }
            if (data.may(player, claim, ClaimRole.MODERATOR, Permissions.CLAIM_PERMISSION)) {
                canvas.button("permissoes", click -> click.open(people.rules(id, null)));
            }
            if (data.may(player, claim, ClaimRole.MEMBER, Permissions.CLAIM_SUBDIVISION)) {
                canvas.button("subterrenos", click -> click.open(subdivisions(id)), about);
            }
            if (data.may(player, claim, ClaimRole.MODERATOR, Permissions.CLAIM_VISITING) && active(VisitBook.MODULE)) {
                canvas.button("visitacao", click -> click.open(visiting(id)), about);
            }
            if (data.may(player, claim, ClaimRole.MODERATOR, Permissions.CLAIM_LOGS) && active(BlockLog.MODULE)) {
                canvas.button("historico", click -> openLog(click, id, null, false));
            }
            if (data.may(player, claim, ClaimRole.MEMBER, Permissions.CLAIM_MEMBER)) {
                canvas.button("quem", click -> click.runAndClose(place, "terreno quem"), about);
            }
            if (data.may(player, claim, ClaimRole.MEMBER, Permissions.CLAIM_FLAGS) && active(ProtectionModule.ID)) {
                canvas.button("regras", click -> click.open(flags(id)));
            }
            if (player.hasPermission(Permissions.FLIGHT) && active(FlightService.MODULE)
                    && data.flights().check(player, claim).isEmpty()) {
                boolean wanted = data.flights().isWanted(player);
                canvas.button("voar", Look.glowing(wanted), click -> click.run(null, "terreno voar"),
                        component("ligado", canvas.word(wanted ? "sim" : "nao")));
            }
            if (player.hasPermission(Permissions.CLAIM_CHAT) && active(ClaimChat.MODULE)
                    && claim.roleOf(player.getUniqueId()).isAtLeast(ClaimRole.MEMBER)) {
                boolean here = data.chat().fixedOn(player).filter(fixed -> fixed.id() == id).isPresent();
                canvas.button("chat", Look.glowing(here), click -> toggleChat(click, claim),
                        component("ligado", canvas.word(here ? "sim" : "nao")));
            }
            if (data.may(player, claim, ClaimRole.MEMBER, Permissions.VAULT) && active(VaultService.MODULE)) {
                canvas.button("cofre", click -> click.load(data.vaults().statement(claim, VAULT_ENTRIES),
                        found -> vault(id, found)));
            }
            if (data.may(player, claim, ClaimRole.MEMBER, Permissions.CLAIM_INFO)) {
                canvas.button("estatisticas", click -> click.runAndClose(place, "terreno estatisticas"));
            }
            if (data.may(player, claim, ClaimRole.ADMIN, Permissions.CLAIM_EDIT)) {
                canvas.button("nome", click -> click.ask("perguntar-nome", name -> click.run(place, "terreno nome " + name)));
                canvas.button("descricao", Look.text(claim.description()), click -> {
                    if (click.isRight()) {
                        click.run(place, "terreno descricao");
                    } else {
                        click.ask("perguntar-descricao", text -> click.run(place, "terreno descricao " + text));
                    }
                });
                Optional<ClaimColor> color = ClaimColor.byId(claim.color());
                canvas.button("cor", Look.PLAIN.withIcon(color.map(ClaimColor::block).orElse(null)),
                        click -> click.open(colors(id)), unparsed("cor", color.map(found -> data.support().commandWord(found.id())).orElse("-")));
            }
            if (data.may(player, claim, ClaimRole.ADMIN, Permissions.SHOP) && active(Payments.MODULE)) {
                canvas.button("espaco", click -> click.open(shop(id)), about);
            }
            if (data.may(player, claim, ClaimRole.ADMIN, Permissions.PORTAL) && active(PortalService.MODULE)) {
                canvas.button("portais", click -> click.open(portals(id)),
                        unparsed("quantidade", String.valueOf(data.portals().of(claim).size())),
                        unparsed("maximo", String.valueOf(data.settings().social().portalsPerClaim())));
            }
            if (data.may(player, claim, ClaimRole.ADMIN, Permissions.ADVERTISE) && active(PromotionCommands.ADVERTISING)) {
                double price = data.payments().price(data.settings().social().adPrice());
                canvas.button("anunciar", click -> click.confirmCommand("confirmar-anuncio", place, "terreno anunciar",
                        "terreno anunciar confirmar", about, unparsed("preco", data.payments().format(price))),
                        unparsed("preco", data.payments().format(price)));
            }
            if (EstateMenus.isOpenTo(data, player) && claim.isOwnedBy(player.getUniqueId())) {
                canvas.button("vender", Look.glowing(data.estate().listings().of(claim).isPresent()),
                        click -> click.open(estate.manage(id)), about);
            }
            ownerButtons(canvas, claim, place, about);
        });
    }

    private void ownerButtons(Canvas canvas, Claim claim, Focus place, TagResolver about) {
        Player player = canvas.viewer();
        if (claim.isOwnedBy(player.getUniqueId()) && player.hasPermission(Permissions.CLAIM_LEVEL_UP)) {
            List<Settings.Level> levels = data.settings().levels();
            if (claim.level() >= levels.size()) {
                canvas.label("nivel-maximo", about);
            } else {
                Settings.Level next = data.settings().level(claim.level() + 1);
                Duration missing = next.age().minus(Duration.between(claim.createdAt(), Instant.now()));
                TagResolver cost = TagResolver.resolver(about, unparsed("proximo", next.name()),
                        unparsed("experiencia", String.valueOf(next.experience())),
                        unparsed("preco", data.payments().format(data.payments().price(next.price()))),
                        unparsed("espera", missing.isPositive() ? Durations.text(missing) : "-"),
                        unparsed("area", Settings.Level.text(next.maxArea())),
                        unparsed("novos-membros", Settings.Level.text(next.maxMembers())),
                        unparsed("novos-subterrenos", Settings.Level.text(next.maxSubdivisions())));
                canvas.button("nivel", click -> click.confirmCommand("confirmar-nivel", place, "terreno evoluir",
                        "terreno evoluir confirmar", cost), cost);
            }
        }
        if (data.may(player, claim, ClaimRole.OWNER, Permissions.CLAIM_TRANSFER)) {
            canvas.button("transferir", click -> click.pickPlayer(name -> click.confirmCommand("confirmar-transferencia",
                    place, "terreno transferir " + name, "terreno transferir confirmar", about, unparsed("jogador", name))));
        }
        if (data.may(player, claim, ClaimRole.OWNER, Permissions.CLAIM_ABANDON)) {
            canvas.button("abandonar", click -> click.confirmCommand("confirmar-abandono", place, "terreno abandonar",
                    "terreno abandonar confirmar", about, unparsed("dias",
                            String.valueOf(data.settings().claims().keepAbandoned().toDays()))));
        }
        if (data.may(player, claim, ClaimRole.OWNER, Permissions.CLAIM_DELETE)) {
            canvas.button("deletar", click -> click.confirmCommand("confirmar-exclusao", place, "terreno deletar",
                    "terreno deletar confirmar", about));
        }
        if (claim.members().containsKey(player.getUniqueId()) && player.hasPermission(Permissions.CLAIM_INVITE)) {
            canvas.button("sair", click -> click.confirmCommand("confirmar-saida", place, "terreno sair",
                    "terreno sair confirmar", about));
        }
    }

    private boolean active(String module) {
        return data.context().isActive(module);
    }

    private Screen flags(long id) {
        Focus place = new Focus(id, null);
        return screen("regras", id, (canvas, claim) -> {
            FlagSettings rules = data.settings().flags();
            boolean manages = data.may(canvas.viewer(), claim, ClaimRole.ADMIN, Permissions.CLAIM_FLAGS);
            canvas.list(List.of(ClaimFlag.values()), flag -> {
                boolean on = rules.isOn(claim, flag);
                boolean fixed = rules.locked().contains(flag);
                return new Entry(flag.id(), Look.glowing(on), !manages || fixed ? Canvas.NOTHING : click -> click.run(place,
                        "terreno regras " + flag.id() + " " + (click.isRight() ? FlagCommands.DEFAULT
                                : on ? CommandSupport.NO : CommandSupport.YES)),
                        component("nome", data.text("regras.nome." + flag.id())),
                        component("explicacao", data.text("regras.explicacao." + flag.id())),
                        component("valor", canvas.word(on ? "sim" : "nao")),
                        component("ajuda", canvas.word(fixed ? "regra-fixa" : manages ? "regra-mudar" : "regra-ver")));
            });
        });
    }

    private Screen colors(long id) {
        Focus place = new Focus(id, null);
        return screen("cores", id, (canvas, claim) -> {
            canvas.button("nenhuma", click -> click.run(place, "terreno cor nenhuma"));
            canvas.list(List.of(ClaimColor.values()), color -> new Entry("cor",
                    Look.glowing(color.id().equals(claim.color())).withIcon(color.block()),
                    click -> click.run(place, "terreno cor " + color.id()), unparsed("cor", data.support().commandWord(color.id()))));
        });
    }

    private Screen shop(long id) {
        Focus place = new Focus(id, null);
        return screen("loja", id, (canvas, claim) -> canvas.list(data.settings().economy().shop().entrySet().stream()
                .filter(offer -> offer.getValue().maximum() > 0 && (offer.getKey() != ShopItem.BLOCKS || active(BlockBalance.MODULE)))
                .sorted(Map.Entry.comparingByKey()).toList(), offer -> {
                    ShopItem item = offer.getKey();
                    long bought = switch (item) {
                        case CLAIMS -> data.context().claims().extraClaims(canvas.viewerId());
                        case BLOCKS -> data.balances().of(canvas.viewerId()).bought();
                        default -> item.bought(claim.extras());
                    };
                    TagResolver about = TagResolver.resolver(
                            component("item", data.text("loja.item." + item.id(),
                                    unparsed("quantidade", String.valueOf(offer.getValue().amount())))),
                            unparsed("preco", data.payments().format(offer.getValue().price())),
                            unparsed("comprado", String.valueOf(bought)),
                            unparsed("maximo", String.valueOf(offer.getValue().maximum())));
                    return new Entry(item.id(), Look.PLAIN, click -> click.confirmCommand("confirmar-compra", place,
                            "terreno comprar " + item.id(), "terreno comprar confirmar", about), about);
                }));
    }

    private Screen portals(long id) {
        Focus place = new Focus(id, null);
        return screen("portais", id, (canvas, claim) -> {
            canvas.button("criar", click -> click.ask("perguntar-destino",
                    name -> click.run(place, "terreno portal criar " + name)));
            canvas.button("remover", click -> click.run(place, "terreno portal remover"));
            canvas.list(data.portals().of(claim), portal -> new Entry("portal", Look.PLAIN, Canvas.NOTHING,
                    unparsed("terreno", data.claim(portal.target()).map(Claim::name).orElse("?")),
                    unparsed("x", String.valueOf(portal.x())), unparsed("y", String.valueOf(portal.y())),
                    unparsed("z", String.valueOf(portal.z()))));
        });
    }

    // Subterrenos

    private Screen subdivisions(long id) {
        return screen("subterrenos", id, (canvas, claim) -> {
            if (data.may(canvas.viewer(), claim, ClaimRole.ADMIN, Permissions.CLAIM_SUBDIVISION)) {
                // A seleção é feita no mundo, então o menu precisa sair da frente.
                canvas.button("criar", click -> click.ask("perguntar-subterreno",
                        name -> click.runAndClose(new Focus(id, null), "terreno sub criar " + name)), data.about(claim));
            }
            canvas.list(claim.subdivisions(), subdivision -> new Entry("subterreno", Look.PLAIN,
                    click -> click.open(subdivision(id, subdivision.id())), rentals.about(canvas, subdivision)));
        });
    }

    private Screen subdivision(long claimId, long id) {
        Focus place = new Focus(claimId, id);
        return screen("subterreno", claimId, (canvas, claim) -> {
            Subdivision subdivision = claim.subdivision(id).orElse(null);
            if (subdivision == null) {
                canvas.gone();
                return;
            }
            Player player = canvas.viewer();
            TagResolver about = rentals.about(canvas, subdivision);
            canvas.label("informacoes", about);
            if (data.may(player, claim, ClaimRole.ADMIN, Permissions.CLAIM_SUBDIVISION)) {
                canvas.button("nome", click -> click.ask("perguntar-subterreno",
                        name -> click.run(place, "terreno sub nome " + name)));
                canvas.button("altura", click -> click.ask("perguntar-altura",
                        heights -> click.run(place, "terreno sub altura " + heights)), about);
                canvas.button("restrito", Look.glowing(subdivision.restricted()), click -> click.run(place,
                        "terreno sub restrito " + (subdivision.restricted() ? "nao" : "sim")), about);
                canvas.button("deletar", click -> click.confirmCommand("confirmar-subterreno", place, "terreno sub deletar",
                        "terreno sub deletar confirmar", about));
            }
            if (data.may(player, claim, ClaimRole.MODERATOR, Permissions.CLAIM_PERMISSION)) {
                canvas.button("permissoes", click -> click.open(people.rules(claimId, id)));
                canvas.button("autorizar", click -> {
                    String command = click.isRight() ? "terreno sub desautorizar " : "terreno sub autorizar ";
                    click.pickPlayer(name -> click.run(place, command + name));
                });
            }
            if (active(RentalService.MODULE) && player.hasPermission(Permissions.RENTAL)) {
                rentals.buttons(canvas, claim, subdivision);
            }
        });
    }

    // Visitação

    private Screen visiting(long id) {
        Focus place = new Focus(id, null);
        return screen("visitacao", id, (canvas, claim) -> {
            VisitRules rules = claim.visiting();
            TagResolver about = TagResolver.resolver(data.about(claim),
                    unparsed("bloqueados", String.valueOf(rules.blocked().size())),
                    unparsed("convidados", String.valueOf(rules.guests().size())),
                    component("entrada", canvas.word(rules.entry() == null ? "nao" : "sim")));
            canvas.button("acesso", click -> {
                VisitRules.Mode next = MenuData.next(VisitRules.Mode.values(), rules.mode());
                click.run(place, "terreno acesso " + (next == null ? VisitRules.Mode.PRIVATE : next).id());
            }, about);
            canvas.button("categoria", click -> {
                Category next = MenuData.next(Category.values(), rules.category());
                click.run(place, "terreno categoria " + (next == null ? "nenhuma" : next.id()));
            }, about);
            canvas.button("boas-vindas", Look.text(rules.welcome()), click -> {
                if (click.isRight()) {
                    click.run(place, "terreno boasvindas");
                } else {
                    click.ask("perguntar-boas-vindas", text -> click.run(place, "terreno boasvindas " + text));
                }
            });
            canvas.button("entrada", click -> click.run(place, click.isRight() ? "terreno entrada remover" : "terreno entrada"),
                    about);
            canvas.button("bloqueados", click -> click.open(people.visitors(id, true)), about);
            canvas.button("convidados", click -> click.open(people.visitors(id, false)), about);
            canvas.button("visitantes", click -> click.load(data.visits().guests(claim, GUESTS, 0),
                    guests -> new Screen("visitantes", data.about(claim), list -> list.list(guests, guest -> new Entry(
                            "visitante", Look.head(guest.player()), Canvas.NOTHING, unparsed("jogador", data.name(guest.player())),
                            unparsed("visitas", String.valueOf(guest.visits())),
                            unparsed("data", CommandSupport.date(guest.lastVisit())),
                            unparsed("tempo", Durations.text(guest.total())))))), about);
            canvas.button("avaliacoes", click -> openRatings(click, claim), about);
        });
    }

    void openRatings(Click click, Claim claim) {
        click.load(data.visits().ratings(claim, RATINGS), ratings -> new Screen("avaliacoes", data.about(claim), canvas -> {
            if (!claim.members().containsKey(canvas.viewerId()) && !claim.isOwnedBy(canvas.viewerId())) {
                canvas.button("avaliar", c -> c.ask("perguntar-avaliacao",
                        text -> c.run(new Focus(claim.id(), null), "terreno avaliar " + text)));
            }
            canvas.list(ratings, rating -> new Entry("avaliacao", Look.head(rating.player()).withText(rating.comment()),
                    Canvas.NOTHING, unparsed("jogador", data.name(rating.player())),
                    unparsed("nota", CommandSupport.stars(rating.stars())),
                    unparsed("data", CommandSupport.date(rating.when()))));
        }));
    }

    // Histórico

    /** @param kind só um tipo, ou {@code null} para todos */
    private void openLog(Click click, long id, @Nullable LogKind kind, boolean replace) {
        LogFilter filter = LogFilter.ALL.in(id).of(kind == null ? Set.of() : Set.of(kind));
        Function<List<LogEntry>, Screen> screen = entries -> screen("historico", id, (canvas, claim) -> {
            canvas.button("tipo", c -> openLog(c, id, MenuData.next(LogKind.values(), kind), true),
                    component("tipo", canvas.word(kind == null ? "todos" : "registro-" + kind.id())));
            canvas.list(entries, entry -> new Entry(entry.kind().id(), Look.PLAIN, Canvas.NOTHING,
                    component("linha", data.query().line(entry))));
        });
        if (replace) {
            click.reload(data.log().search(filter, LOG_ENTRIES, 0), screen);
        } else {
            click.load(data.log().search(filter, LOG_ENTRIES, 0), screen);
        }
    }
}
