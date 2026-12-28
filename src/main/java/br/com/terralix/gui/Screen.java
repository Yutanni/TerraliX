package br.com.terralix.gui;

import java.util.function.Consumer;
import java.util.function.Supplier;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

/**
 * Um menu pronto para abrir. Ele é desenhado de novo a cada atualização, então {@code drawing} deve
 * buscar os dados na hora. O título também, porque o nome do lugar pode mudar.
 *
 * @param id     o nome dele no menus.yml
 * @param title  placeholders do título
 */
record Screen(String id, Supplier<TagResolver> title, Consumer<Canvas> drawing) {

    Screen(String id, Consumer<Canvas> drawing) {
        this(id, TagResolver.empty(), drawing);
    }

    Screen(String id, TagResolver title, Consumer<Canvas> drawing) {
        this(id, () -> title, drawing);
    }
}
