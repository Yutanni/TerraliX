package br.com.terralix.commands;

import static br.com.terralix.commands.CommandSupport.choice;
import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.BlockBalance;
import br.com.terralix.claims.ClaimsModule;
import br.com.terralix.core.Context;
import br.com.terralix.core.SimpleModule;
import br.com.terralix.gui.MenuService;
import br.com.terralix.protection.ProtectionModule;
import br.com.terralix.social.activity.Activities;
import br.com.terralix.social.activity.Activity;
import br.com.terralix.social.visit.VisitBook;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** Os primeiros passos de quem cria o primeiro terreno, um de cada vez. */
public final class TutorialCommands implements CommandGroup {

    public static final String MODULE = "tutorial";

    /**
     * @param id     a parte das mensagens em {@code tutorial.passo}
     * @param module o que precisa estar ligado para o passo fazer sentido
     */
    private record Step(String id, String module) {
    }

    private static final List<Step> STEPS = List.of(new Step("limites", ClaimsModule.ID), new Step("amigos", "membros"),
            new Step("regras", ProtectionModule.ID), new Step("crescer", BlockBalance.MODULE),
            new Step("visitas", VisitBook.MODULE), new Step("menu", MenuService.MODULE));
    private static final String END = "fim";
    private static final String SEEN = "tutorial";
    /** O aviso de que o terreno foi criado chega antes. */
    private static final Duration DELAY = Duration.ofSeconds(3);

    private final CommandSupport support;
    private final Context context;

    public TutorialCommands(CommandSupport support, Context context) {
        this.support = support;
        this.context = context;
    }

    public SimpleModule module() {
        Activities.Listener listener = this::happened;
        return new SimpleModule(MODULE, Set.of(ClaimsModule.ID), () -> context.activities().listen(listener),
                () -> context.activities().forget(listener));
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        return List.of(action("tutorial", Permissions.CLAIM_CREATE, support.player(MODULE, p -> show(p, "")))
                .then(choice("passo", STEPS.stream().map(Step::id).toList())
                        .executes(support.run(MODULE, (p, c) -> show(p, getString(c, "passo"))))));
    }

    private void happened(Activity activity, UUID id, @Nullable UUID other) {
        Player player = context.server().getPlayer(id);
        if (activity != Activity.CLAIM_CREATED || player == null || context.players().get(id, SEEN).isPresent()
                || context.claims().ownedBy(id).size() != 1) {
            return;
        }
        context.logFailure(context.players().set(id, SEEN, "visto"), "Falha ao gravar o tutorial.");
        context.tasks().later(DELAY, () -> {
            if (player.isOnline() && context.isActive(MODULE)) {
                show(player, "");
            }
        });
    }

    private void show(Player player, String id) {
        List<Step> steps = STEPS.stream().filter(step -> context.isActive(step.module())).toList();
        if (id.equalsIgnoreCase(END)) {
            support.send(player, "tutorial.fim");
            return;
        }
        int index = Math.max(0, steps.stream().map(Step::id).toList().indexOf(id));
        Step step = steps.get(index);
        boolean last = index == steps.size() - 1;
        support.send(player, "tutorial.titulo", component("progresso", progress(index, steps.size())),
                component("titulo", support.text("tutorial.passo." + step.id() + ".titulo")));
        support.send(player, "tutorial.passo." + step.id() + ".texto");
        support.send(player, "tutorial.botoes", component("acao", support.text("tutorial.passo." + step.id() + ".acao")),
                component("proximo", support.text(last ? "tutorial.terminar" : "tutorial.proximo",
                        unparsed("passo", last ? END : steps.get(index + 1).id()))));
    }

    private Component progress(int current, int total) {
        return Component.join(JoinConfiguration.noSeparators(), IntStream.range(0, total)
                .mapToObj(i -> support.text(i <= current ? "tutorial.feito" : "tutorial.falta")).toList());
    }
}
