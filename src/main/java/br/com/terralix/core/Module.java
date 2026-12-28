package br.com.terralix.core;

import java.util.Set;

/**
 * Uma parte do plugin que pode ser ligada e desligada sozinha.
 *
 * <p>{@link #enable()} e {@link #disable()} rodam na thread principal e podem ser
 * chamados várias vezes, porque um reload desliga e liga todos os módulos.
 */
public interface Module {

    /** Nome usado na seção {@code modulos} do config.yml. */
    String id();

    /** Módulos que precisam estar ativos antes deste. */
    default Set<String> dependencies() {
        return Set.of();
    }

    /** Liga o módulo: registra listeners, agenda tarefas e carrega caches. */
    void enable() throws Exception;

    /**
     * Desfaz tudo o que {@link #enable()} fez. Também é chamado quando {@code enable()}
     * falha, então precisa aceitar um módulo ligado pela metade.
     */
    void disable();
}
