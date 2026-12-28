package br.com.terralix.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class InactivityTest extends PluginTest {

    /** O dono, que este servidor simulado nunca viu. */
    private static final UUID OWNER = UUID.fromString("00000000-0000-4000-8000-000000000001");

    private PlayerMock chefe;

    @BeforeEach
    void prepare() throws Exception {
        createClaim(player("ana"), 0, 0, 19, 19, "Vila Nova");
        execute("UPDATE claims SET owner_uuid = '" + OWNER + "'");
        chefe = player("chefe");
        chefe.setOp(true);
    }

    /** Faz de conta que tudo aconteceu {@code days} dias antes e verifica de novo. */
    private void pass(int days) throws Exception {
        long millis = Duration.ofDays(days).toMillis();
        execute("UPDATE claims SET last_activity_at = last_activity_at - " + millis);
        execute("UPDATE claim_inactivity SET changed_at = changed_at - " + millis);
        // Reiniciar o módulo faz a primeira verificação um minuto depois.
        plugin.reload();
        server.getScheduler().performTicks(Duration.ofMinutes(1).toSeconds() * 20);
        settle();
    }

    private List<String> stage() {
        return query("SELECT stage FROM claim_inactivity");
    }

    @Test
    void avisaDuasVezesEEsperaAAdministracao() throws Exception {
        pass(20);
        assertEquals(List.of(), stage());
        pass(11);
        assertEquals(List.of("FIRST_WARNING"), stage());
        assertTrue(query("SELECT body FROM player_mail").getFirst().contains("Vila Nova"));
        pass(5);
        assertEquals(List.of("FIRST_WARNING"), stage());
        pass(10);
        assertEquals(List.of("SECOND_WARNING"), stage());
        run(chefe, "terreno admin inativo liberar 1", "ainda está no prazo");
        received(chefe);
        pass(15);
        assertEquals(List.of("REVIEW"), stage());
        receivedUntil(chefe, "está parado há 61 dias");

        // O plugin nunca decide sozinho.
        pass(100);
        assertEquals(List.of("REVIEW"), stage());
        run(chefe, "terreno admin inativos", "Vila Nova de");
        run(chefe, "terreno admin inativo liberar 1", "Tirar Vila Nova de");
        run(chefe, "terreno admin inativo liberar confirmar", "Vila Nova está livre");
        run(chefe, "terreno admin inativos", "Nenhum terreno");
        run(chefe, "terreno admin restaurar 1", "voltou para");
        pass(1);
        assertEquals(List.of(), stage());
    }

    @Test
    void quemDemorouMuitoTambemRecebeOsDoisAvisos() throws Exception {
        pass(400);
        assertEquals(List.of("FIRST_WARNING"), stage());
        pass(1);
        assertEquals(List.of("FIRST_WARNING"), stage());
    }

    @Test
    void manterRecomecaAContagem() throws Exception {
        pass(31);
        pass(15);
        pass(15);
        run(chefe, "terreno admin inativo manter 1", "continua com o dono");
        pass(29);
        assertEquals(List.of("KEPT"), stage());
        pass(1);
        assertEquals(List.of("FIRST_WARNING"), stage());
    }

    @Test
    void entrarNoServidorRecomecaAContagem() throws Exception {
        pass(31);
        assertEquals(List.of("FIRST_WARNING"), stage());
        server.addPlayer(new PlayerMock(server, "bia", OWNER));
        settle();
        assertEquals(List.of(), stage());
        assertEquals(List.of("INACTIVITY_ENDED"),
                query("SELECT action FROM claim_logs WHERE action LIKE 'INACTIVITY%' ORDER BY id DESC LIMIT 1"));
    }
}
