package br.com.terralix.claims;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.config.Messages;
import br.com.terralix.config.Settings;
import java.util.UUID;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;

/** Explica ao jogador por que uma área foi recusada. */
public final class ProblemText {

    private final ClaimService claims;
    private final Supplier<Settings> settings;
    private final Supplier<Messages> messages;

    public ProblemText(ClaimService claims, Supplier<Settings> settings, Supplier<Messages> messages) {
        this.claims = claims;
        this.settings = settings;
        this.messages = messages;
    }

    /**
     * @param owner  de quem é ou vai ser o terreno
     * @param limits nível do terreno, que define a área máxima
     */
    public Component of(ClaimProblem problem, ClaimArea area, UUID owner, Settings.Level limits) {
        Settings.Claims rules = settings.get().claims();
        String key = "terreno.problema." + switch (problem) {
            case WORLD_NOT_ALLOWED -> "mundo";
            case TOO_NARROW -> "estreito";
            case TOO_LARGE -> "grande";
            case TOO_MANY_CLAIMS -> "quantidade";
            case OVER_BALANCE -> "saldo";
            case OVERLAPS -> "sobreposicao";
            case CUTS_SUBDIVISION -> "subterreno";
            case NAME_TAKEN -> "nome";
            case PLEDGED -> "comprometido";
        };
        return messages.get().get(key,
                unparsed("largura", String.valueOf(area.width())),
                unparsed("comprimento", String.valueOf(area.length())),
                unparsed("blocos", String.valueOf(area.blocks())),
                unparsed("lado", String.valueOf(rules.minSide())),
                unparsed("maximo", Settings.Level.text(limits.maxArea())),
                unparsed("quantidade", String.valueOf(claims.maxClaims(owner))),
                unparsed("saldo", String.valueOf(claims.balance(owner))));
    }
}
