package br.com.terralix.protection;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.claims.ClaimFlag;
import br.com.terralix.config.FlagSettings;
import br.com.terralix.config.Messages;
import br.com.terralix.config.Settings;
import br.com.terralix.permissions.ClaimAccess;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.platform.Platform;
import java.util.function.Supplier;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

/** Perguntas que os listeners de proteção fazem sobre uma posição. */
final class ClaimGuard {

    private final ClaimService claims;
    private final ClaimAccess access;
    private final AuditLog audit;
    private final Supplier<Settings> settings;
    private final Supplier<Messages> messages;
    private final DenialListener denials;

    ClaimGuard(ClaimService claims, ClaimAccess access, AuditLog audit, Supplier<Settings> settings, Supplier<Messages> messages,
               DenialListener denials) {
        this.claims = claims;
        this.access = access;
        this.audit = audit;
        this.settings = settings;
        this.messages = messages;
        this.denials = denials;
    }

    /** Se a ação deve ser impedida. Nesse caso o jogador já foi avisado. */
    boolean denies(Player player, Location location, ClaimAction action) {
        Claim claim = claims.at(location);
        if (claim == null) {
            return false;
        }
        switch (access.decide(player, claim, location, action)) {
            case ALLOWED -> {
                return false;
            }
            case BYPASSED -> {
                audit.record(new AuditLog.Entry(claim.id(), player.getUniqueId(), "BYPASS_" + action,
                        AuditLog.Position.of(location), null));
                return false;
            }
            case DENIED -> {
                Platform.current().actionBar(player, messages.get().get("protecao.negado", unparsed("terreno", claim.name())));
                denials.denied(player, claim, location, action);
                return true;
            }
        }
        throw new AssertionError(action);
    }

    boolean denies(Player player, Block block, ClaimAction action) {
        return denies(player, block.getLocation(), action);
    }

    /**
     * Como {@link #denies}, mas sem aviso nem registro. Para eventos que se repetem a cada tick
     * ou que acompanham outro já tratado.
     */
    boolean deniesQuietly(Player player, Location location, ClaimAction action) {
        Claim claim = claims.at(location);
        return claim != null && access.decide(player, claim, location, action) == ClaimAccess.Decision.DENIED;
    }

    /** Se o que a regra descreve pode acontecer ali. Fora dos terrenos, sempre pode. */
    boolean allows(Location location, ClaimFlag flag) {
        Claim claim = claims.at(location);
        if (claim == null) {
            return true;
        }
        FlagSettings rules = settings.get().flags();
        Subdivision subdivision =
                claim.subdivisionAt(location.getBlockX(), location.getBlockY(), location.getBlockZ());
        // O dono não pode destruir o que está em um lugar alugado.
        return flag.isDestructive() && subdivision != null && subdivision.leased()
                ? rules.isOnByDefault(flag) : rules.isOn(claim, flag);
    }

    boolean allows(Block block, ClaimFlag flag) {
        return allows(block.getLocation(), flag);
    }


    boolean isClaimed(Location location) {
        return claims.at(location) != null;
    }

    /**
     * Se algo que sai de {@code from} invade o terreno de outra pessoa em {@code to}. Terrenos
     * vizinhos do mesmo dono contam como um só, mas um subterreno restrito é isolado do resto:
     * nada atravessa a borda dele, para nenhum dos lados.
     */
    boolean invades(Block from, Block to) {
        return invades(from.getLocation(), to.getLocation());
    }

    boolean invades(Location from, Location to) {
        Claim target = claims.at(to);
        if (target == null) {
            return false;
        }
        Claim source = claims.at(from);
        return source == null || !source.owner().equals(target.owner())
                || restrictedAt(source, from) != restrictedAt(target, to);
    }

    /** O id do subterreno restrito que contém a posição, ou 0. */
    private static long restrictedAt(Claim claim, Location location) {
        Subdivision subdivision =
                claim.subdivisionAt(location.getBlockX(), location.getBlockY(), location.getBlockZ());
        return subdivision != null && subdivision.restricted() ? subdivision.id() : 0;
    }
}
