package br.com.terralix.config;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.Extras;
import br.com.terralix.claims.Perk;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.utils.Materials;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.bukkit.Material;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.inventory.ItemStack;

/**
 * Conteúdo do config.yml, já validado. É imutável: um reload cria outro objeto, então quem
 * lê nunca vê metade de uma configuração e metade de outra.
 */
public record Settings(Language language, Set<String> enabledModules, String databaseFile, Backup backup, Claims claims,
                       List<Level> levels, Map<ClaimRole, Set<ClaimAction>> roleDefaults, Invites invites,
                       Highlight highlight, Protection protection, FlagSettings flags,
                       BalanceSettings balance, FlightSettings flight, MapSettings map, TeleportSettings teleport, EconomySettings economy,
                       RentalSettings rental, EstateSettings estate, LogSettings logs, SocialSettings social, InactivitySettings inactivity,
                       Integrations integrations) {

    /** Formato de config.yml que esta versão do plugin entende. */
    static final int CONFIG_VERSION = 11;

    private static final Pattern FILE_NAME = Pattern.compile("[A-Za-z0-9_-][A-Za-z0-9._-]*\\.db");

    public record Backup(Duration interval, int keep) {
    }

    /**
     * @param allowedWorlds nomes dos mundos em que se pode criar terrenos; vazio libera todos
     */
    public record Claims(Material tool, Set<String> allowedWorlds, int minSide, int maxClaims,
                         Duration keepAbandoned) {

        public Claims {
            allowedWorlds = Set.copyOf(allowedWorlds);
        }

        public boolean allowsWorld(String world) {
            return allowedWorlds.isEmpty() || allowedWorlds.contains(world);
        }
    }

    /**
     * O que um nível de terreno permite e o que ele exige. Um máximo pode ser {@link #UNLIMITED}.
     *
     * @param experience níveis de experiência que o proprietário paga para chegar a este nível
     * @param age        tempo mínimo desde a criação do terreno
     * @param price      dinheiro que o proprietário paga, se houver economia
     * @param perks      inclui os recursos dos níveis anteriores
     */
    public record Level(String name, int maxArea, int maxMembers, int maxSubdivisions, int experience, Duration age,
                        double price, Set<Perk> perks) {

        public Level {
            perks = Set.copyOf(perks);
        }

        public static final int UNLIMITED = Integer.MAX_VALUE;

        public boolean allowsArea(long blocks) {
            return maxArea == UNLIMITED || blocks <= maxArea;
        }

        /** Um máximo como aparece para os jogadores. */
        public static String text(int maximum) {
            return maximum == UNLIMITED ? "∞" : String.valueOf(maximum);
        }

        /** Este nível sem nenhum limite menor que os do anterior: subir nunca tira espaço. */
        Level atLeast(Level previous) {
            Set<Perk> all = EnumSet.noneOf(Perk.class);
            all.addAll(previous.perks);
            all.addAll(perks);
            return new Level(name, Math.max(maxArea, previous.maxArea), Math.max(maxMembers, previous.maxMembers),
                    Math.max(maxSubdivisions, previous.maxSubdivisions), experience, age, price, all);
        }

        private Level plus(Extras extras) {
            return new Level(name, plus(maxArea, extras.area()), plus(maxMembers, extras.members()),
                    plus(maxSubdivisions, extras.subdivisions()), experience, age, price, perks);
        }

        private static int plus(int maximum, int extra) {
            return maximum == UNLIMITED ? UNLIMITED : (int) Math.min(UNLIMITED - 1L, (long) maximum + extra);
        }
    }

    /** @param maxPending convites em aberto que cada terreno pode ter */
    public record Invites(Duration expiration, int maxPending) {
    }

    /** @param range distância, em blocos, até onde os limites aparecem */
    public record Highlight(Duration duration, int range) {
    }

    public record Protection(boolean lockLoginOnFailure, boolean explosions, boolean fire, boolean liquids,
                             boolean pistons, boolean hoppers, boolean dispensers, boolean mobs) {
    }

    /** Outros plugins que o TerraliX usa quando estão no servidor. */
    public record Integrations(boolean placeholderApi, boolean coreProtect, boolean squaremap, boolean blueMap) {
    }

    public Settings {
        enabledModules = Set.copyOf(enabledModules);
        levels = List.copyOf(levels);
        roleDefaults = Map.copyOf(roleDefaults);
    }

    /** O nível {@code number}, ou o maior que existir se a configuração tiver menos níveis. */
    public Level level(int number) {
        return levels.get(Math.clamp(number, 1, levels.size()) - 1);
    }

    /** O nível de um terreno com o que foi comprado para ele somado aos limites. */
    public Level limits(Claim claim) {
        return level(claim.level()).plus(claim.extras());
    }

    /** @throws ConfigException com todos os problemas encontrados, e não só o primeiro */
    public static Settings from(FileConfiguration yaml) throws ConfigException {
        YamlReader read = new YamlReader(yaml);
        List<String> problems = read.problems();

        int version = read.integer("versao-config", 1, Integer.MAX_VALUE);
        if (version > CONFIG_VERSION) {
            problems.add("config.yml é de uma versão mais nova do TerraliX (formato " + version + ")");
        }
        Language language = Language.byId(yaml.getString("idioma")).orElse(null);
        if (language == null) {
            problems.add("idioma deve ser pt ou en");
        }

        Set<String> modules = new HashSet<>();
        for (String id : moduleIds(yaml)) {
            String path = "modulos." + id;
            if (!yaml.isBoolean(path)) {
                problems.add(path + " deve ser true ou false");
            } else if (yaml.getBoolean(path)) {
                modules.add(id);
            }
        }

        String file = yaml.getString("banco-de-dados.arquivo");
        if (file == null || !FILE_NAME.matcher(file).matches()) {
            problems.add("banco-de-dados.arquivo deve ser um nome simples terminado em .db, sem pastas");
        }

        int hours = read.integer("backup.intervalo-horas", 1, 168);
        int keep = read.integer("backup.manter", 1, 500);

        String toolName = yaml.getString("terrenos.ferramenta");
        ItemStack toolItem = Materials.item(toolName);
        Material tool = toolItem == null ? null : toolItem.getType();
        if (tool == null || Materials.isAir(tool)) {
            problems.add("terrenos.ferramenta deve ser um item do jogo, como GOLDEN_SHOVEL");
        }
        Claims claims = new Claims(tool, Set.copyOf(yaml.getStringList("terrenos.mundos-permitidos")),
                read.integer("terrenos.limites.lado-minimo", 1, 1_000),
                read.integer("terrenos.limites.quantidade", 0, 10_000),
                Duration.ofDays(read.integer("terrenos.guardar-abandonados-dias", 1, 3_650)));

        List<Level> levels = levels(yaml, problems);
        Map<ClaimRole, Set<ClaimAction>> roles = roles(yaml, problems);
        Invites invites = new Invites(
                Duration.ofHours(read.integer("convites.expiram-em-horas", 1, 720)),
                read.integer("convites.pendentes-por-terreno", 1, 100));

        Highlight highlight = new Highlight(
                Duration.ofSeconds(read.integer("destaque.duracao-segundos", 0, 300)),
                read.integer("destaque.alcance", 8, 96));

        Protection protection = new Protection(
                read.bool("protecao.bloquear-entrada-se-falhar"),
                read.bool("protecao.explosoes"),
                read.bool("protecao.fogo"),
                read.bool("protecao.liquidos"),
                read.bool("protecao.pistoes"),
                read.bool("protecao.funis"),
                read.bool("protecao.dispensers"),
                read.bool("protecao.criaturas"));

        FlagSettings flags = FlagSettings.from(read, protection);
        BalanceSettings balance = BalanceSettings.from(read);
        FlightSettings flight = FlightSettings.from(read);
        MapSettings map = MapSettings.from(read);
        TeleportSettings teleport = TeleportSettings.from(read);
        EconomySettings economy = EconomySettings.from(read);
        RentalSettings rental = RentalSettings.from(read);
        EstateSettings estate = EstateSettings.from(read);
        LogSettings logs = LogSettings.from(read);
        SocialSettings social = SocialSettings.from(read);
        InactivitySettings inactivity = InactivitySettings.from(read);
        Integrations integrations = new Integrations(read.bool("integracoes.placeholderapi"),
                read.bool("integracoes.coreprotect"), read.bool("integracoes.squaremap"),
                read.bool("integracoes.bluemap"));

        if (!problems.isEmpty()) {
            throw new ConfigException(String.join("; ", problems));
        }
        return new Settings(language, modules, file, new Backup(Duration.ofHours(hours), keep), claims, levels, roles, invites,
                highlight, protection, flags, balance, flight, map, teleport, economy, rental, estate, logs, social, inactivity, integrations);
    }

    /** Os níveis vão de 1 em diante. Um arquivo que os define não herda os níveis do original. */
    private static List<Level> levels(FileConfiguration yaml, List<String> problems) {
        Configuration source = yaml.isSet("niveis") || yaml.getDefaults() == null ? yaml : yaml.getDefaults();
        ConfigurationSection section = source.getConfigurationSection("niveis");
        int count = section == null ? 0 : section.getKeys(false).size();
        YamlReader read = new YamlReader(source, problems);
        List<Level> levels = new ArrayList<>();
        for (int number = 1; number <= count; number++) {
            String path = "niveis." + number;
            if (!source.isConfigurationSection(path)) {
                problems.add("niveis deve ser numerado de 1 em diante, sem pular nenhum");
                return levels;
            }
            String name = source.getString(path + ".nome");
            if (name == null || name.isBlank()) {
                problems.add(path + ".nome não pode ficar vazio");
            }
            Level previous = levels.isEmpty() ? null : levels.getLast();
            Level level = new Level(name,
                    read.maximum(path + ".area", 1, 1_000_000),
                    read.maximum(path + ".membros", 0, 1_000),
                    read.maximum(path + ".subterrenos", 0, 1_000),
                    read.integer(path + ".experiencia", 0, 10_000),
                    Duration.ofDays(read.integer(path + ".dias", 0, 3_650)),
                    source.contains(path + ".dinheiro") ? read.money(path + ".dinheiro") : 0, perks(source, path, problems));
            levels.add(previous == null ? level : level.atLeast(previous));
        }
        if (levels.isEmpty()) {
            problems.add("niveis precisa ter pelo menos o nível 1");
        }
        return levels;
    }

    private static Set<Perk> perks(Configuration source, String path, List<String> problems) {
        Set<Perk> perks = EnumSet.noneOf(Perk.class);
        for (String id : source.getStringList(path + ".recursos")) {
            Perk.byId(id).ifPresentOrElse(perks::add,
                    () -> problems.add(path + ".recursos tem um recurso desconhecido: " + id));
        }
        return perks;
    }

    private static Map<ClaimRole, Set<ClaimAction>> roles(FileConfiguration yaml, List<String> problems) {
        Map<ClaimRole, Set<ClaimAction>> roles = new EnumMap<>(ClaimRole.class);
        for (ClaimRole role : ClaimRole.CONFIGURABLE) {
            String path = "cargos." + role.id();
            if (!yaml.isList(path)) {
                problems.add(path + " deve ser uma lista, como [portas, redstone]");
            }
            Set<ClaimAction> actions = EnumSet.noneOf(ClaimAction.class);
            for (String id : yaml.getStringList(path)) {
                ClaimAction.byId(id).ifPresentOrElse(actions::add,
                        () -> problems.add(path + " tem uma permissão desconhecida: " + id));
            }
            roles.put(role, Set.copyOf(actions));
        }
        return roles;
    }

    /** Inclui os módulos que só existem no config.yml original, criados depois do arquivo do servidor. */
    private static Set<String> moduleIds(FileConfiguration yaml) {
        Set<String> ids = new HashSet<>();
        for (Configuration source : new Configuration[] {yaml, yaml.getDefaults()}) {
            ConfigurationSection section = source == null ? null : source.getConfigurationSection("modulos");
            if (section != null) {
                ids.addAll(section.getKeys(false));
            }
        }
        return ids;
    }
}
