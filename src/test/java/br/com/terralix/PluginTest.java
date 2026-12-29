package br.com.terralix;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.platform.Platform;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import net.kyori.adventure.chat.SignedMessage;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

/** Sobe o plugin inteiro em um servidor simulado e oferece ações comuns aos testes. */
public abstract class PluginTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("</?(?!red>)[a-z#][a-z0-9-]*>");

    protected ServerMock server;
    protected TerraliX plugin;
    protected WorldMock world;

    @BeforeEach
    protected void start() {
        server = MockBukkit.mock();
        world = server.addSimpleWorld("world");
        plugin = MockBukkit.load(TestPlugin.class);
    }

    @AfterEach
    void stop() {
        MockBukkit.unmock();
    }

    protected PlayerMock admin() {
        PlayerMock admin = server.addPlayer();
        admin.setOp(true);
        return admin;
    }

    /** Um jogador cujos dados já foram lidos do banco. */
    protected PlayerMock player(String name) throws InterruptedException {
        PlayerMock player = server.addPlayer(name);
        settle();
        received(player);
        return player;
    }

    /** Dá tempo para o banco responder e para a resposta chegar à thread principal. */
    protected void settle() throws InterruptedException {
        for (int i = 0; i < 12; i++) {
            Thread.sleep(5);
            server.getScheduler().performOneTick();
        }
    }

    /** Muda uma opção do config.yml e recarrega. */
    protected void configure(String path, Object value) throws Exception {
        Path file = plugin.getDataPath().resolve("config.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file.toFile());
        yaml.set(path, value);
        yaml.save(file.toFile());
        plugin.reload();
        settle();
    }

    protected Block block(int x, int z) {
        return world.getBlockAt(x, 4, z);
    }

    /** Clica em um bloco com o item que está na mão do jogador. */
    protected PlayerInteractEvent click(PlayerMock player, Action action, Block block) {
        PlayerInteractEvent event = new PlayerInteractEvent(player, action,
                player.getInventory().getItemInMainHand(), block, BlockFace.UP, EquipmentSlot.HAND);
        server.getPluginManager().callEvent(event);
        return event;
    }

    protected void select(PlayerMock player, int x1, int z1, int x2, int z2) {
        player.getInventory().setItemInMainHand(new ItemStack(Material.GOLDEN_SHOVEL));
        mark(player, x1, z1);
        mark(player, x2, z2);
        player.getInventory().setItemInMainHand(null);
    }

    /** Um clique direito da ferramenta, com tempo suficiente para não contar como botão apertado. */
    protected PlayerInteractEvent mark(PlayerMock player, int x, int z) {
        server.getScheduler().performTicks(10);
        return click(player, Action.RIGHT_CLICK_BLOCK, block(x, z));
    }

    /** Cria um terreno e deixa o jogador dentro dele. */
    protected void createClaim(PlayerMock owner, int x1, int z1, int x2, int z2, String name) throws Exception {
        owner.performCommand("terreno criar " + name);
        select(owner, x1, z1, x2, z2);
        receivedUntil(owner, "reivindicou " + name + " com sucesso");
        owner.teleport(block(x1, z1).getLocation());
    }

    /** Executa o comando e devolve o que o jogador recebeu na hora, sem esperar o banco. */
    protected String say(PlayerMock player, String command) {
        received(player);
        player.performCommand(command);
        return String.join("\n", received(player));
    }

    /** Executa o comando e espera a resposta que depende do banco. */
    protected void run(PlayerMock player, String command, String expected) throws InterruptedException {
        received(player);
        player.performCommand(command);
        receivedUntil(player, expected);
    }

    /** Convida, aceita e deixa o jogador dentro do terreno em que {@code owner} está. */
    protected PlayerMock join(PlayerMock owner, String role) throws InterruptedException {
        PlayerMock player = server.addPlayer();
        run(owner, "terreno membro adicionar " + player.getName() + " " + role, "Convite enviado");
        long invite = Long.parseLong(query("SELECT MAX(id) FROM claim_invites").getFirst());
        run(player, "terreno convite aceitar " + invite, "Você agora é");
        received(owner);
        player.teleport(owner.getLocation());
        return player;
    }

    /** Fala no chat do jeito que o servidor de cada plataforma avisa. @return se o plugin tomou a mensagem para ele */
    @SuppressWarnings("deprecation") // O Spigot só tem este evento.
    protected boolean chat(PlayerMock player, String text) throws InterruptedException {
        boolean taken = Platform.current().name().equals("Spigot")
                ? cancelled(new AsyncPlayerChatEvent(false, player, text, new HashSet<>(Set.of(player))))
                : cancelled(new AsyncChatEvent(false, player, Set.of(player), (source, name, message, viewer) -> message,
                        Component.text(text), Component.text(text), SignedMessage.system(text, Component.text(text))));
        settle();
        return taken;
    }

    protected <E extends Event & Cancellable> boolean cancelled(E event) {
        server.getPluginManager().callEvent(event);
        return event.isCancelled();
    }

    /** Consulta o arquivo do banco por outra conexão. */
    protected List<String> query(String sql) {
        List<String> values = new ArrayList<>();
        try (Connection c = connect(); Statement s = c.createStatement(); ResultSet r = s.executeQuery(sql)) {
            while (r.next()) {
                values.add(r.getString(1));
            }
        } catch (SQLException e) {
            throw new AssertionError(sql, e);
        }
        return values;
    }

    protected void execute(String sql) throws SQLException {
        try (Connection c = connect(); Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + plugin.getDataPath().resolve("terralix.db"));
    }

    protected void replace(String file, String from, String to) throws Exception {
        Path path = plugin.getDataPath().resolve(file);
        String text = Files.readString(path);
        assertTrue(text.contains(from), from);
        Files.writeString(path, text.replace(from, to));
    }

    protected static List<String> received(PlayerMock player) {
        List<String> messages = new ArrayList<>();
        Component next;
        while ((next = player.nextComponentMessage()) != null) {
            String text = PlainTextComponentSerializer.plainText().serialize(next);
            // Um placeholder que ninguém preencheu chega escrito. Só a explicação de um comando tem sinais assim.
            assertFalse(PLACEHOLDER.matcher(text).find() && !text.contains("/"), text);
            messages.add(text);
        }
        return messages;
    }

    /** O banco responde em outra thread: avança o servidor até a mensagem chegar. */
    protected List<String> receivedUntil(PlayerMock player, String expected) throws InterruptedException {
        List<String> messages = new ArrayList<>();
        for (int attempt = 0; attempt < 300; attempt++) {
            messages.addAll(received(player));
            if (messages.stream().anyMatch(message -> message.contains(expected))) {
                return messages;
            }
            server.getScheduler().performOneTick();
            Thread.sleep(5);
        }
        throw new AssertionError("Esperava \"" + expected + "\", chegou " + messages);
    }
}
