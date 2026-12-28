package br.com.terralix.claims;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ClaimIndexTest {

    private static final UUID WORLD = new UUID(0, 1);
    private static final UUID NETHER = new UUID(0, 2);

    private final ClaimIndex index = new ClaimIndex();

    @Test
    void limitesFazemParteDoTerreno() {
        Claim claim = claim(1, ClaimArea.between(WORLD, 5, 8, -20, -3));
        index.put(claim);

        assertEquals(claim, index.at(WORLD, -20, -3));
        assertEquals(claim, index.at(WORLD, 5, 8));
        assertNull(index.at(WORLD, 6, 8));
        assertNull(index.at(WORLD, -21, 0));
        assertNull(index.at(NETHER, 0, 0));
        assertEquals(26 * 12, claim.area().blocks());
    }

    @Test
    void vizinhosEncostadosNaoSeSobrepoem() {
        index.put(claim(1, ClaimArea.between(WORLD, 0, 0, 9, 9)));

        assertTrue(index.overlapping(ClaimArea.between(WORLD, 10, 0, 19, 9)).isEmpty());
        assertTrue(index.overlapping(ClaimArea.between(NETHER, 0, 0, 9, 9)).isEmpty());
        assertEquals(1, index.overlapping(ClaimArea.between(WORLD, 9, 9, 19, 19)).size());
        // Um terreno inteiro dentro ou em volta do outro também conta.
        assertEquals(1, index.overlapping(ClaimArea.between(WORLD, 4, 4, 5, 5)).size());
        assertEquals(1, index.overlapping(ClaimArea.between(WORLD, -50, -50, 50, 50)).size());
    }

    @Test
    void areaEnormeNaoEstouraOCalculo() {
        ClaimArea area = ClaimArea.between(WORLD, -30_000_000, -30_000_000, 30_000_000, 30_000_000);

        assertEquals(60_000_001L * 60_000_001L, area.blocks());
    }

    /** Na escala 20, boa parte dos terrenos é gigante. */
    @ParameterizedTest
    @ValueSource(ints = {1, 20})
    void concordaComABuscaCompletaEmCasosAleatorios(int scale) {
        Random random = new Random(42);
        List<Claim> all = new ArrayList<>();
        for (int id = 1; id <= 400; id++) {
            Claim claim = claim(id, randomArea(random, scale));
            if (index.overlapping(claim.area()).isEmpty()) {
                assertFalse(all.stream().anyMatch(c -> c.area().overlaps(claim.area())));
                index.put(claim);
                all.add(claim);
            } else if (!all.isEmpty() && random.nextBoolean()) {
                index.remove(all.remove(random.nextInt(all.size())).id());
            }
        }
        assertTrue(all.size() > 20);
        for (int i = 0; i < 5_000; i++) {
            int x = random.nextInt(-300, 300) * scale;
            int z = random.nextInt(-300, 300) * scale;
            Claim expected = all.stream().filter(c -> c.area().contains(x, z)).findFirst().orElse(null);
            assertEquals(expected, index.at(WORLD, x, z));

            ClaimArea area = randomArea(random, scale);
            Set<Claim> overlapping = all.stream().filter(c -> c.area().overlaps(area)).collect(Collectors.toSet());
            assertEquals(overlapping, new HashSet<>(index.overlapping(area)));
        }
    }

    @Test
    void terrenoDoTamanhoDoMundoEntraNaHora() {
        Claim small = claim(1, ClaimArea.between(WORLD, 0, 0, 9, 9));
        Claim giant = claim(2, ClaimArea.between(WORLD, 10, -30_000_000, 30_000_000, 30_000_000));
        index.put(small);
        assertTrue(index.overlapping(giant.area()).isEmpty());
        index.put(giant);

        assertEquals(giant, index.at(WORLD, 25_000_000, -9));
        assertEquals(small, index.at(WORLD, 9, 9));
        assertEquals(Set.of(small, giant), index.overlapping(ClaimArea.between(WORLD, 9, 9, 10, 10)));
        index.put(giant.withArea(ClaimArea.between(WORLD, 10, 0, 19, 9)));
        assertNull(index.at(WORLD, 25_000_000, -9));
        assertEquals("Terreno", index.at(WORLD, 19, 9).name());
    }

    @Test
    void substituirNaoDeixaAVersaoAntiga() {
        Claim claim = claim(1, ClaimArea.between(WORLD, 0, 0, 40, 40));
        index.put(claim);
        index.put(claim.withName("Novo"));

        assertEquals("Novo", index.at(WORLD, 40, 40).name());
        index.remove(1);
        assertNull(index.at(WORLD, 0, 0));
        assertTrue(index.all().isEmpty());
    }

    private static ClaimArea randomArea(Random random, int scale) {
        int x = random.nextInt(-300, 300) * scale;
        int z = random.nextInt(-300, 300) * scale;
        return ClaimArea.between(WORLD, x, z, x + random.nextInt(60) * scale, z + random.nextInt(60) * scale);
    }

    private static Claim claim(long id, ClaimArea area) {
        return new Claim(id, new UUID(1, id), area, "Terreno", "", Instant.EPOCH);
    }
}
