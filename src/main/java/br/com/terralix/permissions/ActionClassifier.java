package br.com.terralix.permissions;

import br.com.terralix.utils.Api;
import br.com.terralix.utils.Materials;
import java.util.Optional;
import java.util.Set;
import org.bukkit.Material;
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

    // As expressões trazem os nomes de hoje e os de antes da 1.13. Uma versão ignora os que não tem.

    /** Abrem uma tela só de quem clicou e não mudam nada no terreno. */
    private static final Set<Material> PERSONAL_BLOCKS = Materials.matching("CRAFTING_TABLE|WORKBENCH|ENDER_CHEST"
            + "|ENCHANTING_TABLE|ENCHANTMENT_TABLE|STONECUTTER|CARTOGRAPHY_TABLE|LOOM|SMITHING_TABLE|GRINDSTONE");

    private static final Set<Material> CONTAINERS = Materials.matching("CHEST|TRAPPED_CHEST|BARREL|HOPPER|DISPENSER|DROPPER"
            + "|CRAFTER|BREWING_STAND|LECTERN|JUKEBOX|CHISELED_BOOKSHELF|DECORATED_POT|(.*_)?SHULKER_BOX|.*COPPER_CHEST|.*_SHELF");

    private static final Set<Material> FURNACES = Materials.matching("FURNACE|BURNING_FURNACE|BLAST_FURNACE|SMOKER");

    private static final Set<Material> DOORS =
            Materials.matching(".*_DOOR|IRON_DOOR_BLOCK|.*_TRAPDOOR|TRAP_DOOR|(.*_)?FENCE_GATE");

    private static final Set<Material> REDSTONE = Materials.matching("LEVER|REPEATER|DIODE_BLOCK_O(N|FF)|COMPARATOR"
            + "|REDSTONE_COMPARATOR_O(N|FF)|DAYLIGHT_DETECTOR(_INVERTED)?|NOTE_BLOCK|REDSTONE_WIRE|TRIPWIRE|TARGET"
            + "|.*_BUTTON|.*_PLATE");

    private static final Set<Material> HARVESTABLE = Materials.matching("SWEET_BERRY_BUSH|CAVE_VINES(_PLANT)?");

    private static final Set<Material> CROPS = Materials.matching("WHEAT|CARROTS|POTATOES|BEETROOTS|MELON_STEM|PUMPKIN_STEM"
            + "|TORCHFLOWER_CROP|PITCHER_CROP|CROPS|CARROT|POTATO|BEETROOT_BLOCK");

    private static final Set<Material> MECHANISMS = Materials.matching("(CHIPPED_|DAMAGED_)?ANVIL|BEACON|BELL|CAKE|CAKE_BLOCK"
            + "|(WATER_|LAVA_|POWDER_SNOW_)?CAULDRON|COMPOSTER|(SOUL_)?CAMPFIRE|RESPAWN_ANCHOR|DRAGON_EGG|BEEHIVE|BEE_NEST"
            + "|.*_BED|BED_BLOCK|FLOWER_POT|POTTED_.*|(.*_)?CANDLE|(.*_)?CANDLE_CAKE");

    /** Itens que servem só a quem os usa, mesmo com a mira em um bloco. */
    private static final Set<Material> PERSONAL_ITEMS = Materials.matching("BOW|CROSSBOW|SHIELD|TRIDENT|SPYGLASS|GOAT_HORN"
            + "|ENDER_PEARL|FISHING_ROD|MILK_BUCKET|EXPERIENCE_BOTTLE|EXP_BOTTLE|WRITTEN_BOOK|WRITABLE_BOOK|BOOK_AND_QUILL|MAP");

    private static final Set<Material> THROWN_POTIONS = Materials.matching("(SPLASH|LINGERING)_POTION");
    /** Uma garrafa de água transforma terra em lama, da 1.19 em diante. */
    private static final boolean MUD = !Materials.matching("MUD").isEmpty();
    private static final boolean POTION_TYPES = Api.has(PotionMeta.class, "getBasePotionType");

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
        if (CONTAINERS.contains(block)) {
            return Optional.of(ClaimAction.CONTAINER);
        }
        if (DOORS.contains(block)) {
            return Optional.of(ClaimAction.DOOR);
        }
        if (REDSTONE.contains(block)) {
            return Optional.of(ClaimAction.REDSTONE);
        }
        if (HARVESTABLE.contains(block)) {
            return Optional.of(ClaimAction.HARVEST);
        }
        if (MECHANISMS.contains(block)) {
            return Optional.of(ClaimAction.MECHANISM);
        }
        return Optional.empty();
    }

    public static ClaimAction breaking(Material block) {
        return CROPS.contains(block) || HARVESTABLE.contains(block) ? ClaimAction.HARVEST : ClaimAction.BREAK;
    }

    /** Se usar o item com a mira em um bloco pode mudar o mundo. Na dúvida, sim. */
    public static boolean affectsWorld(ItemStack item) {
        Material type = item.getType();
        if (Materials.isAir(type) || type.isEdible() && !type.isBlock() || PERSONAL_ITEMS.contains(type)) {
            // Sementes comestíveis, como a batata, viram blocos e passam por BlockPlaceEvent.
            return false;
        }
        if (type == Material.POTION) {
            return MUD && (!POTION_TYPES || !(item.getItemMeta() instanceof PotionMeta potion) || potion.getBasePotionType() == PotionType.WATER);
        }
        return !THROWN_POTIONS.contains(type);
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
