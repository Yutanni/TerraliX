package br.com.terralix.integration;

import br.com.terralix.core.Context;
import br.com.terralix.platform.BlockLook;
import br.com.terralix.utils.Materials;
import java.util.UUID;
import net.coreprotect.CoreProtect;
import net.coreprotect.CoreProtectAPI;
import org.bukkit.Location;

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
    public void changed(UUID author, Location at, BlockLook before, BlockLook after) {
        // As classes do CoreProtect só são carregadas quando ele existe.
        if (context.settings().get().integrations().coreProtect()
                && context.server().getPluginManager().isPluginEnabled(PLUGIN)) {
            Log.add(context.names().of(author), at, before, after);
        }
    }

    private static final class Log {

        @SuppressWarnings("deprecation")
        static void add(String author, Location at, BlockLook before, BlockLook after) {
            CoreProtectAPI api = CoreProtect.getInstance().getAPI();
            if (!api.isEnabled()) {
                return;
            }
            if (!Materials.isAir(before.material())) {
                switch (before) {
                    case BlockLook.Named(var data) -> api.logRemoval(author, at, before.material(), data);
                    case BlockLook.Numbered(var type, var variant) -> api.logRemoval(author, at, type, variant);
                }
            }
            if (!Materials.isAir(after.material())) {
                switch (after) {
                    case BlockLook.Named(var data) -> api.logPlacement(author, at, after.material(), data);
                    case BlockLook.Numbered(var type, var variant) -> api.logPlacement(author, at, type, variant);
                }
            }
        }
    }
}
