package br.com.terralix.config;

import br.com.terralix.teleport.TeleportKind;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

/**
 * As seções {@code teleporte} e {@code homes} do config.yml.
 *
 * @param combat            por quanto tempo uma luta impede teleportes
 * @param intoPrivateClaims se dá para chegar em terrenos fechados de outras pessoas
 * @param searchRadius      até onde procurar um lugar seguro
 */
public record TeleportSettings(Duration warmup, Duration combat, boolean combatWithMonsters, Set<String> blockedWorlds,
                               boolean intoPrivateClaims, int searchRadius, Map<TeleportKind, Duration> cooldowns,
                               Duration requestExpiration, boolean backOnTeleport, boolean backOnDeath,
                               boolean backOnOtherPlugins, int homeLimit) {

    public TeleportSettings {
        blockedWorlds = Set.copyOf(blockedWorlds);
        cooldowns = Map.copyOf(cooldowns);
    }

    static TeleportSettings from(YamlReader read) {
        Map<TeleportKind, Duration> cooldowns = new EnumMap<>(TeleportKind.class);
        for (TeleportKind kind : TeleportKind.values()) {
            cooldowns.put(kind, read.seconds("teleporte.intervalo-segundos." + kind.id(), 0, 86_400));
        }
        return new TeleportSettings(
                read.seconds("teleporte.espera-segundos", 0, 60),
                read.seconds("teleporte.combate-segundos", 0, 300),
                read.bool("teleporte.combate-com-monstros"),
                Set.copyOf(read.texts("teleporte.mundos-bloqueados")),
                read.bool("teleporte.entrar-em-terreno-fechado"),
                read.integer("teleporte.procurar-ate", 0, 8),
                cooldowns,
                read.seconds("teleporte.pedido-expira-segundos", 10, 600),
                read.bool("teleporte.back.ao-teleportar"),
                read.bool("teleporte.back.ao-morrer"),
                read.bool("teleporte.back.outros-plugins"),
                read.integer("homes.limite", 0, 1_000));
    }
}
