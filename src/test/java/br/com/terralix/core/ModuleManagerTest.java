package br.com.terralix.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

class ModuleManagerTest {

    private static final Logger LOGGER = Logger.getAnonymousLogger();

    static {
        LOGGER.setUseParentHandlers(false);
    }

    private final List<String> calls = new ArrayList<>();

    @Test
    void ligaDependenciasAntesEDesligaNaOrdemInversa() {
        ModuleManager manager = manager(module("gui", "claims"), module("claims"));

        manager.enableAll(id -> true);
        manager.disableAll();

        assertEquals(List.of("+claims", "+gui", "-gui", "-claims"), calls);
    }

    @Test
    void moduloDesativadoParaQuemDependeDele() {
        ModuleManager manager = manager(module("claims"), module("protection", "claims"), module("homes"));

        manager.enableAll(id -> !id.equals("claims"));

        assertEquals(Map.of(
                "claims", ModuleState.DISABLED_BY_CONFIG,
                "protection", ModuleState.MISSING_DEPENDENCY,
                "homes", ModuleState.ACTIVE), manager.states());
        assertEquals(List.of("+homes"), calls);
    }

    @Test
    void falhaDeUmModuloLimpaEleENaoAfetaOsOutros() {
        Module broken = new RecordingModule("quebrado", Set.of()) {
            @Override
            public void enable() {
                throw new IllegalStateException("teste");
            }
        };
        ModuleManager manager = manager(broken, module("homes"));

        manager.enableAll(id -> true);
        assertEquals(ModuleState.FAILED, manager.states().get("quebrado"));
        assertEquals(List.of("-quebrado", "+homes"), calls);

        manager.disableAll();
        assertEquals(List.of("-quebrado", "+homes", "-homes"), calls);
    }

    @Test
    void podeSerReiniciado() {
        ModuleManager manager = manager(module("homes"));

        manager.enableAll(id -> true);
        manager.disableAll();
        manager.enableAll(id -> false);

        assertEquals(ModuleState.DISABLED_BY_CONFIG, manager.states().get("homes"));
    }

    @Test
    void recusaMontagemInvalida() {
        assertThrows(IllegalArgumentException.class, () -> manager(module("a", "b"), module("b", "a")));
        assertThrows(IllegalArgumentException.class, () -> manager(module("a", "inexistente")));
        assertThrows(IllegalArgumentException.class, () -> manager(module("a"), module("a")));
    }

    private static ModuleManager manager(Module... modules) {
        return new ModuleManager(LOGGER, List.of(modules));
    }

    private Module module(String id, String... dependencies) {
        return new RecordingModule(id, Set.of(dependencies));
    }

    private class RecordingModule implements Module {

        private final String id;
        private final Set<String> dependencies;

        RecordingModule(String id, Set<String> dependencies) {
            this.id = id;
            this.dependencies = dependencies;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public Set<String> dependencies() {
            return dependencies;
        }

        @Override
        public void enable() {
            calls.add("+" + id);
        }

        @Override
        public void disable() {
            calls.add("-" + id);
        }
    }
}
