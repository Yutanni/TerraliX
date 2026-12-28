package br.com.terralix.core;

/** Situação de um módulo depois da última inicialização. */
public enum ModuleState {
    ACTIVE,
    DISABLED_BY_CONFIG,
    FAILED,
    MISSING_DEPENDENCY
}
