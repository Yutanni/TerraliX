package br.com.terralix.permissions;

import java.util.UUID;

/** A quem uma regra de permissão se aplica. */
public sealed interface RuleSubject {

    record Role(ClaimRole role) implements RuleSubject {
    }

    record Player(UUID id) implements RuleSubject {
    }
}
