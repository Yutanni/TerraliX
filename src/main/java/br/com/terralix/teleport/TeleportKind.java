package br.com.terralix.teleport;

/** De onde vem um teleporte. Cada tipo tem o próprio intervalo no config.yml. */
public enum TeleportKind {

    TPA("tpa"),
    HOME("home"),
    WARP("warp"),
    BACK("back"),
    VISIT("visita");

    private final String id;

    TeleportKind(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }
}
