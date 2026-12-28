package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.admin.BypassService;
import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimArea;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.claims.selection.ClaimHighlights;
import br.com.terralix.claims.selection.ProtectionTool;
import br.com.terralix.claims.selection.SelectionListener;
import br.com.terralix.claims.selection.SelectionService;
import br.com.terralix.config.Messages;
import br.com.terralix.config.Settings;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.permissions.invite.InviteService;
import br.com.terralix.utils.PlayerNames;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** O básico de um terreno: criar, ver, dar nome e excluir. */
public final class ClaimCommands implements CommandGroup {

    private static final int MAP_DISTANCE = 48;

    private final Confirmations<Long> deletions = new Confirmations<>(Duration.ofSeconds(30));
    private final CommandSupport support;
    private final ClaimService claims;
    private final InviteService invites;
    private final SelectionService selections;
    private final ClaimHighlights highlights;
    private final ProtectionTool tool;
    private final ClaimList list;
    private final BypassService bypass;
    private final PlayerNames names;
    private final Supplier<Settings> settings;

    public ClaimCommands(CommandSupport support, ClaimService claims, InviteService invites, SelectionService selections,
                         ClaimHighlights highlights, ProtectionTool tool, BypassService bypass, PlayerNames names,
                         Supplier<Settings> settings, Supplier<Messages> messages) {
        this.support = support;
        this.claims = claims;
        this.invites = invites;
        this.selections = selections;
        this.highlights = highlights;
        this.tool = tool;
        this.list = new ClaimList(claims, messages);
        this.bypass = bypass;
        this.names = names;
        this.settings = settings;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        return List.of(
                action("criar", Permissions.CLAIM_CREATE, support.player(p -> support.send(p, "terreno.criar.como")))
                        .then(support.freeText("nome", this::chooseName)),
                action("cancelar", Permissions.CLAIM_CREATE, support.player(this::cancelSelection)),
                action("deletar", Permissions.CLAIM_DELETE, support.player(this::askToDelete))
                        .then(action("confirmar", Permissions.CLAIM_DELETE, support.player(this::delete))),
                action("info", Permissions.CLAIM_INFO, support.player(this::info)),
                list.node(support::player),
                action("mapa", Permissions.CLAIM_MAP, support.player(this::map)),
                action("nome", Permissions.CLAIM_EDIT, support.usage("/terreno nome <nome>")).then(support.freeText("nome", this::rename)),
                action("descricao", Permissions.CLAIM_EDIT, support.player(p -> describe(p, "")))
                        .then(support.freeText("texto", this::describe)));
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> adminNodes() {
        return List.of(action("bypass", Permissions.ADMIN_BYPASS, support.player(this::toggleBypass)));
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> rootNodes() {
        return List.of(action("proteger", Permissions.CLAIM_CREATE, support.player(this::giveTool)));
    }

    // Comandos

    private void giveTool(Player player) {
        ProtectionTool.Delivery delivery = tool.giveTo(player);
        support.send(player, "ferramenta." + switch (delivery) {
            case GIVEN -> "entregue";
            case ALREADY_HAS -> "ja-tem";
            case INVENTORY_FULL -> "sem-espaco";
            case TOO_SOON -> "aguarde";
        });
        if (delivery == ProtectionTool.Delivery.GIVEN || delivery == ProtectionTool.Delivery.ALREADY_HAS) {
            support.send(player, "terreno.criar.como");
        }
    }

    /** O nome fica guardado até o jogador marcar os dois cantos. */
    private void chooseName(Player player, String name) {
        if (checkName(player, player.getUniqueId(), name, null)) {
            selections.chooseName(player.getUniqueId(), name);
            support.send(player, "terreno.criar.nome-escolhido", unparsed("terreno", name));
            support.send(player, "terreno.criar.como");
        }
    }

    private void cancelSelection(Player player) {
        highlights.clear(player.getUniqueId());
        support.send(player, selections.clear(player.getUniqueId()) ? "selecao.cancelada" : "selecao.nenhuma");
    }

    private void askToDelete(Player player) {
        support.claimHere(player, ClaimRole.OWNER).filter(claim -> support.isUnbound(player, claim)).ifPresent(claim -> {
            deletions.ask(player.getUniqueId(), claim.id());
            support.ask(player, "terreno.deletar.confirmar", unparsed("terreno", claim.name()));
        });
    }

    private void delete(Player player) {
        Optional<Claim> claim = deletions.take(player.getUniqueId()).flatMap(claims::byId)
                .filter(c -> support.isAtLeast(player, c, ClaimRole.OWNER));
        if (claim.isEmpty()) {
            support.send(player, "terreno.deletar.nada-a-confirmar");
            return;
        }
        if (!support.isUnbound(player, claim.get())) {
            return;
        }
        support.whenDone(player, claims.delete(claim.get(), player.getUniqueId()), ignored -> {
            invites.forget(claim.get().id());
            support.send(player, "terreno.deletar.sucesso", unparsed("terreno", claim.get().name()));
        });
    }

    private void info(Player player) {
        support.claimHere(player).ifPresent(claim -> info(player, claim));
    }

    private void info(Player player, Claim claim) {
        Settings.Level level = settings.get().limits(claim);
        ClaimArea area = claim.area();
        support.send(player, "terreno.info.titulo", unparsed("terreno", claim.name()),
                unparsed("id", String.valueOf(claim.id())));
        if (!claim.description().isEmpty()) {
            support.send(player, "terreno.info.descricao", unparsed("descricao", claim.description()));
        }
        support.send(player, "terreno.info.dono", unparsed("dono", names.of(claim.owner())));
        support.send(player, "terreno.info.nivel", unparsed("nivel", level.name()), unparsed("area", Settings.Level.text(level.maxArea())));
        support.send(player, "terreno.info.area",
                unparsed("largura", String.valueOf(area.width())), unparsed("comprimento", String.valueOf(area.length())),
                unparsed("blocos", String.valueOf(area.blocks())),
                unparsed("x1", String.valueOf(area.minX())), unparsed("z1", String.valueOf(area.minZ())),
                unparsed("x2", String.valueOf(area.maxX())), unparsed("z2", String.valueOf(area.maxZ())));
        support.send(player, "terreno.info.pessoas", unparsed("membros", String.valueOf(claim.members().size())),
                unparsed("maximo-membros", Settings.Level.text(level.maxMembers())),
                unparsed("subterrenos", String.valueOf(claim.subdivisions().size())),
                unparsed("maximo-subterrenos", Settings.Level.text(level.maxSubdivisions())));
        support.send(player, "terreno.info.seu-cargo",
                component("cargo", support.roleName(claim.roleOf(player.getUniqueId()))));
        support.send(player, "terreno.info.criado",
                unparsed("data", CommandSupport.date(claim.createdAt())));
    }

    private void map(Player player) {
        List<Claim> nearby = claims.near(player.getLocation(), MAP_DISTANCE);
        if (nearby.isEmpty()) {
            support.send(player, "terreno.mapa.vazio", unparsed("distancia", String.valueOf(MAP_DISTANCE)));
            return;
        }
        highlights.show(player, SelectionListener.outlines(player, nearby));
        support.send(player, "terreno.mapa.mostrando", unparsed("quantidade", String.valueOf(nearby.size())));
    }

    private void rename(Player player, String name) {
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim -> {
            if (checkName(player, claim.owner(), name, claim)) {
                support.whenDone(player, claims.rename(claim, name, player.getUniqueId()), ignored ->
                        support.send(player, "terreno.nome.sucesso", unparsed("terreno", name)));
            }
        });
    }

    private void describe(Player player, String description) {
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim -> {
            if (description.length() > ClaimService.MAX_DESCRIPTION_LENGTH) {
                support.send(player, "terreno.descricao.longa",
                        unparsed("maximo", String.valueOf(ClaimService.MAX_DESCRIPTION_LENGTH)));
                return;
            }
            support.whenDone(player, claims.describe(claim, description, player.getUniqueId()), ignored -> support.send(player,
                    description.isEmpty() ? "terreno.descricao.removida" : "terreno.descricao.sucesso"));
        });
    }

    private void toggleBypass(Player player) {
        support.send(player, bypass.toggle(player) ? "admin.bypass.ligado" : "admin.bypass.desligado");
    }

    private boolean checkName(Player player, UUID owner, String name, @Nullable Claim except) {
        if (!ClaimService.isValidName(name)) {
            support.send(player, "terreno.nome.invalido");
            return false;
        }
        if (claims.isNameTaken(owner, name, except)) {
            support.send(player, "terreno.nome.repetido", unparsed("terreno", name));
            return false;
        }
        return true;
    }
}
