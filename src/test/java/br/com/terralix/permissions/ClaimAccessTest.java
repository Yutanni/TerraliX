package br.com.terralix.permissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import br.com.terralix.admin.BypassService;
import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimArea;
import br.com.terralix.claims.subdivision.Subdivision;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A ordem em que as regras são consultadas. */
class ClaimAccessTest extends PluginTest {

    private static final UUID OWNER = new UUID(0, 1);
    private static final UUID FRIEND = new UUID(0, 2);
    private static final List<ClaimAction> CHESTS = List.of(ClaimAction.CONTAINER);
    private static final RuleSubject PLAYER = new RuleSubject.Player(FRIEND);

    private ClaimAccess access;
    private Claim claim;
    private Subdivision room;

    @BeforeEach
    void create() {
        access = new ClaimAccess(new BypassService((AuditLog) null), plugin::settings);
        claim = new Claim(1, OWNER, new ClaimArea(new UUID(0, 9), 0, 0, 9, 9), "Casa", "", Instant.EPOCH);
        room = new Subdivision(1, "Quarto", new Subdivision.Box(0, 0, 0, 4, 9, 4), false, false, PermissionRules.NONE);
    }

    @Test
    void cadaCargoComecaComOPadraoDoArquivo() {
        assertFalse(allows(claim, null));
        assertFalse(allows(claim.withMember(FRIEND, ClaimRole.MEMBER), null));
        assertTrue(allows(claim.withMember(FRIEND, ClaimRole.BUILDER), null));
        assertTrue(access.allows(claim, null, OWNER, ClaimAction.CONTAINER));
        assertTrue(access.allows(claim.withMember(FRIEND, ClaimRole.MEMBER), null, FRIEND, ClaimAction.DOOR));
    }

    @Test
    void aRegraMaisEspecificaVence() {
        Claim builder = claim.withMember(FRIEND, ClaimRole.BUILDER);
        Claim roleDenied = builder.withRules(rule(new RuleSubject.Role(ClaimRole.BUILDER), false));
        assertFalse(allows(roleDenied, null));
        Claim playerAllowed = roleDenied.withRules(roleDenied.rules().with(PLAYER, CHESTS, true));
        assertTrue(allows(playerAllowed, null));

        // O que é da subdivisão vem antes do que é do terreno, mesmo sendo uma regra de cargo.
        Subdivision roomRole = room.withRules(rule(new RuleSubject.Role(ClaimRole.BUILDER), false));
        assertFalse(allows(playerAllowed, roomRole));
        assertTrue(allows(playerAllowed, room));
        assertTrue(allows(playerAllowed, roomRole.withRules(roomRole.rules().with(PLAYER, CHESTS, true))));
        assertTrue(access.allows(playerAllowed, roomRole, OWNER, ClaimAction.CONTAINER));
    }

    @Test
    void subdivisaoRestritaIgnoraOCargo() {
        Subdivision restricted = room.withRestricted(true);
        Claim allowedInClaim = claim.withMember(FRIEND, ClaimRole.MODERATOR).withRules(rule(PLAYER, true));
        assertFalse(allows(allowedInClaim, restricted));
        assertTrue(allows(allowedInClaim, restricted.withRules(rule(PLAYER, true))));
        assertTrue(allows(claim.withMember(FRIEND, ClaimRole.ADMIN), restricted));
    }

    @Test
    void apagarARegraVoltaAoPadrao() {
        PermissionRules rules = rule(PLAYER, true);
        assertEquals(PermissionRules.NONE, rules.with(PLAYER, CHESTS, null));
        assertEquals(PermissionRules.NONE, rules.without(FRIEND));
        Claim shared = claim.withMember(FRIEND, ClaimRole.ADMIN).withRules(rules)
                .withSubdivision(room.withRules(rules));
        assertEquals(claim.withSubdivision(room), shared.without(FRIEND));
        assertEquals(ClaimRole.OWNER, shared.withOwner(FRIEND).roleOf(FRIEND));
        assertEquals(ClaimRole.VISITOR, shared.withOwner(FRIEND).roleOf(OWNER));
    }

    private boolean allows(Claim in, Subdivision subdivision) {
        return access.allows(in, subdivision, FRIEND, ClaimAction.CONTAINER);
    }

    private static PermissionRules rule(RuleSubject subject, boolean allowed) {
        return PermissionRules.NONE.with(subject, CHESTS, allowed);
    }
}
