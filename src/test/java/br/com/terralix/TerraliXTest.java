package br.com.terralix;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.core.ModuleState;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class TerraliXTest extends PluginTest {

    @Test
    void iniciaECriaOsArquivos() {
        assertTrue(plugin.isEnabled());
        assertEquals(ModuleState.ACTIVE, plugin.moduleStates().get("backup"));
        for (String file : List.of("config.yml", "messages.yml", "terralix.db")) {
            assertTrue(Files.exists(plugin.getDataPath().resolve(file)), file);
        }
    }

    @Test
    void jogadorComumSoVeAAjuda() {
        PlayerMock player = server.addPlayer();

        player.performCommand("terreno ajuda");

        String text = String.join("\n", received(player));
        assertTrue(text.contains("/terreno criar"), text);
        assertFalse(text.contains("admin"), text);
        assertFalse(player.hasPermission("terralix.admin.reload"));
    }

    @Test
    void operadorVeOStatusECriaBackup() throws Exception {
        PlayerMock admin = admin();

        admin.performCommand("terreno admin status");
        List<String> status = receivedUntil(admin, "Módulo backup: ativo");
        assertTrue(String.join("\n", status).contains("estrutura 8"), status.toString());

        admin.performCommand("terreno admin backup");
        receivedUntil(admin, "Backup criado: backup-");
        try (var files = Files.list(plugin.getDataPath().resolve("backups"))) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void reloadAplicaMudancas() throws Exception {
        PlayerMock admin = admin();
        replace("config.yml", "backup: true", "backup: false");
        replace("messages.yml", "Configurações recarregadas.", "Pronto, <prefixo>!");

        admin.performCommand("terreno admin reload");

        assertEquals(ModuleState.DISABLED_BY_CONFIG, plugin.moduleStates().get("backup"));
        assertTrue(received(admin).getFirst().contains("Pronto, TerraliX"));
    }

    @Test
    void reloadComErroMantemTudoComoEstava() throws Exception {
        PlayerMock admin = admin();
        Path config = plugin.getDataPath().resolve("config.yml");
        for (String broken : List.of("modulos: [", "backup:\n  manter: -1\n")) {
            Files.writeString(config, broken);

            admin.performCommand("terreno admin reload");

            assertTrue(received(admin).getFirst().contains("Nada foi alterado"));
            assertEquals(20, plugin.settings().backup().keep());
            assertEquals(ModuleState.ACTIVE, plugin.moduleStates().get("backup"));
        }
    }

    @Test
    void todasAsPermissoesUsadasEstaoNoPluginYml() throws Exception {
        for (var field : br.com.terralix.commands.Permissions.class.getFields()) {
            String permission = (String) field.get(null);
            assertNotNull(server.getPluginManager().getPermission(permission), permission);
        }
    }

    @Test
    void falhaAoIniciarImpedeAEntrada() throws Exception {
        assertFalse(plugin.isLoginLocked());
        assertEquals(AsyncPlayerPreLoginEvent.Result.ALLOWED, tryToLogin());
        // Um UUID ilegível faz o carregamento dos terrenos falhar.
        try (Connection c = DriverManager.getConnection(
                "jdbc:sqlite:" + plugin.getDataPath().resolve("terralix.db"));
             Statement s = c.createStatement()) {
            s.execute("INSERT INTO claims (owner_uuid, world_uuid, min_x, min_z, max_x, max_z, name, created_at, "
                    + "last_activity_at) VALUES ('x', 'x', 0, 0, 1, 1, 'x', 1, 1)");
        }

        plugin.reload();

        assertEquals(ModuleState.FAILED, plugin.moduleStates().get("terrenos"));
        assertEquals(ModuleState.MISSING_DEPENDENCY, plugin.moduleStates().get("protecao"));
        assertEquals(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, tryToLogin());

        replace("config.yml", "bloquear-entrada-se-falhar: true", "bloquear-entrada-se-falhar: false");
        plugin.reload();
        assertEquals(AsyncPlayerPreLoginEvent.Result.ALLOWED, tryToLogin());
    }

    @Test
    void desligarAProtecaoNaConfiguracaoNaoImpedeAEntrada() throws Exception {
        replace("config.yml", "terrenos: true", "terrenos: false");

        plugin.reload();

        assertFalse(plugin.isLoginLocked());
        PlayerMock player = server.addPlayer();
        player.performCommand("terreno info");
        assertTrue(received(player).getFirst().contains("desativados"));
    }

    private AsyncPlayerPreLoginEvent.Result tryToLogin() throws Exception {
        AsyncPlayerPreLoginEvent event = new AsyncPlayerPreLoginEvent("Alguem",
                InetAddress.getLoopbackAddress(), new InetSocketAddress(0), UUID.randomUUID(), false,
                server.createProfile(UUID.randomUUID(), "Alguem"), "localhost", null);
        // O servidor real dispara este evento fora da thread principal.
        CompletableFuture.runAsync(() -> server.getPluginManager().callEvent(event)).join();
        return event.getLoginResult();
    }
}
