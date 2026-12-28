package br.com.terralix.permissions;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Cargos de um terreno, do menor para o maior. Os nomes vão para o banco: não os mude.
 *
 * <p>{@link #VISITOR} é quem não faz parte do terreno e {@link #OWNER} é o proprietário. Nenhum
 * dos dois é gravado como membro.
 */
public enum ClaimRole {
    VISITOR("visitante"),
    MEMBER("membro"),
    BUILDER("construtor"),
    MODERATOR("moderador"),
    ADMIN("administrador"),
    OWNER("dono");

    /** Cargos que um membro pode ter. */
    public static final List<ClaimRole> ASSIGNABLE = List.of(MEMBER, BUILDER, MODERATOR, ADMIN);
    /** Cargos que têm permissões configuráveis; o proprietário sempre pode tudo. */
    public static final List<ClaimRole> CONFIGURABLE = List.of(VISITOR, MEMBER, BUILDER, MODERATOR, ADMIN);

    private final String id;

    ClaimRole(String id) {
        this.id = id;
    }

    /** Nome usado nos comandos e nos arquivos de configuração. */
    public String id() {
        return id;
    }

    public static Optional<ClaimRole> byId(String id) {
        return Arrays.stream(values()).filter(role -> role.id.equalsIgnoreCase(id)).findFirst();
    }

    public boolean isAtLeast(ClaimRole other) {
        return compareTo(other) >= 0;
    }

    /** O cargo de membro acima deste, se houver. */
    public Optional<ClaimRole> promoted() {
        return neighbor(1);
    }

    /** O cargo de membro abaixo deste, se houver. */
    public Optional<ClaimRole> demoted() {
        return neighbor(-1);
    }

    private Optional<ClaimRole> neighbor(int step) {
        int index = ASSIGNABLE.indexOf(this) + step;
        return ASSIGNABLE.contains(this) && index >= 0 && index < ASSIGNABLE.size()
                ? Optional.of(ASSIGNABLE.get(index))
                : Optional.empty();
    }
}
