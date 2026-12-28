package br.com.terralix.admin.importer;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimArea;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.config.Language;
import br.com.terralix.config.Settings;
import br.com.terralix.core.Context;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.permissions.member.MemberRepository;
import br.com.terralix.storage.Sql;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.World;
import org.jspecify.annotations.Nullable;

/**
 * Copia os terrenos do GriefPrevention. Primeiro monta um plano, que a administração confere, e só então grava tudo em
 * uma transação. O que já veio uma vez não vem de novo.
 */
public final class ClaimImporter {

    /** Por que um terreno fica de fora. */
    public enum Skip { ADMIN, WORLD, OVERLAPS, DONE, PARENT }

    /** @param where de onde ele é, para a administração achar no mapa */
    public record Skipped(long id, String where, Skip reason) {
    }

    /**
     * @param parts      as partes que viram subterrenos
     * @param level      o menor nível em que ele cabe
     */
    record Import(ForeignClaim claim, ClaimArea area, List<ForeignClaim> parts, int level) {
    }

    /**
     * O que a importação vai fazer.
     *
     * @param blocks quanto somar ao que cada jogador recebeu
     */
    public record Plan(List<Import> imports, Map<UUID, Long> blocks, List<Skipped> skipped, List<String> unreadable) {

        public int claims() {
            return imports.size();
        }

        public int subdivisions() {
            return imports.stream().mapToInt(found -> found.parts().size()).sum();
        }

        public int members() {
            return imports.stream().mapToInt(found -> found.claim().people().size()).sum();
        }

        public int groups() {
            return imports.stream().mapToInt(found -> found.claim().groups()
                    + found.parts().stream().mapToInt(ForeignClaim::groups).sum()).sum();
        }

        public boolean isEmpty() {
            return imports.isEmpty() && blocks.isEmpty();
        }
    }

    private static final String SOURCE = "griefprevention";

    private final Context context;
    private final GriefPreventionFiles files;

    /** @param folder a pasta {@code GriefPreventionData} */
    public ClaimImporter(Context context, Path folder) {
        this.context = context;
        this.files = new GriefPreventionFiles(folder);
    }

    public boolean isPossible() {
        return files.exist();
    }

    /** Lê os arquivos e compara com o que existe. Não muda nada. */
    public CompletableFuture<Plan> plan() {
        return context.read(connection -> {
            Set<String> done = new HashSet<>(Sql.list(connection, "SELECT item FROM imports WHERE source = ?",
                    row -> row.getString(1), SOURCE));
            try {
                return Map.entry(files.read(), done);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }).thenApply(found -> plan(found.getKey(), found.getValue()));
    }

    private Plan plan(GriefPreventionFiles.Content content, Set<String> done) {
        Map<Long, List<ForeignClaim>> parts = new HashMap<>();
        Set<Long> known = new HashSet<>();
        content.claims().forEach(claim -> known.add(claim.id()));
        List<Skipped> skipped = new ArrayList<>();
        for (ForeignClaim claim : content.claims()) {
            if (claim.parent() != null) {
                if (known.contains(claim.parent())) {
                    parts.computeIfAbsent(claim.parent(), id -> new ArrayList<>()).add(claim);
                } else {
                    skipped.add(skip(claim, Skip.PARENT));
                }
            }
        }
        List<Import> imports = new ArrayList<>();
        content.claims().stream().filter(claim -> claim.parent() == null).sorted(Comparator.comparingLong(ForeignClaim::id))
                .forEach(claim -> {
                    World world = context.server().getWorld(claim.world());
                    ClaimArea area = world == null ? null
                            : new ClaimArea(world.getUID(), claim.minX(), claim.minZ(), claim.maxX(), claim.maxZ());
                    Skip reason = done.contains("terreno " + claim.id()) ? Skip.DONE : claim.owner() == null ? Skip.ADMIN
                            : area == null ? Skip.WORLD : !context.claims().overlapping(area).isEmpty() ? Skip.OVERLAPS : null;
                    if (reason != null || area == null) {
                        skipped.add(skip(claim, reason == null ? Skip.WORLD : reason));
                        return;
                    }
                    List<ForeignClaim> inside = parts.getOrDefault(claim.id(), List.of()).stream()
                            .filter(part -> box(part).isInside(area)).toList();
                    imports.add(new Import(claim, area, inside, level(area, claim.people().size(), inside.size())));
                });
        return new Plan(imports, blocks(content, done, imports), skipped, content.unreadable());
    }

    private static Skipped skip(ForeignClaim claim, Skip reason) {
        return new Skipped(claim.id(), claim.world() + " (" + claim.minX() + ", " + claim.minZ() + ")", reason);
    }

    private static Subdivision.Box box(ForeignClaim part) {
        return new Subdivision.Box(part.minX(), Subdivision.Box.BOTTOM, part.minZ(), part.maxX(), Subdivision.Box.TOP, part.maxZ());
    }

    /** Sem isto, um terreno grande chegaria maior do que o nível 1 permite e nunca mais poderia crescer. */
    private int level(ClaimArea area, int members, int subdivisions) {
        List<Settings.Level> levels = context.settings().get().levels();
        for (int number = 1; number <= levels.size(); number++) {
            Settings.Level level = levels.get(number - 1);
            if (level.allowsArea(area.blocks()) && level.maxMembers() >= members && level.maxSubdivisions() >= subdivisions) {
                return number;
            }
        }
        return levels.size();
    }

    /** Cada um fica com pelo menos os blocos que tinha, e nunca com menos do que ocupa. */
    private Map<UUID, Long> blocks(GriefPreventionFiles.Content content, Set<String> done, List<Import> imports) {
        List<Settings.Level> levels = context.settings().get().levels();
        Map<UUID, Long> used = new HashMap<>();
        for (Import found : imports) {
            UUID owner = found.claim().owner();
            if (owner != null && levels.get(found.level() - 1).allowsArea(found.area().blocks())
                    && !levels.get(found.level() - 1).allowsArea(Long.MAX_VALUE)) {
                used.merge(owner, found.area().blocks(), Long::sum);
            }
        }
        Set<UUID> players = new HashSet<>(content.blocks().keySet());
        players.addAll(used.keySet());
        long initial = context.settings().get().balance().initial();
        Map<UUID, Long> blocks = new HashMap<>();
        for (UUID player : players) {
            long had = done.contains("jogador " + player) ? 0 : content.blocks().getOrDefault(player, 0L);
            long missing = Math.max(had, used.getOrDefault(player, 0L)) - initial;
            if (missing > 0) {
                blocks.put(player, missing);
            }
        }
        return blocks;
    }

    /** Grava o plano inteiro ou nada. Quem chama precisa recarregar o plugin depois. */
    public CompletableFuture<Void> run(Plan plan, UUID admin) {
        Map<ClaimRole, Set<ClaimAction>> defaults = context.settings().get().roleDefaults();
        Map<UUID, Set<String>> names = new HashMap<>();
        for (Claim claim : context.claims().all()) {
            names.computeIfAbsent(claim.owner(), id -> new HashSet<>()).add(claim.name().toLowerCase(Locale.ROOT));
        }
        return context.write(connection -> {
            for (Import found : plan.imports()) {
                save(connection, found, admin, defaults, names);
            }
            for (Map.Entry<UUID, Long> entry : plan.blocks().entrySet()) {
                Sql.update(connection, "INSERT INTO block_balances (player_uuid, granted) VALUES (?, ?) "
                        + "ON CONFLICT (player_uuid) DO UPDATE SET granted = granted + excluded.granted",
                        entry.getKey(), entry.getValue());
                done(connection, "jogador " + entry.getKey());
            }
            AuditLog.insert(connection, new AuditLog.Entry(null, admin, "CLAIMS_IMPORTED", null, "terrenos=" + plan.claims()
                    + "; subterrenos=" + plan.subdivisions() + "; jogadores com blocos=" + plan.blocks().size()));
            return null;
        });
    }

    private static void done(Connection connection, String item) throws SQLException {
        Sql.update(connection, "INSERT OR IGNORE INTO imports (source, item) VALUES (?, ?)", SOURCE, item);
    }

    private static void save(Connection connection, Import found, UUID admin, Map<ClaimRole, Set<ClaimAction>> defaults,
                             Map<UUID, Set<String>> names) throws SQLException {
        ForeignClaim claim = found.claim();
        UUID owner = claim.owner();
        if (owner == null) {
            return;
        }
        Set<String> taken = names.computeIfAbsent(owner, id -> new HashSet<>());
        int number = 1;
        while (!taken.add(Language.current().claimName(number).toLowerCase(Locale.ROOT))) {
            number++;
        }
        long now = System.currentTimeMillis();
        long id = Sql.insert(connection, "INSERT INTO claims (owner_uuid, world_uuid, min_x, min_z, max_x, max_z, name, level, "
                        + "created_at, last_activity_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", owner, found.area().world(),
                found.area().minX(), found.area().minZ(), found.area().maxX(), found.area().maxZ(), Language.current().claimName(number),
                found.level(), now, now);
        for (Map.Entry<UUID, Trust> person : claim.people().entrySet()) {
            if (person.getKey().equals(owner)) {
                continue;
            }
            Trust trust = Trust.greater(person.getValue(), claim.everyone());
            // Só quem já podia construir vira moderador: o cargo dá as duas coisas.
            ClaimRole role = trust != Trust.BUILD ? ClaimRole.MEMBER
                    : claim.managers().contains(person.getKey()) ? ClaimRole.MODERATOR : ClaimRole.BUILDER;
            MemberRepository.saveMember(connection, id, person.getKey(), role, admin);
            allow(connection, id, null, "PLAYER", person.getKey().toString(), trust, defaults.getOrDefault(role, Set.of()));
        }
        if (claim.everyone() != null) {
            allow(connection, id, null, "ROLE", ClaimRole.VISITOR.name(), claim.everyone(),
                    defaults.getOrDefault(ClaimRole.VISITOR, Set.of()));
        }
        int part = 1;
        for (ForeignClaim inside : found.parts()) {
            Subdivision.Box box = box(inside);
            long subdivision = Sql.insert(connection, "INSERT INTO claim_subdivisions (claim_id, name, min_x, min_y, min_z, "
                            + "max_x, max_y, max_z, restricted, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", id,
                    Language.current().partName(part++), box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ(),
                    inside.restricted() ? 1 : 0, now);
            // O que vale para todos também precisa valer para quem tem regras próprias no terreno em volta.
            Map<UUID, Trust> people = new HashMap<>(inside.people());
            if (inside.everyone() != null) {
                claim.people().keySet().forEach(person -> people.putIfAbsent(person, inside.everyone()));
            }
            for (Map.Entry<UUID, Trust> person : people.entrySet()) {
                if (!person.getKey().equals(owner)) {
                    allow(connection, id, subdivision, "PLAYER", person.getKey().toString(),
                            Trust.greater(person.getValue(), inside.everyone()), null);
                }
            }
            // Um lugar restrito só deixa entrar pessoas, uma a uma.
            if (inside.everyone() != null && !inside.restricted()) {
                allow(connection, id, subdivision, "ROLE", ClaimRole.VISITOR.name(), inside.everyone(), null);
            }
        }
        AuditLog.insert(connection, new AuditLog.Entry(id, admin, "CLAIM_CREATED", null, "importado do GriefPrevention, #"
                + claim.id() + "; dono=" + owner));
        done(connection, "terreno " + claim.id());
    }

    /**
     * Grava só o que é diferente do cargo, para cada um poder exatamente o que podia antes.
     *
     * @param role o que o cargo já permite, ou {@code null} para só somar permissões
     */
    private static void allow(Connection connection, long claim, @Nullable Long subdivision, String type, String subject,
                              Trust trust, @Nullable Set<ClaimAction> role) throws SQLException {
        Map<ClaimAction, Boolean> rules = new EnumMap<>(ClaimAction.class);
        for (ClaimAction action : ClaimAction.values()) {
            boolean allowed = trust.allows(action);
            if (role == null ? allowed : allowed != role.contains(action)) {
                rules.put(action, allowed);
            }
        }
        for (Map.Entry<ClaimAction, Boolean> rule : rules.entrySet()) {
            Sql.update(connection, "INSERT INTO claim_permissions (claim_id, subdivision_id, subject_type, subject, permission, "
                    + "allowed) VALUES (?, ?, ?, ?, ?, ?)", claim, subdivision, type, subject, rule.getKey().name(),
                    rule.getValue() ? 1 : 0);
        }
    }
}
