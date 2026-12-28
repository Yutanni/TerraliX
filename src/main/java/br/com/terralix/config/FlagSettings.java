package br.com.terralix.config;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimFlag;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * A seção {@code regras} do config.yml.
 *
 * @param defaults como cada regra começa em todos os terrenos
 * @param locked   as que ninguém muda em um terreno: vale sempre o padrão
 */
public record FlagSettings(Map<ClaimFlag, Boolean> defaults, Set<ClaimFlag> locked) {

    public FlagSettings {
        defaults = Map.copyOf(defaults);
        locked = Set.copyOf(locked);
    }

    /** Se o que a regra descreve pode acontecer no terreno. */
    public boolean isOn(Claim claim, ClaimFlag flag) {
        Boolean chosen = locked.contains(flag) ? null : claim.flags().get(flag);
        return chosen != null ? chosen : isOnByDefault(flag);
    }

    public boolean isOnByDefault(ClaimFlag flag) {
        return defaults.get(flag);
    }

    /** As três regras que destroem blocos começam ao contrário da proteção do servidor. */
    static FlagSettings from(YamlReader read, Settings.Protection protection) {
        Map<ClaimFlag, Boolean> defaults = new EnumMap<>(ClaimFlag.class);
        for (ClaimFlag flag : ClaimFlag.values()) {
            defaults.put(flag, switch (flag) {
                case EXPLOSIONS -> !protection.explosions();
                case FIRE -> !protection.fire();
                case MOB_DAMAGE -> !protection.mobs();
                default -> read.bool("regras.padrao." + flag.id());
            });
        }
        Set<ClaimFlag> locked = EnumSet.noneOf(ClaimFlag.class);
        for (String id : read.texts("regras.travadas")) {
            ClaimFlag.byId(id).ifPresentOrElse(locked::add,
                    () -> read.problems().add("regras.travadas tem uma regra desconhecida: " + id));
        }
        return new FlagSettings(defaults, locked);
    }
}
