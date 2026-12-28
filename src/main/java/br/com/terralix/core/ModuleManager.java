package br.com.terralix.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Liga os módulos na ordem das dependências e os desliga na ordem inversa. */
public final class ModuleManager {

    private final Logger logger;
    private final List<Module> modules;
    private final Map<String, ModuleState> states = new LinkedHashMap<>();
    private final List<Module> active = new ArrayList<>();

    /** @throws IllegalArgumentException se houver id repetido, dependência inexistente ou ciclo */
    public ModuleManager(Logger logger, Collection<? extends Module> modules) {
        this.logger = logger;
        this.modules = sortByDependency(modules);
    }

    /** Liga os módulos aceitos por {@code enabledInConfig}. A falha de um não derruba os outros. */
    public void enableAll(Predicate<String> enabledInConfig) {
        if (!active.isEmpty()) {
            throw new IllegalStateException("Os módulos já estão ligados");
        }
        states.clear();
        for (Module module : modules) {
            states.put(module.id(), enable(module, enabledInConfig));
        }
    }

    public void disableAll() {
        for (Module module : active.reversed()) {
            disable(module);
        }
        active.clear();
    }

    /** Estado de cada módulo, na ordem de inicialização. */
    public Map<String, ModuleState> states() {
        return Collections.unmodifiableMap(states);
    }

    private ModuleState enable(Module module, Predicate<String> enabledInConfig) {
        if (!enabledInConfig.test(module.id())) {
            return ModuleState.DISABLED_BY_CONFIG;
        }
        for (String dependency : module.dependencies()) {
            if (states.get(dependency) != ModuleState.ACTIVE) {
                logger.warning("Módulo " + module.id() + " não foi iniciado: depende de "
                        + dependency + ", que não está ativo.");
                return ModuleState.MISSING_DEPENDENCY;
            }
        }
        try {
            module.enable();
            active.add(module);
            return ModuleState.ACTIVE;
        } catch (Exception e) {
            logger.log(Level.SEVERE, "Módulo " + module.id() + " falhou ao iniciar.", e);
            disable(module);
            return ModuleState.FAILED;
        }
    }

    private void disable(Module module) {
        try {
            module.disable();
        } catch (RuntimeException e) {
            logger.log(Level.SEVERE, "Módulo " + module.id() + " falhou ao desligar.", e);
        }
    }

    private static List<Module> sortByDependency(Collection<? extends Module> modules) {
        Map<String, Module> byId = new LinkedHashMap<>();
        for (Module module : modules) {
            if (byId.put(module.id(), module) != null) {
                throw new IllegalArgumentException("Módulo repetido: " + module.id());
            }
        }
        List<Module> sorted = new ArrayList<>();
        for (Module module : byId.values()) {
            visit(module, byId, new LinkedHashSet<>(), sorted);
        }
        return List.copyOf(sorted);
    }

    private static void visit(Module module, Map<String, Module> byId, Set<String> path, List<Module> sorted) {
        if (sorted.contains(module)) {
            return;
        }
        if (!path.add(module.id())) {
            throw new IllegalArgumentException("Dependência circular entre módulos: " + path);
        }
        for (String id : module.dependencies()) {
            Module dependency = byId.get(id);
            if (dependency == null) {
                throw new IllegalArgumentException("Módulo " + module.id() + " depende de " + id + ", que não existe");
            }
            visit(dependency, byId, path, sorted);
        }
        path.remove(module.id());
        sorted.add(module);
    }
}
