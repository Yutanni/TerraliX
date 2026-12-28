package br.com.terralix.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class MessagesTest {

    @Test
    void marcadoresFuncionamDentroDosCliques() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("prefixo: ''\nir: \"<click:run_command:'/terreno visitar #<id>'>Ir</click>\"\n");

        Component message = new Messages(yaml, () -> CommandNames.ORIGINAL).get("ir", Placeholder.unparsed("id", "7"));

        assertEquals("/terreno visitar #7", command(message));
    }

    private static @Nullable String command(Component message) {
        ClickEvent<?> click = message.clickEvent();
        return click != null && click.payload() instanceof ClickEvent.Payload.Text text ? text.value() : null;
    }
}
