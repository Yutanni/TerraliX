package br.com.terralix.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** Os arquivos têm o formato que o GriefPrevention 16.18 grava. */
class ImportTest extends PluginTest {

    private static final String COMMAND = "terreno admin importar griefprevention";

    private PlayerMock admin;
    private PlayerMock owner;
    private PlayerMock builder;
    private PlayerMock guest;
    private Path folder;

    @BeforeEach
    void prepare() throws Exception {
        admin = admin();
        owner = player("dona");
        builder = player("obreira");
        guest = player("visita");
        folder = plugin.getDataPath().resolveSibling("GriefPreventionData");
    }

    private void claim(int id, String where, String owner, String lists, int parent) throws IOException {
        String[] box = where.split(" ");
        Files.createDirectories(folder.resolve("ClaimData"));
        Files.writeString(folder.resolve("ClaimData").resolve(id + ".yml"), "Lesser Boundary Corner: " + box[0] + ";" + box[1]
                + ";40;" + box[2] + "\nGreater Boundary Corner: " + box[0] + ";" + box[3] + ";319;" + box[4] + "\nOwner: '"
                + owner + "'\n" + lists + "Parent Claim ID: " + parent + "\ninheritNothing: false\n");
    }

    private void blocks(UUID player, int accrued, int bonus) throws IOException {
        Files.createDirectories(folder.resolve("PlayerData"));
        Files.writeString(folder.resolve("PlayerData").resolve(player.toString()), "\n" + accrued + "\n" + bonus + "\n\n");
    }

    private static String list(String key, String... people) {
        StringBuilder text = new StringBuilder(key + ":\n");
        for (String person : people) {
            text.append("- ").append(person).append('\n');
        }
        return people.length == 0 ? key + ": []\n" : text.toString();
    }

    private void writeAll() throws IOException {
        String id = owner.getUniqueId().toString();
        claim(3, "world 0 0 99 49", id, list("Builders", builder.getUniqueId().toString()) + list("Containers")
                + list("Accessors", guest.getUniqueId().toString(), "'[grupo.vip]'") + list("Managers", builder.getUniqueId().toString()), -1);
        claim(4, "world 10 10 19 19", "", list("Builders") + list("Containers", "public"), 3);
        claim(5, "world 200 0 220 20", "", list("Builders"), -1);
        claim(6, "sumiu 300 0 320 20", id, list("Builders"), -1);
        claim(7, "world 500 500 520 520", id, list("Builders"), -1);
        claim(8, "world 0 0 5 5", id, list("Builders"), 99);
        Files.writeString(folder.resolve("ClaimData/9.yml"), "Owner: [quebrado");
        Files.writeString(folder.resolve("ClaimData/_nextClaimID"), "10");
        blocks(owner.getUniqueId(), 6000, 2000);
        blocks(guest.getUniqueId(), 100, 0);
    }

    @Test
    void mostraAntesEImportaDepois() throws Exception {
        createClaim(guest, 500, 500, 510, 510, "Ocupado");
        writeAll();
        received(admin);
        admin.performCommand(COMMAND);
        String plan = String.join("\n", receivedUntil(admin, "[Importar]"));
        assertTrue(plan.contains("Terrenos: 1, com 1 subterreno(s) e 2 permissão(ões)"), plan);
        assertTrue(plan.contains("1 jogador(es) recebem 5.000 blocos"), plan);
        assertTrue(plan.contains("1 terreno(s) da administração"), plan);
        assertTrue(plan.contains("1 em mundo que não está carregado"), plan);
        assertTrue(plan.contains("1 em cima de um terreno"), plan);
        assertTrue(plan.contains("#7 em world (500, 500)"), plan);
        assertTrue(plan.contains("1 parte(s) de um terreno que não foi encontrado"), plan);
        assertTrue(plan.contains("1 permissão(ões) eram de grupos"), plan);
        assertTrue(plan.contains("Não consegui ler: 9.yml"), plan);
        assertEquals(List.of("1"), query("SELECT COUNT(*) FROM claims"));

        run(admin, COMMAND + " confirmar", "tire o GriefPrevention");
        settle();
        assertEquals(List.of("Terreno 1 5000"), query("SELECT name || ' ' || ((max_x - min_x + 1) * (max_z - min_z + 1)) FROM claims "
                + "WHERE owner_uuid = '" + owner.getUniqueId() + "'"));
        assertEquals(List.of("MODERATOR"), query("SELECT role FROM claim_members WHERE player_uuid = '" + builder.getUniqueId() + "'"));
        assertEquals(List.of("MEMBER"), query("SELECT role FROM claim_members WHERE player_uuid = '" + guest.getUniqueId() + "'"));
        PlayerMock stranger = player("estranha");
        // 50 fica fora do subterreno e 15, dentro.
        assertTrue(breaks(builder, 50));
        assertFalse(breaks(guest, 50));
        assertTrue(uses(guest, Material.OAK_DOOR, 50));
        assertFalse(uses(guest, Material.CHEST, 50));
        assertTrue(uses(guest, Material.CHEST, 15));
        assertTrue(uses(stranger, Material.CHEST, 15));
        assertFalse(uses(stranger, Material.CHEST, 50));
        assertFalse(uses(stranger, Material.OAK_DOOR, 50));
        assertFalse(breaks(stranger, 15));
        assertTrue(say(owner, "terreno saldo").contains("de 8.000 em uso"));

        run(admin, COMMAND, "Não há nada novo");
        assertTrue(say(admin, COMMAND + " confirmar").contains("Não há nada para confirmar"));
    }

    private boolean breaks(PlayerMock player, int x) {
        return !cancelled(new BlockBreakEvent(block(x, 15), player));
    }

    private boolean uses(PlayerMock player, Material material, int x) {
        block(x, 15).setType(material);
        return click(player, Action.RIGHT_CLICK_BLOCK, block(x, 15)).useInteractedBlock() != Event.Result.DENY;
    }

    @Test
    void semArquivosExplicaOMotivo() {
        assertTrue(say(admin, COMMAND).contains("Não achei os arquivos"));
        assertFalse(say(owner, COMMAND).contains("arquivos"));
    }
}
