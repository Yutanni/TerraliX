package br.com.terralix.claims.selection;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimArea;
import br.com.terralix.claims.ClaimColor;
import br.com.terralix.claims.ClaimProblem;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.claims.ProblemText;
import br.com.terralix.claims.selection.ClaimHighlights.Outline;
import br.com.terralix.claims.selection.ClaimHighlights.Style;
import br.com.terralix.claims.selection.SelectionService.SubdivisionDraft;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.claims.subdivision.SubdivisionService;
import br.com.terralix.commands.Permissions;
import br.com.terralix.commands.SubdivisionCommands;
import br.com.terralix.config.Messages;
import br.com.terralix.config.Settings;
import br.com.terralix.economy.Payments;
import br.com.terralix.permissions.ClaimAccess;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.platform.Platform;
import br.com.terralix.social.activity.Activities;
import br.com.terralix.social.activity.Activity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.jspecify.annotations.Nullable;

/** Cria terrenos e subterrenos com dois cliques direitos da ferramenta: um em cada canto. */
public final class SelectionListener implements Listener {

    /**
     * Com o botão apertado, o jogo repete o clique a cada 4 ticks. Cliques mais próximos que isto
     * contam como um só, para ninguém criar um terreno sem querer ao mover a câmera.
     */
    private static final int REPEATED_CLICK_TICKS = 8;

    private final Map<UUID, Integer> lastClick = new HashMap<>();
    private final SelectionService selections;
    private final ClaimService claims;
    private final ClaimHighlights highlights;
    private final ProtectionTool tool;
    private final SubdivisionService subdivisions;
    private final ClaimAccess access;
    private final ProblemText problems;
    private final Payments payments;
    private final Activities activities;
    private final Supplier<Settings> settings;
    private final Supplier<Messages> messages;
    private final Logger logger;

    public SelectionListener(SelectionService selections, ClaimService claims, ClaimHighlights highlights,
                             ProtectionTool tool, SubdivisionService subdivisions, ClaimAccess access,
                             ProblemText problems, Payments payments, Activities activities,
                             Supplier<Settings> settings, Supplier<Messages> messages, Logger logger) {
        this.selections = selections;
        this.claims = claims;
        this.highlights = highlights;
        this.tool = tool;
        this.subdivisions = subdivisions;
        this.access = access;
        this.problems = problems;
        this.payments = payments;
        this.activities = activities;
        this.settings = settings;
        this.messages = messages;
        this.logger = logger;
    }

    /** Roda primeiro e cancela: o clique direito da ferramenta não usa o bloco. */
    @EventHandler(priority = EventPriority.LOWEST)
    void onClick(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        Block block = event.getClickedBlock();
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND || block == null
                || !tool.matches(player.getInventory().getItemInMainHand())
                || !player.hasPermission(Permissions.CLAIM_CREATE) && selections.subdivision(player.getUniqueId()) == null) {
            return;
        }
        event.setCancelled(true);

        int now = Platform.current().tick();
        Integer last = lastClick.put(player.getUniqueId(), now);
        if (last != null && now - last < REPEATED_CLICK_TICKS) {
            return;
        }
        SubdivisionDraft draft = selections.subdivision(player.getUniqueId());
        if (draft != null) {
            markSubdivision(player, block, draft);
            return;
        }
        Selection corner = selections.corner(player.getUniqueId());
        if (corner == null || !corner.world().equals(block.getWorld().getUID())) {
            markFirstCorner(player, block);
        } else {
            create(player, corner, corner.to(block));
        }
    }

    @EventHandler(ignoreCancelled = true)
    void onChangeItem(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        if (!tool.matches(player.getInventory().getItem(event.getNewSlot()))
                && selections.clearCorner(player.getUniqueId())) {
            highlights.clear(player.getUniqueId());
            messages.get().send(player, "selecao.cancelada");
        }
    }

    @EventHandler
    void onQuit(PlayerQuitEvent event) {
        UUID player = event.getPlayer().getUniqueId();
        lastClick.remove(player);
        selections.clear(player);
        highlights.clear(player);
    }

    private void markFirstCorner(Player player, Block block) {
        Claim existing = claims.at(block);
        if (existing != null) {
            messages.get().send(player, "selecao.ocupado", unparsed("terreno", existing.name()));
            highlights.show(player, outlines(player, List.of(existing)));
            return;
        }
        Selection corner = Selection.at(block);
        Optional<ClaimProblem> problem = claims.check(player.getUniqueId(), corner.world());
        if (problem.isPresent()) {
            messages.get().send(player, "terreno.criar.recusado",
                    component("motivo", problems.of(problem.get(), corner.area(), player.getUniqueId(), settings.get().level(1))));
            return;
        }
        selections.start(player.getUniqueId(), corner);
        messages.get().send(player, "selecao.primeiro-canto",
                unparsed("x", String.valueOf(block.getX())), unparsed("z", String.valueOf(block.getZ())));
        double perBlock = payments.price(settings.get().economy().createPerBlock());
        if (perBlock > 0) {
            messages.get().send(player, "selecao.preco", unparsed("preco", payments.format(perBlock)));
        }
        highlights.show(player, List.of(new Outline(corner.area(), Style.SELECTION)));
    }

    private void create(Player player, Selection corner, ClaimArea area) {
        UUID id = player.getUniqueId();
        Optional<ClaimProblem> problem = claims.check(id, area);
        if (problem.isPresent()) {
            refuse(player, corner, area, problem.get());
            return;
        }
        double price = payments.price(settings.get().economy().createPerBlock() * area.blocks());
        if (!payments.canPay(player, price)) {
            messages.get().send(player, "selecao.outro-canto");
            return;
        }
        String chosen = selections.chosenName(id);
        // O nome pode ter sido usado em outro terreno depois de escolhido.
        String name = chosen == null || claims.isNameTaken(id, chosen, null) ? claims.suggestName(id) : chosen;
        selections.clear(id);
        payments.pay(id, price, () -> claims.create(id, area, name)).handle((claim, error) -> {
            if (error != null) {
                failed(player, error);
                return null;
            }
            activities.record(Activity.CLAIM_CREATED, id);
            if (player.isOnline()) {
                payments.sendReceipt(player, price);
                messages.get().send(player, "terreno.criar.sucesso", unparsed("terreno", claim.name()),
                        unparsed("blocos", String.valueOf(claim.area().blocks())));
                highlights.show(player, outlines(player, List.of(claim)));
            }
            return null;
        }).exceptionally(error -> unanswered(player, error));
    }

    /** O primeiro canto continua marcado: basta clicar em outro lugar. */
    private void refuse(Player player, Selection corner, ClaimArea area, ClaimProblem problem) {
        messages.get().send(player, "terreno.criar.recusado", component("motivo",
                problems.of(problem, area, player.getUniqueId(), settings.get().level(1))));
        messages.get().send(player, "selecao.outro-canto");
        List<Outline> shown = new ArrayList<>();
        shown.add(new Outline(corner.area(), Style.SELECTION));
        if (problem == ClaimProblem.OVERLAPS) {
            shown.addAll(outlines(player, claims.overlapping(area)));
        }
        highlights.show(player, shown);
    }

    // Subterrenos

    private void markSubdivision(Player player, Block block, SubdivisionDraft draft) {
        UUID id = player.getUniqueId();
        Claim claim = claims.byId(draft.claim()).orElse(null);
        // O terreno ou o cargo podem ter mudado depois do comando.
        if (claim == null || !access.isAtLeast(player, claim, ClaimRole.ADMIN)) {
            selections.clear(id);
            messages.get().send(player, "selecao.cancelada");
            return;
        }
        if (!claim.equals(claims.at(block))) {
            messages.get().send(player, "sub.criar.fora", unparsed("terreno", claim.name()));
            return;
        }
        Selection corner = selections.corner(id);
        if (corner == null) {
            selections.start(id, Selection.at(block));
            messages.get().send(player, "sub.criar.primeiro-canto", unparsed("subterreno", draft.name()));
            highlights.show(player, List.of(new Outline(Selection.at(block).area(), Style.SELECTION)));
            return;
        }
        // O bloco clicado costuma ser o chão: a região é a do espaço logo acima dele.
        Subdivision.Box box = SubdivisionService.fit(claim, corner.to(block), block.getY() + 1);
        Optional<SubdivisionService.Problem> problem =
                subdivisions.check(claim, draft.name()).or(() -> subdivisions.checkBox(claim, box, null));
        if (problem.isPresent()) {
            selections.clearCorner(id);
            highlights.show(player, outlines(player, List.of(claim)));
            messages.get().send(player, SubdivisionCommands.problemKey(problem.get()),
                    unparsed("subterreno", draft.name()),
                    unparsed("maximo", Settings.Level.text(settings.get().limits(claim).maxSubdivisions())));
            return;
        }
        selections.clear(id);
        subdivisions.create(claim, draft.name(), box, id).handle((created, error) -> {
            if (error != null) {
                failed(player, error);
                return null;
            }
            activities.record(Activity.SUBDIVISION_CREATED, id);
            if (player.isOnline()) {
                messages.get().send(player, "sub.criar.sucesso", unparsed("subterreno", created.name()),
                        unparsed("blocos", String.valueOf(box.area(claim.area().world()).blocks())));
                claims.byId(claim.id()).ifPresent(c -> highlights.show(player, outlines(player, List.of(c))));
            }
            return null;
        }).exceptionally(error -> unanswered(player, error));
    }

    /** O terreno foi gravado, mas algo falhou ao mostrar isso. */
    private <T> @Nullable T unanswered(Player player, Throwable error) {
        logger.log(Level.SEVERE, "Falha ao responder a " + player.getName() + ".", error);
        return null;
    }

    private void failed(Player player, Throwable error) {
        highlights.clear(player.getUniqueId());
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        if (cause instanceof ClaimService.BusyException) {
            messages.get().send(player, "terreno.salvando");
        } else if (cause instanceof Payments.RefusedException) {
            messages.get().send(player, "dinheiro.recusado");
        } else {
            logger.log(Level.SEVERE, "Falha ao gravar um terreno de " + player.getName() + ".", error);
            messages.get().send(player, "erro-ao-gravar");
        }
    }

    /**
     * Destaques de terrenos, com cores diferentes para os do jogador, os que ele participa e os
     * dos outros. Quem participa também vê os subterrenos.
     */
    public static List<Outline> outlines(Player viewer, List<Claim> claims) {
        List<Outline> outlines = new ArrayList<>();
        for (Claim claim : claims) {
            ClaimRole role = claim.roleOf(viewer.getUniqueId());
            if (role != ClaimRole.VISITOR) {
                claim.subdivisions().forEach(s ->
                        outlines.add(new Outline(s.box().area(claim.area().world()), Style.SUBDIVISION)));
            }
            outlines.add(new Outline(claim.area(), switch (role) {
                case OWNER -> Style.OWN;
                case VISITOR -> Style.OTHER;
                default -> Style.MEMBER;
            }, ClaimColor.byId(claim.color()).orElse(null)));
        }
        return outlines;
    }
}
