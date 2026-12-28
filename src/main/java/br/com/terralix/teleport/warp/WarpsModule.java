package br.com.terralix.teleport.warp;

import br.com.terralix.core.Module;
import br.com.terralix.teleport.TeleportModule;
import java.util.Set;

/** Liga os warps. */
public final class WarpsModule implements Module {

    public static final String ID = "warps";

    private final WarpService warps;

    public WarpsModule(WarpService warps) {
        this.warps = warps;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Set<String> dependencies() {
        return Set.of(TeleportModule.ID);
    }

    @Override
    public void enable() {
        warps.activate();
    }

    @Override
    public void disable() {
        warps.deactivate();
    }
}
