package br.com.terralix.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.TranslatableComponent;
import net.md_5.bungee.api.chat.hover.content.Text;
import org.junit.jupiter.api.Test;

// O Paper marca toda a API de textos do Spigot como obsoleta.
@SuppressWarnings("deprecation")
class SpigotTextTest {

    private static Component mini(String text) {
        return MiniMessage.miniMessage().deserialize(text);
    }

    @Test
    void cliquesEExplicacoesChegamInteiros() {
        BaseComponent sent = SpigotText.bungee(mini("<#00fb9a>Terreno <click:run_command:'/terreno ver'>"
                + "<hover:show_text:'<red>Ver agora'>[Ver]</hover></click>"));
        assertEquals("Terreno [Ver]", sent.toPlainText());
        BaseComponent button = sent.getExtra().getLast();
        assertEquals("#00FB9A", button.getColor().getName());
        assertEquals(ClickEvent.Action.RUN_COMMAND, button.getClickEvent().getAction());
        assertEquals("/terreno ver", button.getClickEvent().getValue());
        Text tip = assertInstanceOf(Text.class, button.getHoverEvent().getContents().getFirst());
        BaseComponent shown = ((BaseComponent[]) tip.getValue())[0];
        assertEquals("Ver agora", shown.toPlainText());
        assertEquals("#FF5555", shown.getColor().getName());
    }

    @Test
    void estilosSoVaoQuandoForamEscolhidos() {
        BaseComponent sent = SpigotText.bungee(mini("<b>a</b>").append(mini("<!i>b")));
        BaseComponent plain = sent.getExtra().getLast();
        assertEquals(Boolean.TRUE, sent.isBoldRaw());
        assertNull(plain.isBoldRaw());
        assertEquals(Boolean.FALSE, plain.isItalicRaw());
    }

    @Test
    void nomesDoJogoFicamNoIdiomaDeCadaUm() {
        BaseComponent sent = SpigotText.bungee(mini("Usou ").append(
                Component.translatable("item.minecraft.golden_shovel", Component.text("x"))));
        TranslatableComponent item = assertInstanceOf(TranslatableComponent.class, sent.getExtra().getLast());
        assertEquals("item.minecraft.golden_shovel", item.getTranslate());
        assertEquals(1, item.getWith().size());
    }

    @Test
    void textosComCores() {
        assertEquals("§x§0§0§f§b§9§aVila §lgrande", SpigotText.section(mini("<#00fb9a>Vila <b>grande")));
        assertEquals("Golden Shovel", SpigotText.section(Component.translatable("item.minecraft.golden_shovel")));
    }

    /** O jogo põe nomes de itens em itálico: dizer que não quer precisa virar alguma coisa. */
    @Test
    void nomesDeItensNaoFicamEmItalico() {
        String name = SpigotText.section(mini("<!i><gray>Vila"));
        assertFalse(name.contains("§o"), name);
        assertTrue(name.startsWith("§"), name);
    }
}
