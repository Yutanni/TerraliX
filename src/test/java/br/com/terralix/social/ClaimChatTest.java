package br.com.terralix.social;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.Set;
import net.kyori.adventure.chat.SignedMessage;
import net.kyori.adventure.text.Component;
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

    /** @return se a mensagem ficou fora do chat de todos */
    private boolean write(PlayerMock player, String text) throws InterruptedException {
        AsyncChatEvent event = new AsyncChatEvent(false, player, Set.of(player), (source, name, message, viewer) -> message,
                Component.text(text), Component.text(text), SignedMessage.system(text, Component.text(text)));
        boolean cancelled = cancelled(event);
        settle();
        return cancelled;
    }

    @Test
    void umaMensagemSoVaiParaOsMembros() throws Exception {
        String own = say(member, "terreno chat oi <red>gente");
        assertTrue(own.contains("[Casa] " + member.getName() + ": oi <red>gente"), own);
        assertTrue(String.join("\n", received(owner)).contains("oi <red>gente"));
        assertTrue(received(stranger).isEmpty());
        assertFalse(write(member, "bom dia"));
        assertTrue(say(stranger, "terreno chat oi").contains("Vá até o terreno"));

        // De longe, a conversa continua com o mesmo terreno.
        member.teleport(block(200, 200).getLocation());
        assertTrue(say(member, "terreno chat cheguei").contains("cheguei"));
        assertTrue(String.join("\n", received(owner)).contains("cheguei"));
    }

    @Test
    void presoAoTerrenoSoVoltaQuandoAPessoaQuer() throws Exception {
        assertTrue(say(member, "terreno chat").contains("só vai para Casa"));
        assertTrue(write(member, "segredo"));
        assertTrue(String.join("\n", received(owner)).contains("segredo"));
        assertTrue(received(stranger).isEmpty());
        assertTrue(say(member, "terreno chat").contains("volta a ir para todos"));
        assertFalse(write(member, "oi todos"));
    }

    @Test
    void quemSaiDoTerrenoNaoFalaMaisNele() throws Exception {
        say(member, "terreno chat");
        run(owner, "terreno membro remover " + member.getName(), member.getName());
        received(member);
        assertTrue(write(member, "segredo"));
        assertTrue(String.join("\n", received(member)).contains("não faz mais parte"));
        assertFalse(String.join("\n", received(owner)).contains("segredo"));
        assertFalse(write(member, "oi todos"));
    }
}
