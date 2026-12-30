package br.com.terralix.platform;

import br.com.terralix.utils.Api;
import br.com.terralix.utils.Materials;
import java.lang.reflect.Constructor;
import java.time.Duration;
import java.util.Set;
import net.kyori.adventure.text.Component;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.DoubleChest;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.jspecify.annotations.Nullable;

/** Da 1.8 à 1.12: os blocos têm uma variação em número, e boa parte da API ainda não existia. */
@SuppressWarnings("deprecation")
final class OldPlatform extends SpigotPlatform {

    private static final boolean TIMED_TITLES =
            Api.has(Player.class, "sendTitle", String.class, String.class, int.class, int.class, int.class);
    private static final boolean TITLES = Api.has(Player.class, "sendTitle", String.class, String.class);
    private static final boolean ACTION_BAR = Api.has(Player.Spigot.class, "sendMessage", ChatMessageType.class, BaseComponent.class);
    private static final boolean PARTICLES = Api.has("org.bukkit.Particle");
    private static final boolean INVENTORY_LOCATION = Api.has(Inventory.class, "getLocation");
    private static final int MAX_TITLE = 32;
    private static final byte ACTION_BAR_POSITION = 2;

    private static final Set<Material> POINTING = Materials.matching("PISTON_(STICKY_)?BASE|DISPENSER|DROPPER");
    private static final Set<Material> TWO_HIGH = Materials.matching(".*_DOOR|IRON_DOOR_BLOCK|DOUBLE_PLANT");
    private static final Set<Material> BED = Materials.matching("BED_BLOCK");
    private static final BlockFace[] FACES =
            {BlockFace.DOWN, BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST};
    private static final BlockFace[] BED_FACES = {BlockFace.SOUTH, BlockFace.WEST, BlockFace.NORTH, BlockFace.EAST};
    private static final int SECOND_HALF = 8;

    // Textos

    @Override
    public void send(CommandSender receiver, Component text) {
        if (receiver instanceof Player player) {
            player.spigot().sendMessage(SpigotText.bungee(text));
        } else {
            receiver.sendMessage(SpigotText.section(text));
        }
    }

    @Override
    public void actionBar(Player player, Component text) {
        String shown = SpigotText.section(text);
        if (ACTION_BAR) {
            // O jogo antigo só mostra as cores aqui se elas vierem dentro do texto.
            player.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(shown));
            return;
        }
        try {
            // Na 1.8 isto não está na API.
            Object handle = player.getClass().getMethod("getHandle").invoke(player);
            ClassLoader server = handle.getClass().getClassLoader();
            String internals = handle.getClass().getPackage().getName() + ".";
            Class<?> chat = Class.forName(internals + "IChatBaseComponent", true, server);
            Constructor<?> packet = Class.forName(internals + "PacketPlayOutChat", true, server).getConstructor(chat, byte.class);
            Object content = Class.forName(internals + "ChatComponentText", true, server).getConstructor(String.class).newInstance(shown);
            Object connection = handle.getClass().getField("playerConnection").get(handle);
            connection.getClass().getMethod("sendPacket", Class.forName(internals + "Packet", true, server))
                    .invoke(connection, packet.newInstance(content, ACTION_BAR_POSITION));
        } catch (ReflectiveOperationException e) {
            player.sendMessage(shown);
        }
    }

    @Override
    public void title(Player player, Component title, Component subtitle, Duration fadeIn, Duration stay, Duration fadeOut) {
        if (TIMED_TITLES) {
            super.title(player, title, subtitle, fadeIn, stay, fadeOut);
        } else if (TITLES) {
            player.sendTitle(SpigotText.section(title), SpigotText.section(subtitle));
        } else {
            actionBar(player, title);
        }
    }

    @Override
    public Inventory inventory(InventoryHolder holder, int size, Component title) {
        String shown = SpigotText.section(title);
        try {
            return Bukkit.createInventory(holder, size, shown);
        } catch (IllegalArgumentException e) {
            return Bukkit.createInventory(holder, size, shown.substring(0, MAX_TITLE));
        }
    }

    @Override
    protected void addPage(BookMeta book, Component page) {
        book.addPage(SpigotText.section(page));
    }

    // Blocos

    @Override
    public @Nullable Location location(Inventory inventory) {
        if (INVENTORY_LOCATION) {
            return super.location(inventory);
        }
        return switch (inventory.getHolder()) {
            case BlockState block -> block.getLocation();
            case DoubleChest chest -> chest.getLocation();
            case Entity entity -> entity.getLocation();
            case null, default -> null;
        };
    }

    @Override
    public BlockLook look(Block block) {
        return new BlockLook.Numbered(block.getType(), block.getData());
    }

    @Override
    public BlockLook look(BlockState state) {
        return new BlockLook.Numbered(state.getType(), state.getRawData());
    }

    @Override
    public BlockLook look(ItemStack item) {
        return new BlockLook.Numbered(item.getType(), (byte) item.getDurability());
    }

    @Override
    public BlockLook look(String text) {
        Material type = Materials.ofBlock(text);
        if (type == null) {
            throw new IllegalArgumentException(text);
        }
        int variant = text.lastIndexOf(':') + 1;
        return new BlockLook.Numbered(type, text.startsWith("minecraft:") ? 0 : Byte.parseByte(text.substring(variant)));
    }

    @Override
    public BlockLook result(EntityChangeBlockEvent event) {
        return new BlockLook.Numbered(event.getTo(), (byte) 0);
    }

    @Override
    public @Nullable BlockFace facing(Block block) {
        int face = block.getData() & 7;
        return POINTING.contains(block.getType()) && face < FACES.length ? FACES[face] : null;
    }

    @Override
    public @Nullable BlockFace otherHalf(Block block) {
        boolean second = (block.getData() & SECOND_HALF) != 0;
        if (TWO_HIGH.contains(block.getType())) {
            return second ? BlockFace.DOWN : BlockFace.UP;
        }
        if (BED.contains(block.getType())) {
            BlockFace head = BED_FACES[block.getData() & 3];
            return second ? head.getOppositeFace() : head;
        }
        return null;
    }

    @Override
    public void portalParticles(Location at) {
        if (PARTICLES) {
            super.portalParticles(at);
        } else {
            at.getWorld().playEffect(at, Effect.MOBSPAWNER_FLAMES, 0);
        }
    }
}
