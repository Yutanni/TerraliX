package br.com.terralix.teleport.home;

import br.com.terralix.core.Module;
import br.com.terralix.teleport.TeleportModule;
import java.util.Set;

/** Liga as homes. */
public final class HomesModule implements Module {

    public static final String ID = "homes";

    private final HomeService homes;

    public HomesModule(HomeService homes) {
        this.homes = homes;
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
        homes.start();
    }

    @Override
    public void disable() {
        homes.stop();
    }
}
