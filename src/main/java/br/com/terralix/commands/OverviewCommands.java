package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.admin.log.LogKind;
import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimArea;
import br.com.terralix.config.Settings;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import br.com.terralix.economy.rental.RentalService;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.platform.Platform;
import br.com.terralix.social.visit.ClaimStats;
import br.com.terralix.social.visit.VisitBook;
import br.com.terralix.storage.Sql;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Ver de longe: o mapa de exploração no chat e os números de um terreno. */
public final class OverviewCommands implements CommandGroup {

    /** Cada quadrado do mapa, em blocos. */
    private static final int CELL = 8;
    private static final int COLUMNS = 16;
    private static final int ROWS = 6;

    private record Activity(long placed, long broken, double income) {
    }

    private final CommandSupport support;
    private final Context context;
    private final VisitBook visits;
    private final RentalService rentals;
    private final Payments payments;

    public OverviewCommands(CommandSupport support, Context context, VisitBook visits, RentalService rentals,
                            Payments payments) {
        this.support = support;
        this.context = context;
        this.visits = visits;
        this.rentals = rentals;
        this.payments = payments;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSender>> claimNodes() {
        return List.of(action("explorar", Permissions.CLAIM_MAP, support.player(this::explore)),
                action("estatisticas", Permissions.CLAIM_INFO, support.player(this::statistics)));
    }

    /** Norte para cima. Passar o mouse mostra o terreno, e clicar em um aberto leva até ele. */
    private void explore(Player player) {
        Location at = player.getLocation();
        int centerX = Math.floorDiv(at.getBlockX(), CELL);
        int centerZ = Math.floorDiv(at.getBlockZ(), CELL);
        support.send(player, "explorar.titulo", unparsed("blocos", String.valueOf(CELL)));
        for (int row = -ROWS; row <= ROWS; row++) {
            TextComponent.Builder line = Component.text();
            for (int column = -COLUMNS; column <= COLUMNS; column++) {
                line.append(cell(player, centerX + column, centerZ + row, row == 0 && column == 0));
            }
            Platform.current().send(player, support.messages().clickable(line.build()));
        }
        support.send(player, "explorar.legenda");
    }

    private Component cell(Player player, int cellX, int cellZ, boolean here) {
        ClaimArea square = new ClaimArea(player.getWorld().getUID(), cellX * CELL, cellZ * CELL,
                cellX * CELL + CELL - 1, cellZ * CELL + CELL - 1);
        List<Claim> found = context.claims().overlapping(square);
        if (found.isEmpty()) {
            return support.text(here ? "explorar.voce" : "explorar.livre");
        }
        Claim claim = found.getFirst();
        boolean open = context.access().mayArrive(player, claim, null);
        ClaimRole role = claim.roleOf(player.getUniqueId());
        Component cell = support.text(here ? "explorar.voce" : "explorar." + switch (role) {
            case OWNER -> "seu";
            case VISITOR -> open ? "aberto" : "fechado";
            default -> "membro";
        }).hoverEvent(support.text("explorar.detalhe", unparsed("terreno", claim.name()),
                unparsed("dono", support.name(claim.owner())), unparsed("onde", support.where(claim))));
        return open ? cell.clickEvent(ClickEvent.runCommand("/terreno visitar #" + claim.id())) : cell;
    }

    private void statistics(Player player) {
        support.claimHere(player, ClaimRole.MEMBER).ifPresent(claim -> support.whenDone(player,
                context.read(connection -> new Activity(count(connection, claim, LogKind.PLACE),
                        count(connection, claim, LogKind.BREAK), Sql.list(connection,
                        "SELECT COALESCE(SUM(CASE kind WHEN 'REFUND' THEN -amount WHEN 'DEPOSIT' THEN 0 "
                                + "WHEN 'DEPOSIT_RETURN' THEN 0 ELSE amount END), 0) FROM rental_payments "
                                + "WHERE claim_id = ?", row -> row.getDouble(1), claim.id()).getFirst())), activity -> {
                    Settings.Level limits = context.settings().get().limits(claim);
                    ClaimStats stats = visits.stats(claim);
                    long rented = claim.subdivisions().stream().filter(s -> rentals.rental(s).isPresent()).count();
                    support.send(player, "estatisticas.titulo", unparsed("terreno", claim.name()));
                    support.send(player, "estatisticas.espaco", unparsed("blocos", String.valueOf(claim.area().blocks())),
                            unparsed("maximo", Settings.Level.text(limits.maxArea())),
                            unparsed("dias", String.valueOf(Duration.between(claim.createdAt(), Instant.now()).toDays())));
                    support.send(player, "estatisticas.pessoas", unparsed("membros", String.valueOf(claim.members().size())),
                            unparsed("subterrenos", String.valueOf(claim.subdivisions().size())),
                            unparsed("alugados", String.valueOf(rented)));
                    support.send(player, "estatisticas.visitas", unparsed("visitas", String.valueOf(stats.visits())),
                            unparsed("visitantes", String.valueOf(stats.visitors())),
                            unparsed("favoritos", String.valueOf(stats.favorites())),
                            unparsed("nota", stats.ratings() == 0 ? "-" : CommandSupport.stars(stats.average())));
                    support.send(player, "estatisticas.atividade", unparsed("colocados", String.valueOf(activity.placed())),
                            unparsed("quebrados", String.valueOf(activity.broken())),
                            unparsed("aluguel", payments.format(activity.income())));
                }));
    }

    private static long count(Connection connection, Claim claim, LogKind kind) throws SQLException {
        return Sql.number(connection, "SELECT COUNT(*) FROM claim_logs WHERE claim_id = ? AND action = ?", claim.id(),
                kind.action());
    }
}
