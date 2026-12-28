package br.com.terralix.admin.importer;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Um terreno como o GriefPrevention guarda.
 *
 * @param parent     o terreno de que ele é uma parte
 * @param owner      {@code null} em um terreno da administração
 * @param managers   quem podia dar permissões a outros
 * @param everyone   o que qualquer pessoa podia fazer
 * @param restricted se uma parte ignora as permissões do terreno em volta
 * @param groups     quantas permissões eram de um grupo, que o TerraliX não tem
 */
record ForeignClaim(long id, @Nullable Long parent, String world, int minX, int minZ, int maxX, int maxZ, @Nullable UUID owner,
                    Map<UUID, Trust> people, Set<UUID> managers, @Nullable Trust everyone, boolean restricted, int groups) {
}
