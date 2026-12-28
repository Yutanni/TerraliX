package br.com.terralix.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import br.com.terralix.TestPlugin;
import br.com.terralix.config.ConfigException;
import br.com.terralix.economy.FakeEconomy;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.chat.SignedMessage;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class MenuTest extends PluginTest {

    /** Um placeholder que ninguém preencheu fica escrito como estava no menus.yml. */
    private static final Pattern PLACEHOLDER = Pattern.compile("</?[a-z#][a-z0-9-]*>");

    private FakeEconomy economy;
    private PlayerMock ana;
    private PlayerMock bia;

    @BeforeEach
    void prepare() throws Exception {
        economy = ((TestPlugin) plugin).economy;
        ana = player("ana");
        bia = player("bia");
        // O MockBukkit diz que todo inventário sem dono fica em 0, 0. Um terreno ali barraria os menus.
        createClaim(ana, 100, 100, 119, 119, "Vila");
        received(ana);
    }

    @AfterEach
    void menusNaoMostramPlaceholders() {
        for (PlayerMock player : List.of(ana, bia)) {
            if (view(player) != null) {
                check(player);
            }
        }
    }

    private static View view(PlayerMock player) {
        return player.getOpenInventory().getTopInventory() != null
                && player.getOpenInventory().getTopInventory().getHolder() instanceof View view ? view : null;
    }

    private static String plain(Component text) {
        return PlainTextComponentSerializer.plainText().serialize(text);
    }

    private static String title(PlayerMock player) {
        return plain(player.getOpenInventory().title());
    }

    private static String name(ItemStack item) {
        return plain(item.getItemMeta().displayName());
    }

    private static List<String> lore(ItemStack item) {
        return item.getItemMeta().hasLore() ? item.getItemMeta().lore().stream().map(MenuTest::plain).toList() : List.of();
    }

    private void check(PlayerMock player) {
        View view = view(player);
        List<String> texts = new ArrayList<>(List.of(title(player)));
        for (ItemStack item : view.getInventory()) {
            if (item != null) {
                texts.add(name(item));
                texts.addAll(lore(item));
            }
        }
        for (String text : texts) {
            Matcher left = PLACEHOLDER.matcher(text);
            assertFalse(left.find(), view.screen.id() + ": " + text);
        }
    }

    private void open(PlayerMock player) throws InterruptedException {
        player.performCommand("terreno");
        settle();
        assertScreen(player, "principal");
    }

    private void assertScreen(PlayerMock player, String id) {
        assertNotNull(view(player), "Nenhum menu aberto, esperava " + id + "; chegou " + received(player));
        check(player);
        assertEquals(id, view(player).screen.id());
    }

    private static int slot(PlayerMock player, String button) {
        List<String> names = new ArrayList<>();
        for (int slot = 0; slot < view(player).getInventory().getSize(); slot++) {
            ItemStack item = view(player).getInventory().getItem(slot);
            if (item != null) {
                if (name(item).startsWith(button)) {
                    return slot;
                }
                names.add(name(item));
            }
        }
        throw new AssertionError(view(player).screen.id() + " não tem " + button + ": " + names);
    }

    private InventoryClickEvent press(PlayerMock player, String button, ClickType type) throws InterruptedException {
        // Cliques rápidos demais são ignorados.
        Thread.sleep(125);
        InventoryView open = player.getOpenInventory();
        InventoryClickEvent event = new InventoryClickEvent(open, InventoryType.SlotType.CONTAINER, slot(player, button),
                type, InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(event);
        assertTrue(event.isCancelled());
        settle();
        if (view(player) != null) {
            check(player);
        }
        return event;
    }

    private void press(PlayerMock player, String button) throws InterruptedException {
        press(player, button, ClickType.LEFT);
    }

    /** Aperta cada botão e confere o menu a que ele levou. */
    private void go(PlayerMock player, String button, String screen) throws InterruptedException {
        press(player, button);
        assertScreen(player, screen);
    }

    private void answer(PlayerMock player, String text) throws InterruptedException {
        assertNull(view(player));
        AsyncChatEvent event = new AsyncChatEvent(false, player, Set.of(player), (source, name, message, viewer) -> message,
                Component.text(text), Component.text(text), SignedMessage.system(text, Component.text(text)));
        server.getPluginManager().callEvent(event);
        assertTrue(event.isCancelled());
        settle();
        // O menu mostra o resultado um pouco depois do comando.
        settle();
    }

    private ItemStack item(PlayerMock player, String button) {
        return view(player).getInventory().getItem(slot(player, button));
    }

    @Test
    void cliquesNaoMexemNosItens() throws Exception {
        open(ana);
        ItemStack before = item(ana, "Homes").clone();
        InventoryView open = ana.getOpenInventory();
        ana.getInventory().setItem(9, new ItemStack(Material.DIAMOND));
        int own = open.getTopInventory().getSize();
        for (ClickType type : List.of(ClickType.SHIFT_LEFT, ClickType.NUMBER_KEY, ClickType.DROP, ClickType.DOUBLE_CLICK,
                ClickType.SWAP_OFFHAND)) {
            for (int slot : new int[] {0, own}) {
                assertTrue(cancelled(new InventoryClickEvent(open, InventoryType.SlotType.CONTAINER, slot, type,
                        InventoryAction.MOVE_TO_OTHER_INVENTORY)), type + " em " + slot);
            }
        }
        assertTrue(cancelled(new InventoryDragEvent(open, null, new ItemStack(Material.DIAMOND), false,
                Map.of(0, new ItemStack(Material.DIAMOND)))));
        assertEquals(before, item(ana, "Homes"));
    }

    @Test
    void voltaPorOndeVeio() throws Exception {
        open(ana);
        go(ana, "Meus terrenos", "meus-terrenos");
        go(ana, "Vila", "terreno");
        go(ana, "Cor dos limites", "cores");
        go(ana, "Voltar", "terreno");
        go(ana, "Voltar", "meus-terrenos");
        go(ana, "Voltar", "principal");
        press(ana, "Voltar");
        assertNull(view(ana));
    }

    @Test
    void perguntaNoChatMudaONome() throws Exception {
        open(ana);
        go(ana, "Vila", "terreno");
        press(ana, "Mudar o nome");
        assertTrue(String.join("\n", received(ana)).contains("novo nome"));
        answer(ana, "Vila Velha");
        assertScreen(ana, "terreno");
        assertEquals(List.of("Vila Velha"), query("SELECT name FROM claims"));
        assertEquals("Vila Velha", name(item(ana, "Vila")));
        assertEquals("Vila Velha", title(ana));

        press(ana, "Mudar o nome");
        answer(ana, "cancelar");
        assertScreen(ana, "terreno");
        assertEquals(List.of("Vila Velha"), query("SELECT name FROM claims"));
    }

    @Test
    void excluirPedeConfirmacao() throws Exception {
        open(ana);
        go(ana, "Meus terrenos", "meus-terrenos");
        go(ana, "Vila", "terreno");
        go(ana, "Excluir", "confirmar");
        go(ana, "Não", "terreno");
        assertEquals(1, query("SELECT id FROM claims WHERE abandoned_at IS NULL").size());
        go(ana, "Excluir", "confirmar");
        press(ana, "Sim");
        settle();
        // O terreno sumiu, então o menu dele voltou sozinho para o anterior.
        assertScreen(ana, "meus-terrenos");
        assertTrue(query("SELECT id FROM claims").isEmpty());
        assertEquals("Você ainda não tem terrenos", name(item(ana, "Você")));
    }

    @Test
    void membrosPermissoesEConvites() throws Exception {
        open(ana);
        go(ana, "Gerenciar membros", "membros");
        go(ana, "Convidar alguém", "jogadores");
        go(ana, "bia", "cargos");
        go(ana, "Construtor", "membros");
        settle();
        check(ana);
        assertTrue(lore(item(ana, "bia")).getFirst().contains("sem resposta"));

        open(bia);
        go(bia, "Convites", "convites");
        press(bia, "Vila");
        settle();
        go(bia, "Voltar", "principal");

        go(ana, "Voltar", "principal");
        go(ana, "Gerenciar membros", "membros");
        go(ana, "bia", "membro");
        press(ana, "Rebaixar");
        settle();
        assertEquals(List.of("MEMBER"), query("SELECT role FROM claim_members"));
        go(ana, "Permissões dele", "permissoes-de");
        press(ana, "Baús", ClickType.LEFT);
        settle();
        assertTrue(lore(item(ana, "Baús")).get(1).contains("regra própria"));
        press(ana, "Baús", ClickType.SHIFT_LEFT);
        settle();
        assertTrue(lore(item(ana, "Baús")).get(1).contains("padrão"));
        press(ana, "Baús", ClickType.RIGHT);
        settle();
        go(ana, "Voltar", "membro");
        go(ana, "Voltar", "membros");
        go(ana, "Voltar", "principal");
        go(ana, "Permissões", "permissoes");
        assertEquals("bia", name(item(ana, "bia")));
        go(ana, "Visitante", "permissoes-de");
        go(ana, "Voltar", "permissoes");
        go(ana, "Voltar", "principal");
        go(ana, "Gerenciar membros", "membros");
        go(ana, "bia", "membro");
        go(ana, "Remover do terreno", "confirmar");
        press(ana, "Sim");
        settle();
        assertScreen(ana, "membros");
        assertTrue(query("SELECT role FROM claim_members").isEmpty());
        go(ana, "Convidar alguém", "jogadores");
        press(ana, "Digitar um nome");
        answer(ana, "bia");
        assertScreen(ana, "cargos");
        go(ana, "Voltar", "membros");
    }

    @Test
    void terrenoCompleto() throws Exception {
        execute("UPDATE claims SET level = 4");
        plugin.reload();
        settle();
        PlayerMock caio = player("caio");
        createClaim(caio, 160, 160, 179, 179, "Porto");
        run(caio, "terreno acesso publico", "Visitas a Porto");
        economy.set(ana.getUniqueId(), 5000);
        economy.set(bia.getUniqueId(), 5000);
        ana.teleport(new Location(world, 105, 5, 105));
        open(ana);
        go(ana, "Vila", "terreno");
        assertEquals("Nível Reino", name(item(ana, "Nível")));
        go(ana, "Cor dos limites", "cores");
        press(ana, "azul-claro");
        go(ana, "Voltar", "terreno");
        settle();
        assertEquals(List.of("azul-claro"), query("SELECT color FROM claims WHERE name = 'Vila'"));
        go(ana, "Comprar espaço", "loja");
        go(ana, "+1000 blocos no seu saldo", "confirmar");
        press(ana, "Sim");
        settle();
        assertEquals(1000, economy.balance(ana.getUniqueId()));
        assertScreen(ana, "loja");
        assertTrue(lore(item(ana, "+1000 blocos")).contains("Já comprado: 1000 de 50000"));
        economy.set(ana.getUniqueId(), 5000);
        go(ana, "Voltar", "terreno");
        go(ana, "Regras", "regras");
        press(ana, "Jogadores lutarem");
        settle();
        assertTrue(lore(item(ana, "Jogadores lutarem")).contains("Aqui pode: não"));
        press(ana, "Jogadores lutarem", ClickType.RIGHT);
        settle();
        assertEquals(List.of(), query("SELECT flag FROM claim_flags"));
        go(ana, "Voltar", "terreno");
        press(ana, "Chat do terreno");
        assertTrue(lore(item(ana, "Chat do terreno")).contains("Ligado: sim"));
        press(ana, "Chat do terreno");
        assertTrue(lore(item(ana, "Chat do terreno")).contains("Ligado: não"));
        go(ana, "Cofre", "cofre");
        press(ana, "Depositar");
        answer(ana, "1200");
        receivedUntil(ana, "Você guardou $1200");
        open(ana);
        go(ana, "Vila", "terreno");
        go(ana, "Cofre", "cofre");
        assertEquals("$1200", name(item(ana, "$")));
        assertTrue(lore(item(ana, "+ $1200")).contains("ana"));
        press(ana, "Retirar");
        answer(ana, "1200");
        receivedUntil(ana, "Você tirou $1200");
        settle();
        open(ana);
        go(ana, "Vila", "terreno");
        press(ana, "Voar");
        settle();
        assertTrue(lore(item(ana, "Voar")).contains("Ligado: sim"));
        go(ana, "Portais", "portais");
        press(ana, "Criar portal");
        answer(ana, "Porto");
        assertScreen(ana, "portais");
        assertEquals("Porto", name(item(ana, "Porto")));
        press(ana, "Remover");
        settle();
        go(ana, "Voltar", "terreno");
        go(ana, "Visitação", "visitacao");
        press(ana, "Quem pode entrar");
        press(ana, "Categoria");
        press(ana, "Boas-vindas");
        answer(ana, "Olá, visitante!");
        assertScreen(ana, "visitacao");
        assertTrue(lore(item(ana, "Boas-vindas")).contains("Olá, visitante!"));
        press(ana, "Ponto de chegada");
        go(ana, "Bloqueados", "bloqueados");
        go(ana, "Bloquear alguém", "jogadores");
        press(ana, "caio");
        settle();
        assertScreen(ana, "bloqueados");
        press(ana, "caio");
        settle();
        go(ana, "Voltar", "visitacao");
        go(ana, "Convidados", "convidados");
        go(ana, "Voltar", "visitacao");
        go(ana, "Livro de visitantes", "visitantes");
        go(ana, "Voltar", "visitacao");
        go(ana, "Avaliações", "avaliacoes");
        go(ana, "Voltar", "visitacao");
        go(ana, "Voltar", "terreno");
        go(ana, "Histórico", "historico");
        press(ana, "Mostrar: todos");
        assertEquals("Mostrar: blocos quebrados", name(item(ana, "Mostrar")));
        go(ana, "Voltar", "terreno");
        go(ana, "Anunciar", "confirmar");
        go(ana, "Não", "terreno");
        go(ana, "Transferir", "jogadores");
        go(ana, "bia", "confirmar");
        go(ana, "Não", "terreno");
    }

    @Test
    void subterrenosEAlugueis() throws Exception {
        economy.set(bia.getUniqueId(), 1000);
        ana.performCommand("terreno sub criar Loja");
        select(ana, 102, 102, 106, 106);
        receivedUntil(ana, "Subterreno Loja criado");
        open(ana);
        go(ana, "Vila", "terreno");
        go(ana, "Subterrenos", "subterrenos");
        go(ana, "Loja", "subterreno");
        press(ana, "Restrito");
        settle();
        assertTrue(lore(item(ana, "Restrito")).getLast().contains("sim"));
        press(ana, "Altura");
        answer(ana, "0 20");
        assertTrue(lore(item(ana, "Altura")).getLast().contains("0 até 20"));
        go(ana, "Pôr para alugar", "condicoes-aluguel");
        press(ana, "Oferecer para todos");
        answer(ana, "100 7d 4 50");
        press(ana, "Animais");
        settle();
        assertTrue(lore(item(ana, "Animais")).getFirst().contains("negado"));
        press(ana, "Regras");
        answer(ana, "Sem barulho");
        assertTrue(lore(item(ana, "Regras")).contains("Sem barulho"));
        go(ana, "Voltar", "subterreno");
        go(ana, "Permissões daqui", "permissoes");
        go(ana, "Voltar", "subterreno");

        open(bia);
        go(bia, "Aluguéis", "alugueis");
        go(bia, "Lugares para alugar", "para-alugar");
        go(bia, "Vila/Loja", "contrato");
        assertTrue(lore(item(bia, "Condições")).contains("Sem barulho"));
        go(bia, "Alugar", "confirmar");
        press(bia, "Sim");
        settle();
        assertEquals(850, economy.balance(bia.getUniqueId()));
        assertScreen(bia, "contrato");
        go(bia, "Voltar", "para-alugar");
        go(bia, "Voltar", "alugueis");
        go(bia, "Vila/Loja", "contrato");
        go(bia, "Pagar", "confirmar");
        press(bia, "Sim");
        settle();
        assertEquals(750, economy.balance(bia.getUniqueId()));
        press(bia, "Continuar sozinho");
        settle();
        assertTrue(lore(item(bia, "Continuar sozinho")).stream().anyMatch(line -> line.contains("Agora: ligado")));
        go(bia, "Encerrar o contrato", "confirmar");
        press(bia, "Sim");
        settle();
        assertEquals(List.of("CLOSING"), query("SELECT status FROM rental_contracts"));
        go(bia, "Já retirei tudo", "confirmar");
        press(bia, "Sim");
        settle();
        assertEquals(List.of("CANCELLED"), query("SELECT status FROM rental_contracts"));
    }

    private void confirm(PlayerMock player, String button) throws InterruptedException {
        go(player, button, "confirmar");
        press(player, "Sim");
        settle();
    }

    @Test
    void venderEComprarNaImobiliaria() throws Exception {
        economy.set(ana.getUniqueId(), 1000);
        economy.set(bia.getUniqueId(), 2000);
        open(ana);
        go(ana, "Imobiliária", "imobiliaria");
        go(ana, "Vender um terreno", "anuncio");
        press(ana, "Preço: -");
        answer(ana, "500");
        press(ana, "Título: -");
        answer(ana, "Casa do lago");
        press(ana, "Descrição");
        answer(ana, "Vista para a água");
        press(ana, "Categoria: Residencial");
        settle();
        press(ana, "Aceitar propostas: sim");
        settle();
        assertTrue(name(item(ana, "Aceitar propostas")).endsWith("não"));
        press(ana, "Aceitar propostas: não");
        settle();
        press(ana, "Vender em parcelas");
        answer(ana, "20 4 7 10");
        assertTrue(lore(item(ana, "Vender em parcelas")).contains("Agora: $100 e 4 de $110"));
        confirm(ana, "Destaque: não");
        assertEquals(500, economy.balance(ana.getUniqueId()));
        assertScreen(ana, "anuncio");
        go(ana, "Voltar", "imobiliaria");
        go(ana, "Meus anúncios", "meus-anuncios");
        go(ana, "Casa do lago", "imovel");
        go(ana, "Mudar o anúncio", "anuncio");

        open(bia);
        go(bia, "Imobiliária", "imobiliaria");
        go(bia, "À venda", "imoveis");
        press(bia, "Ordem: mais novos");
        press(bia, "Categoria: todos");
        press(bia, "Nada à venda agora");
        press(bia, "Categoria: Residencial");
        press(bia, "Procurar");
        answer(bia, "lago");
        press(bia, "Casa do lago", ClickType.SHIFT_LEFT);
        settle();
        go(bia, "Casa do lago", "imovel");
        assertTrue(lore(item(bia, "Casa do lago")).contains("Vista para a água"));
        press(bia, "Fazer uma proposta");
        answer(bia, "400");
        go(bia, "Voltar", "imoveis");
        go(bia, "Voltar", "imobiliaria");
        go(bia, "Favoritos", "imoveis-favoritos");
        go(bia, "Voltar", "imobiliaria");
        go(bia, "Propostas", "propostas");
        assertTrue(lore(item(bia, "$400 por Casa do lago")).contains("Esperando a resposta do outro lado."));

        open(ana);
        go(ana, "Imobiliária", "imobiliaria");
        go(ana, "Propostas", "propostas");
        press(ana, "$400 por Casa do lago", ClickType.SHIFT_LEFT);
        answer(ana, "450");
        confirm(bia, "$450 por Casa do lago");

        assertEquals(1550, economy.balance(bia.getUniqueId()));
        assertEquals(950, economy.balance(ana.getUniqueId()));
        go(bia, "Voltar", "imobiliaria");
        go(bia, "Negócios fechados", "negocios");
        assertTrue(lore(item(bia, "Vila -$450")).contains("Tipo: Proposta aceita"));
    }

    @Test
    void leilaoEParcelasPelosMenus() throws Exception {
        economy.set(bia.getUniqueId(), 2000);
        open(ana);
        go(ana, "Vila", "terreno");
        go(ana, "Vender", "anuncio");
        press(ana, "Leiloar");
        answer(ana, "100 1d");
        press(ana, "Sim");
        settle();
        assertScreen(ana, "anuncio");
        press(ana, "Cancelar o leilão");
        settle();
        press(ana, "Leiloar");
        answer(ana, "100 1d");
        press(ana, "Sim");
        settle();

        open(bia);
        go(bia, "Imobiliária", "imobiliaria");
        go(bia, "Leilões", "imoveis");
        go(bia, "Vila", "imovel");
        press(bia, "Dar um lance");
        answer(bia, "300");
        press(bia, "Sim");
        settle();
        assertEquals(1700, economy.balance(bia.getUniqueId()));
        assertTrue(lore(item(bia, "Leilão")).contains("Lance atual: $100, de bia"));
        press(bia, "Dar um lance");
        answer(bia, "400");
        press(bia, "Sim");
        settle();
        assertEquals(1600, economy.balance(bia.getUniqueId()));
        execute("UPDATE property_auctions SET ends_at = 1");
        plugin.reload();
        settle();
        server.getScheduler().performTicks(40);
        settle();
        assertEquals(1900, economy.balance(bia.getUniqueId()));

        // Agora bia vende de volta, em parcelas.
        economy.set(ana.getUniqueId(), 1000);
        for (String command : List.of("vender 1000", "parcelar 20 4 7")) {
            bia.teleport(block(100, 100).getLocation());
            bia.performCommand("terreno imobiliaria " + command);
            settle();
        }
        open(ana);
        go(ana, "Imobiliária", "imobiliaria");
        go(ana, "À venda", "imoveis");
        go(ana, "Vila", "imovel");
        confirm(ana, "Comprar em parcelas");
        assertEquals(800, economy.balance(ana.getUniqueId()));
        open(ana);
        go(ana, "Imobiliária", "imobiliaria");
        go(ana, "Parcelas", "parcelas");
        confirm(ana, "Vila");
        assertTrue(lore(item(ana, "Vila")).contains("Pagas: 1 de 4"));
        press(ana, "Vila", ClickType.RIGHT);
        press(ana, "Sim");
        settle();
        assertEquals(0, economy.balance(ana.getUniqueId()));
        assertEquals(List.of("PAID"), query("SELECT status FROM property_financings"));
    }

    @Test
    void homesETeleportes() throws Exception {
        open(ana);
        go(ana, "Homes", "homes");
        press(ana, "Criar home");
        answer(ana, "casa");
        assertScreen(ana, "homes");
        press(ana, "★ casa", ClickType.RIGHT);
        assertScreen(ana, "home");
        press(ana, "Descrição");
        answer(ana, "Perto do rio");
        assertTrue(lore(item(ana, "Ir")).contains("Perto do rio"));
        go(ana, "Dividir com um amigo", "jogadores");
        press(ana, "bia");
        assertScreen(ana, "home");
        press(ana, "Mudar o nome");
        answer(ana, "rio");
        assertScreen(ana, "homes");
        press(ana, "★ rio", ClickType.RIGHT);
        go(ana, "Trazer para cá", "confirmar");
        press(ana, "Sim");
        assertScreen(ana, "home");

        open(bia);
        go(bia, "Homes", "homes");
        go(bia, "Homes de amigos", "homes-amigos");
        assertEquals("rio de ana", name(item(bia, "rio")));

        go(ana, "Excluir", "confirmar");
        press(ana, "Sim");
        settle();
        assertScreen(ana, "homes");
        assertTrue(query("SELECT name FROM homes").isEmpty());

        run(admin(), "warpadmin criar spawn", "criado");
        open(ana);
        go(ana, "Teleportes", "teleportes");
        go(ana, "Warps", "warps");
        assertEquals("spawn", name(item(ana, "spawn")));
        go(ana, "Voltar", "teleportes");
        press(ana, "Receber pedidos");
        settle();
        assertTrue(lore(item(ana, "Receber pedidos")).getLast().contains("desligado"));
        press(ana, "Receber pedidos");
        settle();
        go(ana, "Pessoas bloqueadas", "tpa-bloqueados");
        go(ana, "Voltar", "teleportes");
        go(ana, "Ir até alguém", "jogadores");
        press(ana, "bia");
        assertNull(view(ana));
        open(bia);
        go(bia, "Teleportes", "teleportes");
        assertEquals("Pedido de ana", name(item(bia, "Pedido")));
    }

    @Test
    void visitacaoCorreioEPerfil() throws Exception {
        run(ana, "terreno acesso publico", "Visitas a Vila");
        open(bia);
        go(bia, "Visitação", "central");
        press(bia, "Vila", ClickType.RIGHT);
        settle();
        assertTrue(lore(item(bia, "Vila")).contains("Nos seus favoritos: sim"));
        press(bia, "Procurar");
        answer(bia, "nada parecido");
        assertScreen(bia, "central");
        assertEquals("Nenhum terreno aberto", name(item(bia, "Nenhum")));
        press(bia, "Procurar", ClickType.RIGHT);
        assertNotNull(item(bia, "Vila"));
        press(bia, "Ordem");
        press(bia, "Categoria");
        go(bia, "Favoritos", "favoritos");
        press(bia, "Vila", ClickType.SHIFT_LEFT);
        assertScreen(bia, "avaliacoes");
        go(bia, "Voltar", "favoritos");
        go(bia, "Voltar", "central");
        go(bia, "Voltar", "principal");
        go(bia, "Configurações", "configuracoes");
        press(bia, "Anúncios");
        settle();
        assertEquals("Agora: desligado", lore(item(bia, "Anúncios")).getFirst());
        go(bia, "Voltar", "principal");
        go(bia, "Perfil", "perfil");
        go(bia, "Voltar", "principal");
        go(bia, "Correio", "correio");
        go(bia, "Escrever", "jogadores");
        press(bia, "ana");
        answer(bia, "Oi, vizinha!");
        assertScreen(bia, "correio");
        settle();

        open(ana);
        go(ana, "Correio", "correio");
        assertTrue(lore(item(ana, "bia")).contains("Oi, vizinha!"));
        press(ana, "bia");
        settle();
        assertEquals("Nenhuma mensagem", name(item(ana, "Nenhuma")));
        go(ana, "Voltar", "principal");

        PlayerMock caio = player("caio");
        run(caio, "correio enviar ana Cheguei!", "enviada");
        settle();
        go(ana, "Correio", "correio");
        assertTrue(lore(item(ana, "caio")).contains("Cheguei!"));
        received(ana);
        go(ana, "Apagar tudo", "confirmar");
        press(ana, "Sim");
        settle();
        assertScreen(ana, "correio");
        assertTrue(query("SELECT id FROM player_mail").isEmpty());
        // O menu já perguntou, então o chat não pergunta de novo.
        assertFalse(String.join("", received(ana)).contains("[Apagar]"));
    }

    @Test
    void administracao() throws Exception {
        PlayerMock admin = admin();
        settle();
        open(admin);
        go(admin, "Administração", "administracao");
        press(admin, "Bypass");
        settle();
        assertTrue(lore(item(admin, "Bypass")).getLast().contains("ligado"));
        go(admin, "Terrenos parados", "inativos");
        go(admin, "Voltar", "administracao");
        go(admin, "Todos os terrenos", "todos-terrenos");
        press(admin, "Procurar");
        answer(admin, "ANA");
        go(admin, "Vila", "admin-terreno");
        press(admin, "Expandir");
        answer(admin, "2");
        assertTrue(lore(item(admin, "Vila")).toString().contains("576 blocos"));
        go(admin, "Abrir como dono", "terreno");
        go(admin, "Voltar", "admin-terreno");
        go(admin, "Tirar do dono", "confirmar");
        press(admin, "Sim");
        settle();
        assertScreen(admin, "todos-terrenos");
        go(admin, "Voltar", "administracao");
        go(admin, "Terrenos abandonados", "abandonados");
        go(admin, "Vila", "confirmar");
        press(admin, "Sim");
        settle();
        assertScreen(admin, "abandonados");
        assertEquals("Nenhum terreno abandonado", name(item(admin, "Nenhum")));
        assertEquals(1, query("SELECT id FROM claims WHERE abandoned_at IS NULL").size());

        open(ana);
        assertInstanceOf(View.class, ana.getOpenInventory().getTopInventory().getHolder());
        Collection<String> names = new ArrayList<>();
        view(ana).getInventory().forEach(item -> names.add(name(item)));
        assertFalse(names.contains("Administração"), names.toString());
    }

    @Test
    void listasTemPaginas() throws Exception {
        for (int i = 0; i < 30; i++) {
            server.addPlayer("jogador" + i);
        }
        settle();
        open(ana);
        go(ana, "Gerenciar membros", "membros");
        go(ana, "Convidar alguém", "jogadores");
        press(ana, "Próxima página");
        assertEquals(List.of("Página 2 de 2"), lore(item(ana, "Página anterior")));
        press(ana, "Página anterior");
        assertEquals("bia", name(item(ana, "bia")));
    }

    @Test
    void noCelularUmMenuPerguntaOQueFazer() throws Exception {
        PlayerMock touch = new PlayerMock(server, ".celular", new UUID(0, 7));
        server.addPlayer(touch);
        settle();
        createClaim(touch, 300, 300, 309, 309, "Barco");
        say(touch, "terreno descricao Um barco");
        settle();
        open(touch);
        go(touch, "Barco", "terreno");
        go(touch, "Descrição", "acoes");
        press(touch, "Apagar");
        settle();
        assertScreen(touch, "terreno");
        assertEquals(List.of(""), query("SELECT description FROM claims WHERE name = 'Barco'"));
        go(touch, "Regras", "regras");
        go(touch, "Jogadores lutarem", "acoes");
        press(touch, "Mudar");
        settle();
        assertScreen(touch, "regras");
        assertEquals(List.of("PVP"), query("SELECT flag FROM claim_flags"));
        go(touch, "Jogadores lutarem", "acoes");
        press(touch, "Voltar ao começo");
        settle();
        assertEquals(List.of(), query("SELECT flag FROM claim_flags"));
        // Um item com uma ação só não pergunta nada.
        go(touch, "Voltar", "terreno");
    }

    @Test
    void menusSeAtualizamSozinhos() throws Exception {
        open(bia);
        go(bia, "Homes", "homes");
        run(bia, "sethome lago", "lago");
        server.getScheduler().performTicks(40);
        assertEquals("★ lago", name(item(bia, "★")));
    }

    @Test
    void menusDesligadosMostramAAjuda() throws Exception {
        configure("modulos.menus", false);
        assertTrue(say(ana, "terreno").contains("/terreno"));
        assertNull(view(ana));
    }

    @Test
    void menusYmlComErroNaoSubstituiOQueFuncionava() throws Exception {
        replace("menus.yml", "icone: GOLDEN_SHOVEL", "icone: PA_DOURADA");
        String problem = assertThrows(ConfigException.class, plugin::reload).getMessage();
        assertTrue(problem.contains("menus.principal.itens.criar-terreno.icone"), problem);
        open(ana);
        assertEquals("Criar terreno", name(item(ana, "Criar terreno")));
    }

    @Test
    void doisBotoesNaoDividemOMesmoLugar() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(plugin.getDataPath().resolve("menus.yml").toFile());
        // Estes nunca aparecem junto com o outro que está no mesmo lugar.
        Set<String> alternatives = Set.of("terreno.nivel", "terreno.nivel-maximo", "imovel.comprar", "imovel.parcelado",
                "imovel.proposta", "anuncio.cancelar-leilao");
        for (String menu : yaml.getConfigurationSection("menus").getKeys(false)) {
            Set<Integer> used = new TreeSet<>();
            var items = yaml.getConfigurationSection("menus." + menu + ".itens");
            for (String key : items.getKeys(false)) {
                int position = items.getInt(key + ".posicao");
                assertTrue(position == 0 || used.add(position) || alternatives.contains(menu + "." + key), menu + "." + key);
            }
        }
    }
}
