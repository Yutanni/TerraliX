package br.com.terralix.gui;

import java.util.function.Consumer;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

/** Um item de uma lista. */
record Entry(String key, Look look, Consumer<Click> action, TagResolver placeholders) {

    Entry(String key, Look look, Consumer<Click> action, TagResolver... placeholders) {
        this(key, look, action, TagResolver.resolver(placeholders));
    }
}
