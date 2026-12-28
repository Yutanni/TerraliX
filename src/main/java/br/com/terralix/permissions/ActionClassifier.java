package br.com.terralix.permissions;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Vehicle;
import org.bukkit.entity.minecart.HopperMinecart;
import org.bukkit.entity.minecart.StorageMinecart;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

/** Traduz blocos, itens e entidades do jogo para {@link ClaimAction}. */
public final class ActionClassifier {

    /** Abrem uma tela só de quem clicou e não mudam nada no terreno. */
    private static final Set<Material> PERSONAL_BLOCKS = EnumSet.of(
            Material.CRAFTING_TABLE, Material.ENDER_CHEST, Material.ENCHANTING_TABLE, Material.STONECUTTER,
            Material.CARTOGRAPHY_TABLE, Material.LOOM, Material.SMITHING_TABLE, Material.GRINDSTONE);

    private static final Set<Material> CONTAINERS = EnumSet.of(
            Material.CHEST, Material.TRAPPED_CHEST, Material.BARREL, Material.HOPPER, Material.DISPENSER,
            Material.DROPPER, Material.CRAFTER, Material.BREWING_STAND, Material.LECTERN, Material.JUKEBOX,
            Material.CHISELED_BOOKSHELF, Material.DECORATED_POT);

    private static final Set<Material> FURNACES = EnumSet.of(
            Material.FURNACE, Material.BLAST_FURNACE, Material.SMOKER);

    private static final Set<Material> REDSTONE = EnumSet.of(
            Material.LEVER, Material.REPEATER, Material.COMPARATOR, Material.DAYLIGHT_DETECTOR,
            Material.NOTE_BLOCK, Material.REDSTONE_WIRE, Material.TRIPWIRE, Material.TARGET);

    private static final Set<Material> HARVESTABLE = EnumSet.of(
            Material.SWEET_BERRY_BUSH, Material.CAVE_VINES, Material.CAVE_VINES_PLANT);

    private static final Set<Material> MECHANISMS = EnumSet.of(
            Material.ANVIL, Material.CHIPPED_ANVIL, Material.DAMAGED_ANVIL, Material.BEACON, Material.BELL,
            Material.CAKE, Material.CAULDRON, Material.WATER_CAULDRON, Material.LAVA_CAULDRON,
            Material.POWDER_SNOW_CAULDRON, Material.COMPOSTER, Material.CAMPFIRE, Material.SOUL_CAMPFIRE,
            Material.RESPAWN_ANCHOR, Material.DRAGON_EGG, Material.BEEHIVE, Material.BEE_NEST);

    /** Itens que servem só a quem os usa, mesmo com a mira em um bloco. */
    private static final Set<Material> PERSONAL_ITEMS = EnumSet.of(
            Material.BOW, Material.CROSSBOW, Material.SHIELD, Material.TRIDENT, Material.SPYGLASS,
            Material.GOAT_HORN, Material.ENDER_PEARL, Material.FISHING_ROD, Material.MILK_BUCKET,
            Material.EXPERIENCE_BOTTLE, Material.WRITTEN_BOOK, Material.WRITABLE_BOOK, Material.MAP);

    private ActionClassifier() {
    }

    /** Se qualquer pessoa pode usar o bloco, até no terreno dos outros. */
    public static boolean isPersonal(Material block) {
        return PERSONAL_BLOCKS.contains(block);
    }

    /** A ação de clicar em um bloco; vazio para blocos que não reagem a cliques. */
    public static Optional<ClaimAction> clicking(Material block) {
        if (FURNACES.contains(block)) {
            return Optional.of(ClaimAction.FURNACE);
        }
        if (CONTAINERS.contains(block) || Tag.SHULKER_BOXES.isTagged(block) || Tag.COPPER_CHESTS.isTagged(block)
                || Tag.WOODEN_SHELVES.isTagged(block)) {
            return Optional.of(ClaimAction.CONTAINER);
        }
        if (Tag.DOORS.isTagged(block) || Tag.TRAPDOORS.isTagged(block) || Tag.FENCE_GATES.isTagged(block)) {
            return Optional.of(ClaimAction.DOOR);
        }
        if (REDSTONE.contains(block) || Tag.BUTTONS.isTagged(block) || Tag.PRESSURE_PLATES.isTagged(block)) {
            return Optional.of(ClaimAction.REDSTONE);
        }
        if (HARVESTABLE.contains(block)) {
            return Optional.of(ClaimAction.HARVEST);
        }
        if (MECHANISMS.contains(block) || Tag.BEDS.isTagged(block) || Tag.FLOWER_POTS.isTagged(block)
                || Tag.CANDLES.isTagged(block) || Tag.CANDLE_CAKES.isTagged(block)) {
            return Optional.of(ClaimAction.MECHANISM);
        }
        return Optional.empty();
    }

    public static ClaimAction breaking(Material block) {
        return Tag.CROPS.isTagged(block) || HARVESTABLE.contains(block) ? ClaimAction.HARVEST : ClaimAction.BREAK;
    }

    /** Se usar o item com a mira em um bloco pode mudar o mundo. Na dúvida, sim. */
    public static boolean affectsWorld(ItemStack item) {
        Material type = item.getType();
        if (type.isAir() || type.isEdible() && !type.isBlock() || PERSONAL_ITEMS.contains(type)) {
            // Sementes comestíveis, como a batata, viram blocos e passam por BlockPlaceEvent.
            return false;
        }
        if (type == Material.POTION) {
            // Uma garrafa de água transforma terra em lama.
            return !(item.getItemMeta() instanceof PotionMeta potion) || potion.getBasePotionType() == PotionType.WATER;
        }
        return type != Material.SPLASH_POTION && type != Material.LINGERING_POTION;
    }

    /** A ação de mexer em uma entidade ou feri-la. */
    public static ClaimAction touching(Entity entity) {
        return switch (entity) {
            case StorageMinecart ignored -> ClaimAction.CONTAINER;
            case HopperMinecart ignored -> ClaimAction.CONTAINER;
            case ArmorStand ignored -> ClaimAction.CONTAINER;
            case Hanging ignored -> ClaimAction.BUILD;
            case LivingEntity ignored -> ClaimAction.ANIMAL;
            case Vehicle ignored -> ClaimAction.VEHICLE;
            default -> ClaimAction.BUILD;
        };
    }
}
