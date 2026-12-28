package br.com.terralix.social;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class MailTest extends PluginTest {

    @Test
    void mensagensEsperamQuemEstaFora() throws Exception {
        PlayerMock ana = player("ana");
        PlayerMock bia = player("bia");
        bia.disconnect();
        run(ana, "correio enviar bia Oi, <red>tudo bem?", "Mensagem enviada para bia");
        assertTrue(say(ana, "correio enviar bia de novo").contains("Espere"));

        bia.reconnect();
        server.getScheduler().performTicks(70);
        receivedUntil(bia, "Você tem 1 mensagem");
        run(bia, "correio", "Oi, <red>tudo bem?");
        long id = Long.parseLong(query("SELECT id FROM player_mail").getFirst());
        run(bia, "correio apagar " + id, "Mensagem apagada");
        run(bia, "correio", "está vazia");
    }

    @Test
    void respeitaBloqueiosEPreferencias() throws Exception {
        configure("correio.intervalo-segundos", 0);
        PlayerMock ana = player("ana");
        PlayerMock bia = player("bia");
        run(bia, "tpblock ana", "não pode mais mandar");
        run(ana, "correio enviar bia Oi", "não está recebendo");
        run(bia, "tpblock ana", "desbloqueado");
        run(bia, "terreno preferencias correio", "Desligado");
        run(ana, "correio enviar bia Oi", "não está recebendo");
        run(bia, "terreno preferencias correio", "Ligado");
        run(ana, "correio enviar bia Oi", "enviada");
        receivedUntil(bia, "Mensagem nova de ana");
        say(bia, "correio limpar");
        run(bia, "correio limpar confirmar", "esvaziada");
    }

    @Test
    void conquistasContamOProgresso() throws Exception {
        PlayerMock ana = player("ana");
        createClaim(ana, 0, 0, 9, 9, "Casa");
        run(ana, "terreno conquistas", "Conquistas de ana: 1 de 11");
        run(ana, "terreno reputacao", "+1 por uma conquista");
        assertEquals(List.of("0"), query("SELECT COUNT(*) FROM player_mail"));
    }
}
