package br.com.terralix.social.sign;

import br.com.terralix.utils.Api;
import java.io.File;
import java.io.IOException;
import java.util.logging.Level;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Sign;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/** O que cada placa é. Fica gravado nela; até a 1.13 as placas não guardam dados, então fica no arquivo placas.yml. */
final class SignMarks {

    /** @param subdivision 0 se a placa não é de um subterreno */
    record Mark(String kind, long claim, long subdivision) {
    }

    private static final boolean ON_SIGN = Api.has("org.bukkit.persistence.PersistentDataContainer");

    private final Plugin plugin;
    private final File file;
    private final YamlConfiguration saved;

    SignMarks(Plugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "placas.yml");
        this.saved = ON_SIGN ? new YamlConfiguration() : YamlConfiguration.loadConfiguration(file);
    }

    @Nullable Mark read(Sign sign) {
        if (ON_SIGN) {
            PersistentDataContainer data = sign.getPersistentDataContainer();
            String kind = data.get(key("placa"), PersistentDataType.STRING);
            return kind == null ? null : new Mark(kind, data.getOrDefault(key("terreno"), PersistentDataType.LONG, 0L),
                    data.getOrDefault(key("subterreno"), PersistentDataType.LONG, 0L));
        }
        String at = path(sign.getLocation());
        String kind = saved.getString(at + ".tipo");
        return kind == null ? null : new Mark(kind, saved.getLong(at + ".terreno"), saved.getLong(at + ".subterreno"));
    }

    void write(Sign sign, Mark mark) {
        if (ON_SIGN) {
            PersistentDataContainer data = sign.getPersistentDataContainer();
            data.set(key("placa"), PersistentDataType.STRING, mark.kind());
            data.set(key("terreno"), PersistentDataType.LONG, mark.claim());
            data.set(key("subterreno"), PersistentDataType.LONG, mark.subdivision());
            sign.update();
            return;
        }
        String at = path(sign.getLocation());
        saved.set(at + ".tipo", mark.kind());
        saved.set(at + ".terreno", mark.claim());
        saved.set(at + ".subterreno", mark.subdivision());
        store();
    }

    /** A placa que estava ali saiu. O que ficou gravado nela já foi junto. */
    void forget(Location at) {
        if (!ON_SIGN && saved.contains(path(at))) {
            saved.set(path(at), null);
            store();
        }
    }

    private void store() {
        try {
            saved.save(file);
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Não foi possível gravar " + file.getName(), e);
        }
    }

    private NamespacedKey key(String name) {
        return new NamespacedKey(plugin, name);
    }

    private static String path(Location at) {
        return at.getWorld().getUID() + "." + at.getBlockX() + "," + at.getBlockY() + "," + at.getBlockZ();
    }
}
