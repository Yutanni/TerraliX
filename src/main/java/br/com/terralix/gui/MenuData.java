package br.com.terralix.gui;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.admin.inactivity.InactivityService;
import br.com.terralix.admin.log.BlockLog;
import br.com.terralix.claims.BlockBalance;
import br.com.terralix.claims.Claim;
import br.com.terralix.claims.VisitRules.Category;
import br.com.terralix.claims.flight.FlightService;
import br.com.terralix.commands.CommandSupport;
import br.com.terralix.commands.EstateText;
import br.com.terralix.commands.LogQuery;
import br.com.terralix.config.Settings;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import br.com.terralix.economy.rental.RentalService;
import br.com.terralix.economy.vault.VaultService;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.permissions.invite.InviteService;
import br.com.terralix.realestate.Estate;
import br.com.terralix.social.chat.ClaimChat;
import br.com.terralix.social.mail.MailService;
import br.com.terralix.social.portal.PortalService;
import br.com.terralix.social.progress.AchievementService;
import br.com.terralix.social.progress.ReputationService;
import br.com.terralix.social.visit.ClaimDirectory;
import br.com.terralix.social.visit.ClaimStats;
import br.com.terralix.social.visit.VisitBook;
import br.com.terralix.teleport.home.HomeService;
import br.com.terralix.teleport.tpa.TpaService;
import br.com.terralix.teleport.warp.WarpService;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** De onde os menus leem o que mostram. Mudar é sempre com um comando, que já verifica tudo. */
public record MenuData(Context context, CommandSupport support, HomeService homes, WarpService warps, TpaService tpa,
                       InviteService invites, RentalService rentals, Payments payments, VisitBook visits,
                       ClaimDirectory directory, PortalService portals, MailService mail, ReputationService reputation,
                       AchievementService achievements, BlockLog log, LogQuery query, InactivityService inactivity,
                       Estate estate, EstateText estateText, BlockBalance balances,
                       FlightService flights, ClaimChat chat, VaultService vaults) {

    Optional<Claim> claim(long id) {
        return context.claims().byId(id);
    }

    String name(UUID player) {
        return context.names().of(player);
    }

    /** Um texto do messages.yml. */
    Component text(String key, TagResolver... placeholders) {
        return context.messages().get().get(key, placeholders);
    }

    Component role(ClaimRole role) {
        return text("cargo." + role.id());
    }

    boolean may(Player player, Claim claim, ClaimRole role, String permission) {
        return player.hasPermission(permission) && context.access().isAtLeast(player, claim, role);
    }

    Settings settings() {
        return context.settings().get();
    }

    /** O que aparece sobre um terreno em qualquer lista. */
    TagResolver about(Claim claim) {
        ClaimStats stats = visits.stats(claim);
        Settings.Level limits = settings().limits(claim);
        return TagResolver.resolver(unparsed("id", String.valueOf(claim.id())), unparsed("terreno", claim.name()),
                unparsed("dono", name(claim.owner())), unparsed("onde", support.where(claim)),
                unparsed("blocos", String.valueOf(claim.area().blocks())),
                unparsed("largura", String.valueOf(claim.area().width())),
                unparsed("comprimento", String.valueOf(claim.area().length())),
                unparsed("area-maxima", Settings.Level.text(limits.maxArea())),
                unparsed("membros", String.valueOf(claim.members().size())),
                unparsed("membros-maximo", Settings.Level.text(limits.maxMembers())),
                unparsed("subterrenos", String.valueOf(claim.subdivisions().size())),
                unparsed("subterrenos-maximo", Settings.Level.text(limits.maxSubdivisions())),
                unparsed("nivel", limits.name()), unparsed("criado", CommandSupport.date(claim.createdAt())),
                unparsed("visitas", String.valueOf(stats.visits())), unparsed("visitantes", String.valueOf(stats.visitors())),
                unparsed("favoritos", String.valueOf(stats.favorites())),
                unparsed("nota", stats.ratings() == 0 ? "-" : CommandSupport.stars(stats.average())),
                unparsed("avaliacoes", String.valueOf(stats.ratings())),
                component("acesso", text("acesso.nome." + claim.visiting().mode().id())),
                component("categoria", category(claim.visiting().category())));
    }

    Component category(@Nullable Category category) {
        return category == null ? Component.text("-") : text("categoria." + category.id());
    }

    /** O valor seguinte de uma opção, voltando ao começo depois do último. */
    static <T extends Enum<T>> @Nullable T next(T[] values, @Nullable T current) {
        int next = current == null ? 0 : current.ordinal() + 1;
        return next < values.length ? values[next] : null;
    }
}
