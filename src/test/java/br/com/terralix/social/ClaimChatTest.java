package br.com.terralix.social;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class ClaimChatTest extends PluginTest {

    private PlayerMock owner;
    private PlayerMock member;
    private PlayerMock stranger;

    @BeforeEach
    void createClaim() throws Exception {
        owner = player("dona");
        createClaim(owner, 0, 0, 9, 9, "Casa");
        member = join(owner, "membro");
        stranger = player("estranha");
        stranger.teleport(owner.getLocation());
        received(owner);
    }

    @Test
    void umaMensagemSoVaiParaOsMembros() throws Exception {
        String own = say(member, "terreno chat oi <red>gente");
        assertTrue(own.contains("[Casa] " + member.getName() + ": oi <red>gente"), own);
        assertTrue(String.join("\n", received(owner)).contains("oi <red>gente"));
        assertTrue(received(stranger).isEmpty());
        assertFalse(chat(member, "bom dia"));
        assertTrue(say(stranger, "terreno chat oi").contains("Vá até o terreno"));

        // De longe, a conversa continua com o mesmo terreno.
        member.teleport(block(200, 200).getLocation());
        assertTrue(say(member, "terreno chat cheguei").contains("cheguei"));
        assertTrue(String.join("\n", received(owner)).contains("cheguei"));
    }

    @Test
    void presoAoTerrenoSoVoltaQuandoAPessoaQuer() throws Exception {
        assertTrue(say(member, "terreno chat").contains("só vai para Casa"));
        assertTrue(chat(member, "segredo"));
        assertTrue(String.join("\n", received(owner)).contains("segredo"));
        assertTrue(received(stranger).isEmpty());
        assertTrue(say(member, "terreno chat").contains("volta a ir para todos"));
        assertFalse(chat(member, "oi todos"));
    }

    @Test
    void quemSaiDoTerrenoNaoFalaMaisNele() throws Exception {
        say(member, "terreno chat");
        run(owner, "terreno membro remover " + member.getName(), member.getName());
        received(member);
        assertTrue(chat(member, "segredo"));
        assertTrue(String.join("\n", received(member)).contains("não faz mais parte"));
        assertFalse(String.join("\n", received(owner)).contains("segredo"));
        assertFalse(chat(member, "oi todos"));
    }
}
