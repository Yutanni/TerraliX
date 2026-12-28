package br.com.terralix.commands;

import static br.com.terralix.commands.CommandSupport.choice;
import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimFlag;
import br.com.terralix.claims.flight.FlightService;
import br.com.terralix.config.FlagSettings;
import br.com.terralix.config.Settings;
import br.com.terralix.core.Context;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.protection.ProtectionModule;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** O que pode acontecer no terreno: as regras do dono e o voo de quem faz parte. */
public final class FlagCommands implements CommandGroup {

    /** Volta a regra ao que o servidor escolheu. */
    public static final String DEFAULT = "padrao";
    private static final List<String> VALUES = List.of(CommandSupport.YES, CommandSupport.NO, DEFAULT);

    private final CommandSupport support;
    private final Context context;
    private final FlightService flights;

    public FlagCommands(CommandSupport support, Context context, FlightService flights) {
        this.support = support;
        this.context = context;
        this.flights = flights;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        LiteralArgumentBuilder<CommandSourceStack> flags =
                action("regras", Permissions.CLAIM_FLAGS, support.player(ProtectionModule.ID, this::list));
        for (ClaimFlag flag : ClaimFlag.values()) {
            flags.then(action(flag.id(), Permissions.CLAIM_FLAGS,
                    support.usage("/terreno regras " + flag.id() + " <" + String.join("|", VALUES) + ">"))
                    .then(choice("valor", VALUES).executes(support.run(ProtectionModule.ID,
                            (p, c) -> set(p, flag, getString(c, "valor"))))));
        }
        return List.of(flags, action("voar", Permissions.FLIGHT, support.player(FlightService.MODULE, this::toggleFlight)));
    }

    private void list(Player player) {
        support.claimHere(player, ClaimRole.MEMBER).ifPresent(claim -> {
            FlagSettings rules = context.settings().get().flags();
            boolean manages = support.isAtLeast(player, claim, ClaimRole.ADMIN);
            support.send(player, "regras.titulo", unparsed("terreno", claim.name()));
            for (ClaimFlag flag : ClaimFlag.values()) {
                boolean on = rules.isOn(claim, flag);
                boolean locked = rules.locked().contains(flag);
                String kind = locked ? "travada" : manages ? "clicavel" : "linha";
                support.send(player, "regras." + kind, component("estado", support.text(on ? "regras.ligada" : "regras.desligada")),
                        component("nome", support.text("regras.nome." + flag.id())),
                        component("explicacao", support.text("regras.explicacao." + flag.id())), unparsed("regra", support.commandWord(flag.id())),
                        unparsed("valor", on ? CommandSupport.NO : CommandSupport.YES),
                        component("propria", support.text(claim.flags().containsKey(flag) && !locked
                                ? "regras.mudada" : "regras.igual")));
            }
            support.send(player, manages ? "regras.rodape" : "regras.rodape-membro");
        });
    }

    private void set(Player player, ClaimFlag flag, String value) {
        if (!VALUES.contains(value.toLowerCase(Locale.ROOT))) {
            support.sendUsage(player, "/terreno regras " + flag.id() + " <" + String.join("|", VALUES) + ">");
            return;
        }
        if (context.settings().get().flags().locked().contains(flag)) {
            support.send(player, "regras.nao-muda", component("nome", support.text("regras.nome." + flag.id())));
            return;
        }
        @Nullable Boolean enabled = value.equalsIgnoreCase(DEFAULT) ? null : value.equalsIgnoreCase(CommandSupport.YES);
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim -> support.whenDone(player,
                context.claims().setFlag(claim, flag, enabled, player.getUniqueId()), ignored ->
                        context.claims().byId(claim.id()).ifPresent(changed -> changed(player, claim, changed, flag))));
    }

    private void changed(Player player, Claim before, Claim now, ClaimFlag flag) {
        FlagSettings rules = context.settings().get().flags();
        boolean on = rules.isOn(now, flag);
        support.send(player, on ? "regras.ligou" : "regras.desligou", unparsed("terreno", now.name()),
                component("nome", support.text("regras.nome." + flag.id())));
        // Ninguém pode ser pego de surpresa por uma briga que não era possível um instante atrás.
        if (flag == ClaimFlag.PVP && on != rules.isOn(before, flag)) {
            context.server().getOnlinePlayers().stream()
                    .filter(other -> !other.equals(player) && now.equals(context.claims().at(other.getLocation())))
                    .forEach(other -> support.send(other, on ? "regras.pvp-ligado" : "regras.pvp-desligado",
                            unparsed("terreno", now.name())));
        }
    }

    // Voo

    private void toggleFlight(Player player) {
        boolean wanted = !flights.isWanted(player);
        if (wanted) {
            Claim here = context.claims().at(player.getLocation());
            Optional<FlightService.Problem> problem = here == null ? Optional.empty() : flights.check(player, here);
            if (problem.isPresent()) {
                switch (problem.get()) {
                    case NOT_A_MEMBER -> support.send(player, "voo.nao-participa");
                    case LEVEL -> support.send(player, "voo.nivel",
                            unparsed("nivel", flights.requiredLevel().map(Settings.Level::name).orElse("-")));
                    case COMBAT -> support.send(player, "voo.combate");
                }
                return;
            }
        }
        support.whenDone(player, flights.setWanted(player, wanted),
                ignored -> support.send(player, wanted ? "voo.ligado" : "voo.desligado"));
    }
}
