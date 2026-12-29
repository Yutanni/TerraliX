package br.com.terralix;

import br.com.terralix.admin.BypassService;
import br.com.terralix.admin.ClaimAdministration;
import br.com.terralix.admin.importer.ClaimImporter;
import br.com.terralix.admin.inactivity.InactivityService;
import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.admin.log.BlockLog;
import br.com.terralix.admin.log.BlockLogModule;
import br.com.terralix.admin.rollback.RollbackService;
import br.com.terralix.claims.BalanceModule;
import br.com.terralix.claims.BlockBalance;
import br.com.terralix.claims.ClaimRepository;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.claims.ClaimsModule;
import br.com.terralix.claims.ProblemText;
import br.com.terralix.claims.flight.FlightService;
import br.com.terralix.claims.selection.ClaimHighlights;
import br.com.terralix.claims.selection.ProtectionTool;
import br.com.terralix.claims.selection.SelectionListener;
import br.com.terralix.claims.selection.SelectionService;
import br.com.terralix.claims.subdivision.SubdivisionRepository;
import br.com.terralix.claims.subdivision.SubdivisionService;
import br.com.terralix.commands.AccessCommands;
import br.com.terralix.commands.AdminCommands;
import br.com.terralix.commands.BackCommand;
import br.com.terralix.commands.BalanceCommands;
import br.com.terralix.commands.ChatCommands;
import br.com.terralix.commands.ClaimCommands;
import br.com.terralix.commands.CommandGroup;
import br.com.terralix.commands.CommandSupport;
import br.com.terralix.commands.DeliveryCommands;
import br.com.terralix.commands.EstateCommands;
import br.com.terralix.commands.EstateText;
import br.com.terralix.commands.FlagCommands;
import br.com.terralix.commands.Help;
import br.com.terralix.commands.HomeCommands;
import br.com.terralix.commands.ImportCommands;
import br.com.terralix.commands.InactivityCommands;
import br.com.terralix.commands.LandCommands;
import br.com.terralix.commands.LogCommands;
import br.com.terralix.commands.LogQuery;
import br.com.terralix.commands.MemberCommands;
import br.com.terralix.commands.OverviewCommands;
import br.com.terralix.commands.PermissionCommands;
import br.com.terralix.commands.PortalCommands;
import br.com.terralix.commands.ProfileCommands;
import br.com.terralix.commands.PromotionCommands;
import br.com.terralix.commands.RentalCommands;
import br.com.terralix.commands.RollbackCommands;
import br.com.terralix.commands.ShopCommands;
import br.com.terralix.commands.SubdivisionCommands;
import br.com.terralix.commands.TerrenoCommand;
import br.com.terralix.commands.TpaCommands;
import br.com.terralix.commands.TutorialCommands;
import br.com.terralix.commands.VaultCommands;
import br.com.terralix.commands.VisitCommands;
import br.com.terralix.commands.VisitingCommands;
import br.com.terralix.commands.WarpCommands;
import br.com.terralix.commands.language.CommandRegistration;
import br.com.terralix.config.CommandNames;
import br.com.terralix.config.ConfigException;
import br.com.terralix.config.ConsoleText;
import br.com.terralix.config.Language;
import br.com.terralix.config.MenuSettings;
import br.com.terralix.config.Messages;
import br.com.terralix.config.Settings;
import br.com.terralix.config.YamlFiles;
import br.com.terralix.core.Context;
import br.com.terralix.core.ModuleManager;
import br.com.terralix.core.ModuleState;
import br.com.terralix.core.SimpleModule;
import br.com.terralix.economy.EconomyGateway;
import br.com.terralix.economy.Payments;
import br.com.terralix.economy.Payouts;
import br.com.terralix.economy.ServerEconomy;
import br.com.terralix.economy.rental.ContainerAccess;
import br.com.terralix.economy.rental.PaperContainerAccess;
import br.com.terralix.economy.rental.RentalModule;
import br.com.terralix.economy.rental.RentalService;
import br.com.terralix.economy.vault.VaultService;
import br.com.terralix.gui.MainMenu;
import br.com.terralix.gui.MenuData;
import br.com.terralix.gui.MenuService;
import br.com.terralix.integration.BlockHistory;
import br.com.terralix.integration.CoreProtectSupport;
import br.com.terralix.integration.PlaceholderSupport;
import br.com.terralix.integration.map.ClaimMap;
import br.com.terralix.permissions.ClaimAccess;
import br.com.terralix.permissions.invite.InviteNotifier;
import br.com.terralix.permissions.invite.InviteRepository;
import br.com.terralix.permissions.invite.InviteService;
import br.com.terralix.permissions.invite.MembersModule;
import br.com.terralix.permissions.member.MemberRepository;
import br.com.terralix.permissions.member.MemberService;
import br.com.terralix.players.PlayerSettings;
import br.com.terralix.players.PlayersModule;
import br.com.terralix.protection.IntrusionAlerts;
import br.com.terralix.protection.LoginLock;
import br.com.terralix.protection.ProtectionModule;
import br.com.terralix.realestate.Estate;
import br.com.terralix.social.activity.Activities;
import br.com.terralix.social.chat.ClaimChat;
import br.com.terralix.social.mail.MailModule;
import br.com.terralix.social.mail.MailService;
import br.com.terralix.social.portal.PortalService;
import br.com.terralix.social.progress.AchievementService;
import br.com.terralix.social.progress.ReputationService;
import br.com.terralix.social.sign.SignService;
import br.com.terralix.social.visit.ClaimDirectory;
import br.com.terralix.social.visit.VisitBook;
import br.com.terralix.social.visit.VisitRulesService;
import br.com.terralix.social.visit.VisitTracker;
import br.com.terralix.social.visit.VisitTravel;
import br.com.terralix.social.visit.VisitsModule;
import br.com.terralix.storage.Database;
import br.com.terralix.storage.SqliteDialect;
import br.com.terralix.storage.StorageException;
import br.com.terralix.storage.backup.BackupModule;
import br.com.terralix.storage.backup.BackupService;
import br.com.terralix.teleport.CombatTracker;
import br.com.terralix.teleport.CooldownTracker;
import br.com.terralix.teleport.PaperWorldAccess;
import br.com.terralix.teleport.TeleportModule;
import br.com.terralix.teleport.TeleportService;
import br.com.terralix.teleport.WorldAccess;
import br.com.terralix.teleport.back.BackService;
import br.com.terralix.teleport.home.HomeRepository;
import br.com.terralix.teleport.home.HomeService;
import br.com.terralix.teleport.home.HomeTravel;
import br.com.terralix.teleport.home.HomesModule;
import br.com.terralix.teleport.tpa.TpaService;
import br.com.terralix.teleport.warp.WarpService;
import br.com.terralix.teleport.warp.WarpsModule;
import br.com.terralix.utils.PlayerNames;
import br.com.terralix.utils.Tasks;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.Nullable;

/**
 * Ponto de entrada: monta as peças e controla o ciclo de vida. Regras de jogo ficam nos módulos.
 *
 * <p>Não é {@code final} porque os testes (MockBukkit) criam uma subclasse dela.
 */
public class TerraliX extends JavaPlugin {

    private static final String LOCKED_MESSAGE =
            "O servidor está em manutenção: a proteção dos terrenos não iniciou. Avise a administração.";

    private final LoginLock loginLock = new LoginLock();

    private Settings settings;
    private Messages messages;
    private MenuSettings menuSettings;
    private Database database;
    private Payouts payouts;
    private RentalService rentals;
    private ModuleManager modules;
    private PlaceholderSupport placeholders;
    private String openDatabaseFile;
    private ConsoleText console = ConsoleText.UNTRANSLATED;
    private CommandNames commandNames = CommandNames.ORIGINAL;

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(loginLock, this);
        try {
            // Vem primeiro para que até um erro no resto do arquivo apareça no idioma certo.
            Language.use(YamlFiles.chosenLanguage(this));
            console = ConsoleText.load(this);
            console.install(getLogger());
            loadFiles();
            openDatabaseFile = settings.databaseFile();
            Path folder = getDataPath();
            Path backupFolder = folder.resolve("backups");
            database = Database.open(new SqliteDialect(folder.resolve(openDatabaseFile)), backupFolder, getLogger());
            start(new BackupService(database, backupFolder));
        } catch (ConfigException e) {
            getLogger().severe("TerraliX não foi iniciado. " + e.getMessage());
            startupFailed();
        } catch (StorageException e) {
            getLogger().log(Level.SEVERE, "TerraliX não foi iniciado. " + e.getMessage(), e);
            startupFailed();
        }
    }

    @Override
    public void onDisable() {
        if (modules != null) {
            placeholders.stop();
            modules.disableAll();
            payouts.stop();
            rentals.storage().stop();
        }
        if (database != null) {
            database.close();
        }
    }

    /**
     * Relê os arquivos e reinicia os módulos.
     *
     * @throws ConfigException se algum arquivo tiver erro; nesse caso nada muda
     */
    public void reload() throws ConfigException {
        loadFiles();
        restartModules();
    }

    /** Lê de novo do banco o que cada módulo guarda na memória. */
    private void restartModules() {
        placeholders.stop();
        modules.disableAll();
        enableModules();
    }

    /** Se a entrada de jogadores está bloqueada porque a proteção falhou. */
    public boolean isLoginLocked() {
        return loginLock.isLocked();
    }

    public Settings settings() {
        return settings;
    }

    public Messages messages() {
        return messages;
    }

    public Map<String, ModuleState> moduleStates() {
        return modules.states();
    }

    /** Os avisos do plugin no idioma do servidor. */
    public ConsoleText console() {
        return console;
    }

    /** Arquivo de banco em uso, que só muda quando o servidor reinicia. */
    public String openDatabaseFile() {
        return openDatabaseFile;
    }

    private void start(BackupService backups) throws ConfigException {
        Tasks tasks = new Tasks(this);
        AuditLog audit = new AuditLog(database, getLogger());
        BypassService bypass = new BypassService(audit);
        BlockBalance balances = new BlockBalance(database, () -> settings.balance(), tasks.main());
        ClaimService claims = new ClaimService(new ClaimRepository(database), balances, this::settings, this::worldName, tasks.main());
        ClaimAccess access = new ClaimAccess(bypass, this::settings);
        PlayerNames names = new PlayerNames(getServer());
        PlayerSettings playerSettings = new PlayerSettings(this, database, tasks.main());
        EconomyGateway economy = economy();
        Activities activities = new Activities();
        Context context = new Context(this, tasks, database, claims, access, names, playerSettings, economy, activities,
                audit, this::settings, this::messages, id -> modules.states().get(id) == ModuleState.ACTIVE);

        // Terrenos
        SelectionService selections = new SelectionService();
        ClaimHighlights highlights = new ClaimHighlights(this, tasks, this::settings);
        ProtectionTool tool = new ProtectionTool(this::settings, this::messages);
        ProblemText problems = new ProblemText(claims, this::settings, this::messages);
        Payments payments = new Payments(context);
        payouts = new Payouts(context);
        SubdivisionService subdivisions =
                new SubdivisionService(claims, new SubdivisionRepository(database), this::settings);
        SelectionListener selectionListener = new SelectionListener(selections, claims, highlights, tool, subdivisions,
                access, problems, payments, activities, this::settings, this::messages, getLogger());
        MemberService members = new MemberService(claims, new MemberRepository(database));
        InviteService invites = new InviteService(claims, new InviteRepository(database), this::settings, tasks.main());
        InviteNotifier inviteNotifier =
                new InviteNotifier(getServer(), invites, claims, names, tasks, this::messages);
        BlockLog blockLog = new BlockLog(context);

        // Teleporte
        CombatTracker combat = new CombatTracker(this::settings);
        WorldAccess worldAccess = worldAccess();
        TeleportService teleports = new TeleportService(new CooldownTracker(), combat, worldAccess, claims, access,
                economy, payments, tasks, this::settings, this::messages, getLogger());
        TpaService tpa = new TpaService(playerSettings, database, this::settings, getLogger());
        BackService back = new BackService(playerSettings, this::settings, getLogger());
        HomeService homes =
                new HomeService(this, new HomeRepository(database), this::settings, tasks.main(), activities);
        HomeTravel homeTravel = new HomeTravel(teleports, homes, getServer(), this::messages, getLogger());
        WarpService warps = new WarpService(database, tasks.main());

        // Convívio
        MailService mail = new MailService(context);
        rentals = new RentalService(context, payments, payouts, mail, containerAccess());
        VisitBook visitBook = new VisitBook(context);
        VisitTracker visitTracker = new VisitTracker(context, visitBook, teleports);
        VisitTravel visitTravel = new VisitTravel(context, teleports, worldAccess);
        ClaimDirectory directory = new ClaimDirectory(context, visitBook);
        AchievementService achievements = new AchievementService(context, mail);
        ReputationService reputation = new ReputationService(context);
        PortalService portals = new PortalService(context, visitTravel);
        Estate estate = new Estate(context, rentals, invites, payments, payouts, mail, visitTravel, teleports, highlights);
        CommandSupport support = new CommandSupport(context, rentals, console);
        EstateText estateText = new EstateText(support, context, estate, payments);
        ClaimAdministration administration = new ClaimAdministration(context, rentals, estate, invites, this::restartModules);
        FlightService flights = new FlightService(context, combat);
        TutorialCommands tutorial = new TutorialCommands(support, context);
        ClaimMap claimMap = new ClaimMap(context, estate, visitBook, payments);
        InactivityService inactivity = new InactivityService(context, rentals, mail, administration);
        RollbackService rollbacks = new RollbackService(context, worldAccess, blockHistory(context));
        ClaimChat claimChat = new ClaimChat(context);
        VaultService vaults = new VaultService(context, payments, payouts);
        ClaimImporter importer = new ClaimImporter(context, getDataPath().resolveSibling("GriefPreventionData"));
        MenuService menuService = new MenuService(context, support, () -> menuSettings);
        MainMenu mainMenu = new MainMenu(new MenuData(context, support, homes, warps, tpa, invites, rentals, payments,
                visitBook, directory, portals, mail, reputation, achievements, blockLog, new LogQuery(support), inactivity,
                estate, estateText, balances, flights, claimChat, vaults), menuService);
        placeholders = new PlaceholderSupport(context, reputation, homes);
        SignService signs =
                new SignService(context, rentals, payments, visitBook, visitTravel, directory, support);

        modules = new ModuleManager(getLogger(), List.of(
                new BackupModule(backups, this::settings, tasks, getLogger()),
                new ClaimsModule(this, claims, selections, highlights, selectionListener, bypass, tasks, getLogger()),
                new BalanceModule(context, balances),
                new ProtectionModule(this, claims, access, audit, this::settings, this::messages,
                        new IntrusionAlerts(context)),
                new MembersModule(this, invites, inviteNotifier, tasks, getLogger()),
                new PlayersModule(playerSettings),
                new TeleportModule(this, teleports, combat, tpa, back, tasks, this::messages),
                flights,
                new HomesModule(homes),
                new WarpsModule(warps),
                SimpleModule.toggle(Payments.MODULE, ClaimsModule.ID),
                new RentalModule(context, payments, mail, rentals),
                estate,
                new BlockLogModule(context, blockLog, rollbacks),
                new MailModule(context, mail),
                new VisitsModule(visitBook, visitTracker, visitTravel),
                achievements.module(),
                reputation.module(),
                portals.module(),
                signs.module(),
                inactivity.module(),
                menuService.module(),
                tutorial.module(),
                claimMap,
                claimChat,
                vaults,
                SimpleModule.toggle(PromotionCommands.ADVERTISING, VisitBook.MODULE)));

        PermissionCommands permissionCommands = new PermissionCommands(support, access, members, names);
        List<CommandGroup> groups = List.of(
                new ClaimCommands(support, claims, invites, selections, highlights, tool, bypass, names, this::settings,
                        this::messages),
                new LandCommands(support, claims, invites, highlights, problems, payments, activities, names, this::settings),
                new MemberCommands(support, claims, access, members, invites, inviteNotifier, names, activities,
                        this::settings),
                permissionCommands,
                new SubdivisionCommands(support, claims, subdivisions, selections, permissionCommands, names, this::settings),
                new ShopCommands(support, context, payments, balances),
                new BalanceCommands(support, context, balances),
                new FlagCommands(support, context, flights),
                new AccessCommands(support, context, rentals),
                new ChatCommands(support, claimChat),
                new VaultCommands(support, context, vaults, payments),
                new ImportCommands(support, context, importer, backups, this::restartModules),
                tutorial,
                new RentalCommands(support, context, rentals, payments),
                new EstateCommands(support, context, estate, payments, rentals, subdivisions, estateText),
                new LogCommands(support, blockLog, getServer()),
                new VisitCommands(support, context, visitBook, visitTravel, directory, reputation),
                new VisitingCommands(support, context, new VisitRulesService(context), visitBook, visitTracker),
                new PortalCommands(support, context, portals, directory),
                new OverviewCommands(support, context, visitBook, rentals, payments),
                new PromotionCommands(support, context, payments),
                new AdminCommands(support, context, administration, problems, blockLog, visitTravel, visitTracker,
                        reputation, mail),
                new DeliveryCommands(support, context, payouts, rentals.storage(), payments),
                new InactivityCommands(support, context, inactivity),
                new RollbackCommands(support, context, blockLog, rollbacks),
                new ProfileCommands(support, context, reputation, achievements, mail),
                new TpaCommands(support, tpa, teleports, playerSettings, names, this::settings),
                new BackCommand(support, back, teleports),
                new HomeCommands(support, homes, homeTravel, claims, access, names, this::settings),
                new WarpCommands(support, warps, teleports, economy));
        TerrenoCommand command = new TerrenoCommand(this, database, backups, tasks, new Help(support),
                mainMenu::open, groups);
        CommandRegistration commands = new CommandRegistration(this, () -> commandNodes(command, groups));
        commandNames = commands.names();
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> commands.register(event.registrar()));

        payouts.recover();
        rentals.storage().recover();
        enableModules();
    }

    /** O comando principal vem primeiro. */
    private static List<LiteralCommandNode<CommandSourceStack>> commandNodes(TerrenoCommand command, List<CommandGroup> groups) {
        return Stream.concat(Stream.of(command.build()),
                groups.stream().flatMap(group -> group.rootNodes().stream()).map(LiteralArgumentBuilder::build)).toList();
    }

    private void enableModules() {
        modules.enableAll(id -> id.equals(PlayersModule.ID) || settings.enabledModules().contains(id));
        placeholders.start();
        boolean failed = modules.states().get(ClaimsModule.ID) == ModuleState.FAILED
                || modules.states().get(ProtectionModule.ID) == ModuleState.FAILED;
        if (failed && settings.protection().lockLoginOnFailure()) {
            lockLogin();
        } else {
            loginLock.unlock();
        }
    }

    /** Sem uma configuração legível, vale a opção segura: ninguém entra. */
    private void startupFailed() {
        if (settings == null || settings.protection().lockLoginOnFailure()) {
            lockLogin();
        } else {
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    private void lockLogin() {
        loginLock.lock(messages == null ? Component.text(console.translate(LOCKED_MESSAGE)) : messages.get("protecao.entrada-bloqueada"));
        getLogger().severe("A proteção dos terrenos está parada, então ninguém pode entrar no servidor. "
                + "Corrija o erro acima e reinicie.");
    }

    /** Os testes trocam por uma versão que não precisa de um servidor de verdade. */
    protected ContainerAccess containerAccess() {
        return new PaperContainerAccess();
    }

    /** Trocado nos testes, como {@link #containerAccess()}. */
    protected WorldAccess worldAccess() {
        return new PaperWorldAccess();
    }

    /** Os testes trocam por uma lista. */
    protected BlockHistory blockHistory(Context context) {
        return new CoreProtectSupport(context);
    }

    /** Os testes trocam por uma economia na memória. */
    protected EconomyGateway economy() {
        return new ServerEconomy(getServer());
    }

    private @Nullable String worldName(UUID id) {
        World world = getServer().getWorld(id);
        return world == null ? null : world.getName();
    }

    private void loadFiles() throws ConfigException {
        Settings newSettings = Settings.from(YamlFiles.loadConfig(this));
        Language language = Language.current();
        Messages newMessages = new Messages(YamlFiles.load(this, language.file("messages.yml"), "versao-mensagens"),
                () -> commandNames);
        MenuSettings newMenus = MenuSettings.from(YamlFiles.load(this, language.file("menus.yml"), "versao-menus"));
        settings = newSettings;
        menuSettings = newMenus;
        messages = newMessages;
    }
}
