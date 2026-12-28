package br.com.terralix.claims;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentIteratorType;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** As regras e o voo do terreno de {@code owner}, de 0, 0 a 9, 9. */
class RulesTest extends PluginTest {

    private PlayerMock owner;
    private PlayerMock visitor;

    @BeforeEach
    void createClaim() throws Exception {
        owner = player("dona");
        createClaim(owner, 0, 0, 9, 9, "Casa");
        visitor = player("visita");
    }

    @SuppressWarnings("removal")
    private boolean hitDenied(Player attacker, Player target) {
        return cancelled(new EntityDamageByEntityEvent(attacker, target, EntityDamageEvent.DamageCause.ENTITY_ATTACK,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withCausingEntity(attacker).withDirectEntity(attacker).build(), 1));
    }

    @SuppressWarnings("removal")
    private boolean fallDenied(Player player) {
        return cancelled(new EntityDamageEvent(player, EntityDamageEvent.DamageCause.FALL,
                DamageSource.builder(DamageType.FALL).build(), 5));
    }

    private void set(String flag, String value, String expected) throws InterruptedException {
        run(owner, "terreno regras " + flag + " " + value, expected);
    }

    @Test
    void pvpPrecisaValerParaOsDois() throws Exception {
        visitor.teleport(block(5, 5).getLocation());
        assertFalse(hitDenied(owner, visitor));
        set("pvp", "nao", "Em Casa, não pode mais: Jogadores lutarem");
        assertTrue(String.join("", received(visitor)).contains("O PvP foi desligado em Casa"));
        assertTrue(hitDenied(owner, visitor));
        // De fora para dentro e de dentro para fora também não.
        visitor.teleport(block(12, 5).getLocation());
        assertTrue(hitDenied(owner, visitor));
        assertTrue(hitDenied(visitor, owner));
        owner.teleport(block(14, 5).getLocation());
        assertFalse(hitDenied(visitor, owner));

        plugin.reload();
        owner.teleport(block(5, 5).getLocation());
        assertTrue(hitDenied(visitor, owner));
        set("pvp", "padrao", "Em Casa, agora pode: Jogadores lutarem");
        assertFalse(hitDenied(visitor, owner));
        assertEquals(List.of(), query("SELECT flag FROM claim_flags"));
    }

    @Test
    void cadaRegraMudaOQueDescreve() throws Exception {
        Location inside = block(5, 5).getLocation();
        Location outside = block(20, 5).getLocation();
        Zombie zombie = world.spawn(inside, Zombie.class);
        assertFalse(cancelled(new CreatureSpawnEvent(zombie, CreatureSpawnEvent.SpawnReason.NATURAL)));
        set("monstros", "nao", "não pode mais");
        assertTrue(cancelled(new CreatureSpawnEvent(zombie, CreatureSpawnEvent.SpawnReason.NATURAL)));
        assertFalse(cancelled(new CreatureSpawnEvent(zombie, CreatureSpawnEvent.SpawnReason.SPAWNER)));

        assertFalse(cancelled(new LeavesDecayEvent(inside.getBlock())));
        set("folhas", "nao", "não pode mais");
        assertTrue(cancelled(new LeavesDecayEvent(inside.getBlock())));
        assertFalse(cancelled(new LeavesDecayEvent(outside.getBlock())));

        assertFalse(cancelled(new FoodLevelChangeEvent(owner, owner.getFoodLevel() - 1, null)));
        set("fome", "nao", "não pode mais");
        assertTrue(cancelled(new FoodLevelChangeEvent(owner, owner.getFoodLevel() - 1, null)));

        assertFalse(fallDenied(owner));
        set("queda", "nao", "não pode mais");
        assertTrue(fallDenied(owner));

        assertFalse(cancelled(new PlayerTeleportEvent(visitor, outside, inside, TeleportCause.ENDER_PEARL)));
        set("perolas", "nao", "não pode mais");
        assertTrue(cancelled(new PlayerTeleportEvent(visitor, outside, inside, TeleportCause.ENDER_PEARL)));
        assertFalse(cancelled(new PlayerTeleportEvent(owner, outside, inside, TeleportCause.ENDER_PEARL)));
    }

    @Test
    void fogoSoSeEspalhaOndeODonoDeixa() throws Exception {
        assertTrue(cancelled(new BlockIgniteEvent(block(5, 5), BlockIgniteEvent.IgniteCause.SPREAD, block(5, 6))));
        set("fogo", "sim", "agora pode: Fogo se espalhar");
        assertFalse(cancelled(new BlockIgniteEvent(block(5, 5), BlockIgniteEvent.IgniteCause.SPREAD, block(5, 6))));
        // A liberação de um terreno não vale para o do vizinho.
        createClaim(visitor, 20, 0, 29, 9, "Vizinho");
        assertTrue(cancelled(new BlockIgniteEvent(block(25, 5), BlockIgniteEvent.IgniteCause.SPREAD, block(25, 6))));
    }

    @Test
    void soQuemAdministraMudaEAAdministracaoPodeFixar() throws Exception {
        PlayerMock member = join(owner, "membro");
        String list = say(member, "terreno regras");
        assertTrue(list.contains("O que pode acontecer em Casa"), list);
        assertTrue(list.contains("[sim] Jogadores lutarem"), list);
        assertTrue(list.contains("[não] Explosões quebrarem blocos"), list);
        assertTrue(list.contains("Só o dono e os administradores"), list);
        assertTrue(say(member, "terreno regras pvp nao").contains("Seu cargo"));
        visitor.teleport(block(5, 5).getLocation());
        assertFalse(say(visitor, "terreno regras").contains("[sim]"));

        set("pvp", "nao", "não pode mais");
        assertTrue(say(owner, "terreno regras").contains("Jogadores lutarem (mudada"));
        configure("regras.travadas", List.of("pvp"));
        assertFalse(hitDenied(owner, visitor));
        assertTrue(say(owner, "terreno regras pvp nao").contains("A administração fixou"));
        assertTrue(say(owner, "terreno regras").contains("Jogadores lutarem (fixa)"));
        assertTrue(say(owner, "terreno regras fogo talvez").contains("/terreno regras fogo"));
    }

    /** O texto que aparece ao passar o mouse não pode mostrar um marcador sem valor. */
    @Test
    void explicacoesAparecemAoPassarOMouse() {
        received(owner);
        for (String command : List.of("terreno regras", "terreno quem", "terreno saldo")) {
            owner.performCommand(command);
            List<String> tips = new ArrayList<>();
            Component line;
            while ((line = owner.nextComponentMessage()) != null) {
                line.iterator(ComponentIteratorType.DEPTH_FIRST).forEachRemaining(part -> {
                    if (part.hoverEvent() != null && part.hoverEvent().value() instanceof Component text) {
                        tips.add(PlainTextComponentSerializer.plainText().serialize(text));
                    }
                });
            }
            assertFalse(tips.isEmpty(), command);
            assertTrue(tips.stream().noneMatch(tip -> tip.contains("<")), tips.toString());
            if (command.endsWith("regras")) {
                assertTrue(tips.contains("Queima blocos e passa de um para outro. Um lugar alugado fica sempre protegido.\n"
                        + "Clique para mudar"), tips.toString());
            }
        }
    }

    // Voo

    @Test
    void voaSoNosTerrenosDoNivelCerto() throws Exception {
        assertTrue(say(owner, "terreno voar").contains("libera o voo no nível Cidade"));
        assertFalse(owner.getAllowFlight());
        execute("UPDATE claims SET level = 3");
        plugin.reload();
        settle();
        run(owner, "terreno voar", "Voo ligado");
        settle();
        assertTrue(owner.getAllowFlight());
        owner.setFlying(true);

        visitor.teleport(block(5, 5).getLocation());
        assertTrue(say(visitor, "terreno voar").contains("só voa nos terrenos de que faz parte"));

        // Sair do terreno voando não machuca, mas só uma vez.
        owner.teleport(block(20, 5).getLocation().add(0, 30, 0));
        settle();
        assertFalse(owner.getAllowFlight());
        assertFalse(owner.isFlying());
        assertTrue(fallDenied(owner));
        assertFalse(fallDenied(owner));

        owner.teleport(block(5, 5).getLocation());
        settle();
        assertTrue(owner.getAllowFlight());
        run(owner, "terreno voar", "Voo desligado");
        settle();
        assertFalse(owner.getAllowFlight());
    }

    @Test
    void vooNaoMexeNoModoCriativo() throws Exception {
        execute("UPDATE claims SET level = 3");
        plugin.reload();
        settle();
        run(owner, "terreno voar", "Voo ligado");
        settle();
        owner.setGameMode(GameMode.CREATIVE);
        settle();
        owner.setAllowFlight(true);
        owner.teleport(block(20, 5).getLocation());
        settle();
        assertTrue(owner.getAllowFlight());
    }

    // Quem tem acesso

    @Test
    void quemMostraCadaCargoEOsBloqueados() throws Exception {
        PlayerMock admin = join(owner, "administrador");
        PlayerMock builder = join(owner, "construtor");
        run(owner, "terreno bloquear " + visitor.getName(), "visita");
        String list = say(owner, "terreno quem");
        assertTrue(list.contains("Quem tem acesso a Casa (3)"), list);
        assertTrue(list.contains("★ dono: dona") || list.toLowerCase().contains("dono: dona"), list);
        assertTrue(list.contains(": " + admin.getName()), list);
        assertTrue(list.contains(": " + builder.getName()), list);
        assertTrue(list.contains("Não entram: visita"), list);
        assertTrue(list.toLowerCase().contains("ninguém ainda como moderador, membro"), list);
        assertTrue(list.contains("[Convidar]"), list);

        String asBuilder = say(builder, "terreno quem");
        assertFalse(asBuilder.contains("[Convidar]"), asBuilder);
        visitor.teleport(block(5, 5).getLocation());
        assertFalse(say(visitor, "terreno quem").contains("Quem tem acesso"));
    }

    @Test
    void quemMostraOLugarRestrito() throws Exception {
        PlayerMock builder = join(owner, "construtor");
        owner.performCommand("terreno sub criar Cofre");
        select(owner, 1, 1, 6, 6);
        receivedUntil(owner, "Subterreno Cofre criado");
        owner.teleport(block(3, 3).getLocation());
        run(owner, "terreno sub restrito sim", "Cofre");
        String list = say(owner, "terreno quem");
        assertTrue(list.contains("Cofre, um lugar restrito de Casa"), list);
        assertFalse(list.contains(builder.getName()), list);
        run(owner, "terreno sub autorizar " + builder.getName(), builder.getName());
        list = say(owner, "terreno quem");
        assertTrue(list.contains("Autorizados aqui: " + builder.getName()), list);
    }
}
