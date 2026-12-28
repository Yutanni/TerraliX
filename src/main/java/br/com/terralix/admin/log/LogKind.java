package br.com.terralix.admin.log;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/** Os tipos de registro que se pode procurar. */
public enum LogKind {

    BREAK("quebrar", "BLOCK_BREAK"),
    PLACE("colocar", "BLOCK_PLACE"),
    /** Mudanças sem um jogador quebrando ou colocando direto: baldes, fogo, explosões e criaturas. */
    CHANGE("mudar", "BLOCK_CHANGE"),
    CONTAINER("bau", "CONTAINER_OPEN"),
    KILL("matar", "ENTITY_KILL"),
    INTRUSION("invasao", "INTRUSION"),
    /** O que muda o terreno em si: nome, tamanho, membros, permissões, aluguel e assim por diante. */
    MANAGEMENT("gestao", "");

    /** Os que mudam blocos e por isso podem ser desfeitos. */
    public static final Set<LogKind> BLOCKS = EnumSet.of(BREAK, PLACE, CHANGE);

    private final String id;
    private final String action;

    LogKind(String id, String action) {
        this.id = id;
        this.action = action;
    }

    /** Nome usado nos comandos e nas mensagens. */
    public String id() {
        return id;
    }

    /** Como o tipo fica no banco. */
    public String action() {
        return action;
    }

    public static Optional<LogKind> byId(String id) {
        return Arrays.stream(values()).filter(kind -> kind.id.equalsIgnoreCase(id)).findFirst();
    }

    public static LogKind of(String action) {
        return Arrays.stream(values()).filter(kind -> kind.action.equals(action)).findFirst().orElse(MANAGEMENT);
    }
}
