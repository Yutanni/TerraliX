package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static io.papermc.paper.command.brigadier.Commands.literal;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.TerraliX;
import br.com.terralix.config.ConfigException;
import br.com.terralix.config.Language;
import br.com.terralix.config.Messages;
import br.com.terralix.core.ModuleState;
import br.com.terralix.storage.Database;
import br.com.terralix.storage.backup.BackupService;
import br.com.terralix.utils.Tasks;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.logging.Level;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Raiz do comando {@code /terreno}, que junta os comandos de todos os grupos. */
public final class TerrenoCommand {

    private final TerraliX plugin;
    private final Database database;
    private final BackupService backups;
    private final Tasks tasks;
    private final Help help;
    private final Predicate<Player> menu;
    private final List<CommandGroup> groups;

    /** @param menu abre o menu principal; falso se os menus estão desligados */
    public TerrenoCommand(TerraliX plugin, Database database, BackupService backups, Tasks tasks, Help help, Predicate<Player> menu,
                          List<CommandGroup> groups) {
        this.plugin = plugin;
        this.database = database;
        this.backups = backups;
        this.tasks = tasks;
        this.help = help;
        this.menu = menu;
        this.groups = groups;
    }

    public LiteralCommandNode<CommandSourceStack> build() {
        List<LiteralArgumentBuilder<CommandSourceStack>> adminNodes = new ArrayList<>(List.of(
                action("status", Permissions.ADMIN_STATUS, this::status),
                action("reload", Permissions.ADMIN_RELOAD, this::reload),
                action("backup", Permissions.ADMIN_BACKUP, this::backup)));
        groups.forEach(group -> adminNodes.addAll(group.adminNodes()));
        // Aparece para quem pode usar pelo menos uma parte.
        LiteralArgumentBuilder<CommandSourceStack> admin = literal("admin").requires(source ->
                adminNodes.stream().anyMatch(node -> node.getRequirement().test(source)));
        adminNodes.forEach(admin::then);

        LiteralArgumentBuilder<CommandSourceStack> root = action("terreno", Permissions.TERRENO, this::open)
                .then(action("ajuda", Permissions.TERRENO, sender -> help.send(sender, 1))
                        .then(argument("pagina", integer(1)).executes(context -> {
                            help.send(context.getSource().getSender(), getInteger(context, "pagina"));
                            return Command.SINGLE_SUCCESS;
                        })))
                .then(admin);
        groups.forEach(group -> group.claimNodes().forEach(root::then));
        return root.build();
    }

    /** O menu principal ou, sem ele, a lista de comandos. */
    private void open(CommandSender sender) {
        if (!(sender instanceof Player player) || !menu.test(player)) {
            help.send(sender, 1);
        }
    }

    private void reload(CommandSender sender) {
        String openFile = plugin.openDatabaseFile();
        try {
            plugin.reload();
        } catch (ConfigException e) {
            plugin.messages().send(sender, "admin.reload.erro", unparsed("motivo", plugin.console().translate(e.getMessage())));
            return;
        }
        plugin.messages().send(sender, "admin.reload.sucesso");
        if (plugin.isLoginLocked()) {
            plugin.messages().send(sender, "admin.reload.protecao-parada");
        }
        if (plugin.settings().language() != Language.current()) {
            plugin.messages().send(sender, "admin.reload.idioma-no-reinicio");
        }
        String configuredFile = plugin.settings().databaseFile();
        if (!configuredFile.equals(openFile)) {
            plugin.messages().send(sender, "admin.reload.reinicio-necessario",
                    unparsed("antigo", openFile), unparsed("novo", configuredFile));
        }
    }

    private void backup(CommandSender sender) {
        plugin.messages().send(sender, "admin.backup.iniciado");
        backups.create(plugin.settings().backup().keep()).whenCompleteAsync((file, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.SEVERE, "O backup pedido por " + sender.getName() + " falhou.", error);
                plugin.messages().send(sender, "admin.backup.erro");
            } else {
                plugin.messages().send(sender, "admin.backup.sucesso",
                        unparsed("arquivo", file.getFileName().toString()));
            }
        }, tasks.main());
    }

    private void status(CommandSender sender) {
        database.sizeInBytes().whenCompleteAsync((bytes, error) -> {
            Messages messages = plugin.messages();
            messages.send(sender, "admin.status.titulo", unparsed("versao", plugin.getPluginMeta().getVersion()));
            if (error != null) {
                plugin.getLogger().log(Level.SEVERE, "O banco de dados não respondeu.", error);
                messages.send(sender, "admin.status.banco-erro");
            } else {
                messages.send(sender, "admin.status.banco",
                        unparsed("esquema", String.valueOf(database.schemaVersion())),
                        unparsed("tamanho", String.valueOf(bytes / 1024)));
            }
            plugin.moduleStates().forEach((id, state) -> messages.send(sender, "admin.status.modulo",
                    unparsed("modulo", id), component("estado", messages.get(stateKey(state)))));
        }, tasks.main());
    }

    private static String stateKey(ModuleState state) {
        return "admin.estado." + switch (state) {
            case ACTIVE -> "ativo";
            case DISABLED_BY_CONFIG -> "desativado";
            case FAILED -> "falhou";
            case MISSING_DEPENDENCY -> "dependencia";
        };
    }
}
