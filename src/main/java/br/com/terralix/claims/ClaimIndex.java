package br.com.terralix.claims;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Todos os terrenos em memória, localizáveis pela posição. Cada chunk aponta para os terrenos
 * que o tocam, então procurar um bloco não depende de quantos terrenos o servidor tem.
 *
 * <p>Os terrenos gigantes ficam em uma lista à parte, percorrida por inteiro. São poucos, e
 * registrar cada um em milhões de chunks travaria o servidor.
 *
 * <p>Só pode ser usado na thread principal.
 */
public final class ClaimIndex {

    /** Acima disto (512×512 blocos, por exemplo) o terreno é gigante. */
    private static final long MAX_INDEXED_CHUNKS = 1024;

    private final Map<Long, Claim> byId = new HashMap<>();
    private final Map<UUID, Long2ObjectMap<List<Claim>>> byChunk = new HashMap<>();
    private final Map<UUID, List<Claim>> large = new HashMap<>();

    /** Terreno que contém a coluna, ou {@code null}. */
    public @Nullable Claim at(UUID world, int x, int z) {
        Long2ObjectMap<List<Claim>> chunks = byChunk.get(world);
        if (chunks != null) {
            Claim found = containing(chunks.get(chunkKey(x >> 4, z >> 4)), x, z);
            if (found != null) {
                return found;
            }
        }
        return containing(large.get(world), x, z);
    }

    private static @Nullable Claim containing(@Nullable List<Claim> claims, int x, int z) {
        if (claims != null) {
            for (Claim claim : claims) {
                if (claim.area().contains(x, z)) {
                    return claim;
                }
            }
        }
        return null;
    }

    public Optional<Claim> byId(long id) {
        return Optional.ofNullable(byId.get(id));
    }

    public Collection<Claim> all() {
        return Collections.unmodifiableCollection(byId.values());
    }

    /** Terrenos que dividem ao menos uma coluna com {@code area}. */
    public Set<Claim> overlapping(ClaimArea area) {
        Set<Claim> found = new LinkedHashSet<>();
        if (isLarge(area)) {
            // Olhar cada terreno uma vez é mais rápido do que olhar milhões de chunks.
            byId.values().stream().filter(claim -> claim.area().overlaps(area)).forEach(found::add);
            return found;
        }
        large.getOrDefault(area.world(), List.of()).stream()
                .filter(claim -> claim.area().overlaps(area)).forEach(found::add);
        Long2ObjectMap<List<Claim>> chunks = byChunk.get(area.world());
        if (chunks == null) {
            return found;
        }
        for (int chunkX = area.minX() >> 4; chunkX <= area.maxX() >> 4; chunkX++) {
            for (int chunkZ = area.minZ() >> 4; chunkZ <= area.maxZ() >> 4; chunkZ++) {
                for (Claim claim : chunks.getOrDefault(chunkKey(chunkX, chunkZ), List.of())) {
                    if (claim.area().overlaps(area)) {
                        found.add(claim);
                    }
                }
            }
        }
        return found;
    }

    /** Adiciona o terreno ou substitui a versão anterior dele. */
    public void put(Claim claim) {
        remove(claim.id());
        byId.put(claim.id(), claim);
        ClaimArea area = claim.area();
        if (isLarge(area)) {
            large.computeIfAbsent(area.world(), world -> new ArrayList<>()).add(claim);
            return;
        }
        Long2ObjectMap<List<Claim>> chunks =
                byChunk.computeIfAbsent(area.world(), world -> new Long2ObjectOpenHashMap<>());
        for (int chunkX = area.minX() >> 4; chunkX <= area.maxX() >> 4; chunkX++) {
            for (int chunkZ = area.minZ() >> 4; chunkZ <= area.maxZ() >> 4; chunkZ++) {
                chunks.computeIfAbsent(chunkKey(chunkX, chunkZ), key -> new ArrayList<>(1)).add(claim);
            }
        }
    }

    public void remove(long id) {
        Claim claim = byId.remove(id);
        if (claim == null) {
            return;
        }
        ClaimArea area = claim.area();
        if (isLarge(area)) {
            large.get(area.world()).remove(claim);
            return;
        }
        Long2ObjectMap<List<Claim>> chunks = byChunk.get(area.world());
        for (int chunkX = area.minX() >> 4; chunkX <= area.maxX() >> 4; chunkX++) {
            for (int chunkZ = area.minZ() >> 4; chunkZ <= area.maxZ() >> 4; chunkZ++) {
                long key = chunkKey(chunkX, chunkZ);
                List<Claim> claims = chunks.get(key);
                claims.remove(claim);
                if (claims.isEmpty()) {
                    chunks.remove(key);
                }
            }
        }
    }

    public void clear() {
        byId.clear();
        byChunk.clear();
        large.clear();
    }

    private static boolean isLarge(ClaimArea area) {
        long chunksX = (area.maxX() >> 4) - (long) (area.minX() >> 4) + 1;
        long chunksZ = (area.maxZ() >> 4) - (long) (area.minZ() >> 4) + 1;
        return chunksX * chunksZ > MAX_INDEXED_CHUNKS;
    }

    private static long chunkKey(int chunkX, int chunkZ) {
        return (long) chunkX << 32 | chunkZ & 0xFFFFFFFFL;
    }
}
