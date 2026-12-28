package br.com.terralix.gui;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.commands.CommandSupport.Focus;
import java.util.Comparator;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.jspecify.annotations.Nullable;

/** Um clique em um botão e o que ele pode fazer. */
final class Click {

    private final MenuService menus;
    private final View view;
    private final ClickType type;

    Click(MenuService menus, View view, ClickType type) {
        this.menus = menus;
        this.view = view;
        this.type = type;
    }

    Player player() {
        return view.player;
    }

    boolean isRight() {
        return type.isRightClick();
    }

    boolean isShift() {
        return type.isShiftClick();
    }

    void open(Screen screen) {
        menus.open(player(), screen, view, 1);
    }

    /** Troca este menu por outro sem contar como um passo. */
    void replace(Screen screen) {
        menus.open(player(), screen, view.previous, 1);
    }

    /** Fecha quando não há para onde voltar. */
    void back() {
        menus.back(view);
    }

    void turnTo(int page) {
        view.page = page;
        menus.draw(view);
    }

    void refresh() {
        menus.draw(view);
    }

    void close() {
        player().closeInventory();
    }

    /** Abre um menu com dados que vêm do banco. */
    <T> void load(CompletableFuture<T> data, Function<T, Screen> screen) {
        menus.whenLoaded(view, data, loaded -> open(screen.apply(loaded)));
    }

    <T> void reload(CompletableFuture<T> data, Function<T, Screen> screen) {
        menus.whenLoaded(view, data, loaded -> replace(screen.apply(loaded)));
    }

    /** Executa um comando e continua no menu, que logo mostra o resultado. */
    void run(@Nullable Focus place, String command) {
        menus.commands().runAt(player(), place, command);
        menus.drawSoon(view);
    }

    void run(String command) {
        run(null, command);
    }

    /** Fecha o menu e executa, para comandos que respondem no chat ou levam o jogador a outro lugar. */
    void runAndClose(@Nullable Focus place, String command) {
        close();
        menus.commands().runAt(player(), place, command);
    }

    /**
     * Pergunta antes de fazer.
     *
     * @param question chave da seção {@code textos}
     * @param confirmed recebe o clique no "sim", com o menu anterior já aberto de novo
     */
    void confirm(String question, Consumer<Click> confirmed, TagResolver... placeholders) {
        open(new Screen("confirmar", canvas -> {
            canvas.label("pergunta", component("pergunta", canvas.word(question, placeholders)));
            canvas.button("nao", Click::back);
            canvas.button("sim", click -> {
                click.back();
                confirmed.accept(this);
            });
        }));
    }

    /** Pede confirmação em um menu e responde a que o comando pediria no chat. */
    void confirmCommand(String question, @Nullable Focus place, String command, String confirmation,
                        TagResolver... placeholders) {
        confirm(question, click -> click.runConfirmed(place, command, confirmation), placeholders);
    }

    /** Executa um comando que pediria confirmação no chat, quando o menu já perguntou. */
    void runConfirmed(@Nullable Focus place, String command, String confirmation) {
        menus.commands().runConfirmed(player(), place, command, confirmation);
        menus.drawSoon(view);
    }

    /**
     * Pede um texto no chat e volta para este menu.
     *
     * @param question chave da seção {@code textos}
     */
    void ask(String question, Consumer<String> answer, TagResolver... placeholders) {
        menus.ask(view, question, answer, placeholders);
    }

    /** Escolhe um jogador que está no servidor ou digita o nome de outro. */
    void pickPlayer(Consumer<String> chosen) {
        open(new Screen("jogadores", canvas -> {
            canvas.button("digitar", click -> click.ask("perguntar-jogador", name -> {
                click.back();
                chosen.accept(name.split("\\s+")[0]);
            }));
            canvas.list(player().getServer().getOnlinePlayers().stream()
                            .filter(other -> !other.equals(player()) && player().canSee(other))
                            .sorted(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER)).toList(),
                    other -> new Entry("jogador", Look.head(other.getUniqueId()), click -> {
                        click.back();
                        chosen.accept(other.getName());
                    }, unparsed("jogador", other.getName())));
        }));
    }
}
