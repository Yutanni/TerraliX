package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.admin.importer.ClaimImporter;
import br.com.terralix.admin.importer.ClaimImporter.Plan;
import br.com.terralix.admin.importer.ClaimImporter.Skip;
import br.com.terralix.admin.importer.ClaimImporter.Skipped;
import br.com.terralix.claims.ClaimsModule;
import br.com.terralix.core.Context;
import br.com.terralix.storage.backup.BackupService;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;

/** {@code /terreno admin importar}: mostra o que viria de outro plugin e só traz depois de confirmado. */
public final class ImportCommands implements CommandGroup {

    /** Quantos terrenos deixados de fora aparecem no chat, por motivo. */
    private static final int SHOWN = 5;

    private record Result(Plan plan, Path backup) {
    }

    private final Confirmations<Boolean> confirmations = new Confirmations<>(Duration.ofMinutes(2));
    private final CommandSupport support;
    private final Context context;
    private final ClaimImporter importer;
    private final BackupService backups;
    private final Runnable restart;
    /** Impede uma segunda importação enquanto a primeira grava. */
    private boolean running;

    /** @param restart relê os dados de todos os módulos */
    public ImportCommands(CommandSupport support, Context context, ClaimImporter importer, BackupService backups,
                          Runnable restart) {
        this.support = support;
        this.context = context;
        this.importer = importer;
        this.backups = backups;
        this.restart = restart;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> adminNodes() {
        return List.of(action("importar", Permissions.ADMIN_IMPORT, support.usage("/terreno admin importar griefprevention"))
                .then(action("griefprevention", Permissions.ADMIN_IMPORT, support.player(ClaimsModule.ID, this::preview))
                        .then(action("confirmar", Permissions.ADMIN_IMPORT, support.player(ClaimsModule.ID, this::run)))));
    }

    private void preview(Player player) {
        if (!importer.isPossible()) {
            support.send(player, "admin.importar.sem-arquivos");
            return;
        }
        support.send(player, "admin.importar.lendo");
        support.whenDone(player, importer.plan(), plan -> show(player, plan));
    }

    private void show(Player player, Plan plan) {
        if (plan.isEmpty()) {
            support.send(player, "admin.importar.nada");
        } else {
            support.send(player, "admin.importar.titulo");
            support.send(player, "admin.importar.terrenos", number("terrenos", plan.claims()),
                    number("subterrenos", plan.subdivisions()), number("pessoas", plan.members()));
            if (!plan.blocks().isEmpty()) {
                support.send(player, "admin.importar.blocos", number("jogadores", plan.blocks().size()),
                        number("blocos", plan.blocks().values().stream().mapToLong(Long::longValue).sum()));
            }
        }
        for (Skip reason : Skip.values()) {
            showSkipped(player, reason, plan.skipped().stream().filter(skipped -> skipped.reason() == reason).toList());
        }
        if (plan.groups() > 0) {
            support.send(player, "admin.importar.grupos", number("quantidade", plan.groups()));
        }
        if (!plan.unreadable().isEmpty()) {
            support.send(player, "admin.importar.ilegiveis", unparsed("arquivos", String.join(", ", plan.unreadable())));
        }
        if (!plan.isEmpty()) {
            confirmations.ask(player.getUniqueId(), true);
            support.send(player, "admin.importar.confirmar");
        }
    }

    private void showSkipped(Player player, Skip reason, List<Skipped> skipped) {
        if (skipped.isEmpty()) {
            return;
        }
        support.send(player, "admin.importar.fora", number("quantidade", skipped.size()),
                component("motivo", support.text("admin.importar.motivo." + switch (reason) {
                    case ADMIN -> "administracao";
                    case WORLD -> "mundo";
                    case OVERLAPS -> "ocupado";
                    case DONE -> "repetido";
                    case PARENT -> "sem-terreno";
                })));
        // O que já veio antes não pede nenhuma providência.
        if (reason == Skip.DONE) {
            return;
        }
        skipped.stream().limit(SHOWN).forEach(one -> support.send(player, "admin.importar.fora-lugar",
                unparsed("numero", String.valueOf(one.id())), unparsed("onde", one.where())));
        if (skipped.size() > SHOWN) {
            support.send(player, "admin.importar.fora-mais", number("quantidade", skipped.size() - SHOWN));
            skipped.forEach(one -> context.logger().info("Fora da importação (" + reason + "): #" + one.id() + " em " + one.where()));
        }
    }

    /** Monta o plano de novo, porque alguém pode ter criado um terreno desde a prévia. */
    private void run(Player player) {
        if (running || confirmations.take(player.getUniqueId()).isEmpty()) {
            support.send(player, "nada-a-confirmar");
            return;
        }
        running = true;
        support.send(player, "admin.importar.importando");
        CompletableFuture<Result> work = backups.create(context.settings().get().backup().keep())
                .thenComposeAsync(backup -> importer.plan().thenCompose(plan -> importer.run(plan, player.getUniqueId())
                        .thenApply(ignored -> new Result(plan, backup))), context.tasks().main());
        work.whenCompleteAsync((result, error) -> running = false, context.tasks().main());
        support.whenDone(player, work, result -> {
            restart.run();
            support.send(player, "admin.importar.pronto", number("terrenos", result.plan().claims()),
                    unparsed("arquivo", result.backup().getFileName().toString()));
            support.send(player, "admin.importar.tire-o-outro");
        });
    }

    private static TagResolver number(String key, long value) {
        return unparsed(key, CommandSupport.number(value));
    }
}
