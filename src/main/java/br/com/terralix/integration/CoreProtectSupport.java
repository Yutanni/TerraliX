package br.com.terralix.integration;

import br.com.terralix.core.Context;
import java.util.UUID;
import net.coreprotect.CoreProtect;
import net.coreprotect.CoreProtectAPI;
import org.bukkit.Location;
import org.bukkit.block.data.BlockData;

/**
 * Conta ao CoreProtect os blocos que um rollback muda, em nome de quem o pediu. Sem isso, o
 * histórico dele não bateria com o mundo, e um rollback feito nele estragaria o lugar.
 */
public final class CoreProtectSupport implements BlockHistory {

    private static final String PLUGIN = "CoreProtect";

    private final Context context;

    public CoreProtectSupport(Context context) {
        this.context = context;
    }

    @Override
    public void changed(UUID author, Location at, BlockData before, BlockData after) {
        // As classes do CoreProtect só são carregadas quando ele existe.
        if (context.settings().get().integrations().coreProtect()
                && context.server().getPluginManager().isPluginEnabled(PLUGIN)) {
            Log.add(context.names().of(author), at, before, after);
        }
    }

    private static final class Log {

        static void add(String author, Location at, BlockData before, BlockData after) {
            CoreProtectAPI api = CoreProtect.getInstance().getAPI();
            if (!api.isEnabled()) {
                return;
            }
            if (!before.getMaterial().isAir()) {
                api.logRemoval(author, at, before.getMaterial(), before);
            }
            if (!after.getMaterial().isAir()) {
                api.logPlacement(author, at, after.getMaterial(), after);
            }
        }
    }
}
