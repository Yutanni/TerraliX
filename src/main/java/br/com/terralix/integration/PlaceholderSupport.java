package br.com.terralix.integration;

import br.com.terralix.core.Context;
import br.com.terralix.social.progress.ReputationService;
import br.com.terralix.teleport.home.HomeService;
import org.jspecify.annotations.Nullable;

/** Registra os placeholders se o PlaceholderAPI estiver no servidor. */
public final class PlaceholderSupport {

    private static final String PLUGIN = "PlaceholderAPI";

    private final Context context;
    private final ReputationService reputation;
    private final HomeService homes;

    private @Nullable Runnable unregister;

    public PlaceholderSupport(Context context, ReputationService reputation, HomeService homes) {
        this.context = context;
        this.reputation = reputation;
        this.homes = homes;
    }

    /** As classes do PlaceholderAPI só são carregadas quando ele existe. */
    public void start() {
        if (context.settings().get().integrations().placeholderApi() && context.server().getPluginManager().isPluginEnabled(PLUGIN)) {
            unregister = register();
        }
    }

    private Runnable register() {
        TerraliXPlaceholders expansion = new TerraliXPlaceholders(context, reputation, homes);
        expansion.register();
        return expansion::unregister;
    }

    public void stop() {
        if (unregister != null) {
            unregister.run();
            unregister = null;
        }
    }
}
