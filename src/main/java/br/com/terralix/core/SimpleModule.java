package br.com.terralix.core;

import java.util.Set;

/** Um módulo descrito só pelo que faz ao ligar e ao desligar. */
public record SimpleModule(String id, Set<String> dependencies, Runnable onEnable, Runnable onDisable) implements Module {

    public SimpleModule {
        dependencies = Set.copyOf(dependencies);
    }

    /** Um módulo sem nada para ligar: existe para o administrador poder desativar a parte dele. */
    public static SimpleModule toggle(String id, String... dependencies) {
        return new SimpleModule(id, Set.of(dependencies), () -> { }, () -> { });
    }

    @Override
    public void enable() {
        onEnable.run();
    }

    @Override
    public void disable() {
        onDisable.run();
    }
}
