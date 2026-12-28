package br.com.terralix.gui;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.BlockBalance;
import br.com.terralix.claims.Claim;
import br.com.terralix.commands.CommandSupport;
import br.com.terralix.commands.Permissions;
import br.com.terralix.economy.rental.RentalService;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.realestate.ListingService;
import br.com.terralix.social.mail.MailService;
import br.com.terralix.social.progress.AchievementService;
import br.com.terralix.social.visit.ClaimDirectory;
import br.com.terralix.social.visit.VisitBook;
import br.com.terralix.teleport.TeleportModule;
import br.com.terralix.teleport.home.HomesModule;
import java.util.UUID;
import org.bukkit.entity.Player;

/** O que {@code /terreno} abre. */
public final class MainMenu {

    private final MenuData data;
    private final MenuService menus;
    private final PeopleMenus people;
    private final RentalMenus rentals;
    private final ClaimMenus claims;
    private final TravelMenus travel;
    private final SocialMenus social;
    private final EstateMenus estate;
    private final AdminMenus admin;

    public MainMenu(MenuData data, MenuService menus) {
        this.data = data;
        this.menus = menus;
        this.people = new PeopleMenus(data);
        this.rentals = new RentalMenus(data);
        this.estate = new EstateMenus(data, rentals);
        this.claims = new ClaimMenus(data, people, rentals, estate);
        this.travel = new TravelMenus(data);
        this.social = new SocialMenus(data, claims);
        this.admin = new AdminMenus(data, claims);
    }

    /** @return falso se os menus estão desligados */
    public boolean open(Player player) {
        boolean active = data.context().isActive(MenuService.MODULE);
        if (active) {
            menus.open(player, screen());
        }
        return active;
    }

    private Screen screen() {
        return new Screen("principal", canvas -> {
            Player player = canvas.viewer();
            UUID id = player.getUniqueId();
            canvas.button("meus-terrenos", click -> click.open(claims.own()),
                    unparsed("quantidade", String.valueOf(data.context().claims().ownedBy(id).size())),
                    unparsed("maximo", String.valueOf(data.context().claims().maxClaims(id))));
            if (player.hasPermission(Permissions.CLAIM_CREATE)) {
                canvas.button("criar-terreno", click -> click.runAndClose(null, "proteger"));
            }
            if (player.hasPermission(Permissions.CLAIM_MEMBER)) {
                canvas.button("gerenciar-membros", click -> claims.choose(click, ClaimRole.MODERATOR, people::members));
            }
            if (player.hasPermission(Permissions.CLAIM_PERMISSION)) {
                canvas.button("permissoes", click ->
                        claims.choose(click, ClaimRole.MODERATOR, claim -> people.rules(claim, null)));
            }
            if (player.hasPermission(Permissions.HOME) && active(HomesModule.ID)) {
                canvas.button("homes", click -> click.open(travel.homes()),
                        unparsed("quantidade", String.valueOf(data.homes().of(id).size())),
                        unparsed("maximo", String.valueOf(data.homes().limit(player))));
            }
            if (active(TeleportModule.ID)) {
                canvas.button("teleportes", click -> click.open(travel.teleports()));
            }
            if (player.hasPermission(Permissions.VISIT) && active(VisitBook.MODULE)) {
                canvas.button("visitacao", click -> click.open(social.central(ClaimDirectory.Query.ALL)));
                canvas.button("favoritos", click -> click.open(social.favorites()),
                        unparsed("quantidade", String.valueOf(data.visits().favorites(id).size())));
            }
            if (player.hasPermission(Permissions.RENTAL) && active(RentalService.MODULE)) {
                canvas.button("alugueis", click -> click.open(rentals.own()),
                        unparsed("quantidade", String.valueOf(data.rentals().of(id).size())));
            }
            if (EstateMenus.isOpenTo(data, player)) {
                canvas.button("imobiliaria", click -> click.open(estate.main(claims)),
                        unparsed("quantidade", String.valueOf(data.estate().listings().search(ListingService.Query.ALL).size())));
            }
            if (player.hasPermission(Permissions.CLAIM_LIST) && active(BlockBalance.MODULE)) {
                long total = data.context().claims().balance(id);
                long free = Math.max(0, total - data.context().claims().spentBlocks(id));
                canvas.button("saldo", click -> click.runAndClose(null, "terreno saldo"),
                        unparsed("livres", CommandSupport.number(free)),
                        unparsed("total", CommandSupport.number(total)));
            }
            if (player.hasPermission(Permissions.MAIL) && active(MailService.MODULE)) {
                canvas.button("correio", social::openMail);
            }
            if (player.hasPermission(Permissions.PROFILE)) {
                canvas.button("configuracoes", click -> click.open(social.preferences()));
                if (active(AchievementService.MODULE)) {
                    canvas.button("perfil", Look.head(id), social::openProfile,
                            component("titulo", data.reputation().title(data.reputation().cached(id))));
                }
            }
            if (player.hasPermission(Permissions.CLAIM_INVITE)) {
                int invites = data.invites().forPlayer(id).size();
                canvas.button("convites", Look.glowing(invites > 0), click -> click.open(social.invites()),
                        unparsed("quantidade", String.valueOf(invites)));
            }
            Claim here = data.context().claims().at(player.getLocation());
            if (here != null) {
                canvas.button("este-terreno", Look.text(here.description()), click -> {
                    if (data.context().access().isAtLeast(player, here, ClaimRole.MEMBER)) {
                        click.open(claims.manage(here.id()));
                    } else {
                        claims.openRatings(click, here);
                    }
                }, data.about(here));
            }
            canvas.button("ajuda", click -> click.runAndClose(null, "terreno ajuda"));
            if (AdminMenus.isOpenTo(player)) {
                canvas.button("administracao", click -> click.open(admin.main()));
            }
        });
    }

    private boolean active(String module) {
        return data.context().isActive(module);
    }
}
