package br.com.terralix.commands;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.admin.log.LogEntry;
import br.com.terralix.admin.log.LogFilter;
import br.com.terralix.admin.log.LogKind;
import br.com.terralix.utils.Api;
import br.com.terralix.utils.Durations;
import br.com.terralix.utils.Materials;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** Os filtros de {@code /terreno logs} e {@code /terreno admin rollback}, e como cada registro aparece. */
public final class LogQuery {

    static final List<String> KEYS = List.of("jogador", "acao", "tempo", "raio");

    private static final int MAX_RADIUS = 200;
    private static final boolean TRANSLATION_KEYS = Api.has(Material.class, "getTranslationKey");

    private final CommandSupport support;

    public LogQuery(CommandSupport support) {
        this.support = support;
    }

    RequiredArgumentBuilder<CommandSender, String> argument(Server server) {
        return Filters.argument(KEYS, key -> switch (key) {
            case "jogador" -> server.getOnlinePlayers().stream().map(Player::getName).toList();
            case "acao" -> Arrays.stream(LogKind.values()).map(LogKind::id).toList();
            case "tempo" -> List.of("30m", "12h", "7d");
            case "raio" -> List.of("5", "20");
            default -> List.of();
        });
    }

    /** Vazio se algum filtro não vale; nesse caso o jogador já foi avisado. */
    Optional<LogFilter> filter(Player player, Filters filters) {
        LogFilter filter = LogFilter.ALL;
        if (filters.get("jogador").isPresent()) {
            Optional<UUID> target = support.target(player, filters.get("jogador").get(), List.of());
            if (target.isEmpty()) {
                return Optional.empty();
            }
            filter = filter.by(target.get());
        }
        if (filters.get("acao").isPresent()) {
            Optional<LogKind> kind = LogKind.byId(filters.get("acao").get());
            if (kind.isEmpty()) {
                support.send(player, "logs.acao-desconhecida", unparsed("acoes",
                        support.words(Arrays.stream(LogKind.values()).map(LogKind::id).toList())));
                return Optional.empty();
            }
            filter = filter.of(Set.of(kind.get()));
        }
        if (filters.get("tempo").isPresent()) {
            Optional<Duration> time = Durations.parse(filters.get("tempo").get());
            if (time.isEmpty()) {
                support.send(player, "logs.tempo-invalido");
                return Optional.empty();
            }
            filter = filter.since(Instant.now().minus(time.get()));
        }
        if (filters.get("raio").isPresent()) {
            int radius;
            try {
                radius = Integer.parseInt(filters.get("raio").get());
            } catch (NumberFormatException e) {
                radius = 0;
            }
            if (radius < 1 || radius > MAX_RADIUS) {
                support.send(player, "logs.raio-invalido", unparsed("maximo", String.valueOf(MAX_RADIUS)));
                return Optional.empty();
            }
            filter = filter.near(AuditLog.Position.of(player.getLocation()), radius);
        }
        return Optional.of(filter);
    }

    /** Uma linha, com os detalhes ao passar o mouse. */
    public Component line(LogEntry entry) {
        LogKind kind = entry.kind();
        AuditLog.Position at = entry.position();
        Component line = support.text(entry.rolledBack() ? "logs.linha-desfeita" : "logs.linha",
                unparsed("data", CommandSupport.date(entry.when())),
                unparsed("jogador", entry.actor() == null ? "-" : support.name(entry.actor())),
                component("acao", kind == LogKind.MANAGEMENT ? management(entry.action()) : support.text("logs.acao." + kind.id())),
                component("bloco", blocks(entry)),
                unparsed("lugar", at == null ? "" : "(" + at.x() + ", " + at.y() + ", " + at.z() + ")"));
        String details = entry.details();
        return details == null || details.isEmpty() ? line : line.hoverEvent(support.details(details));
    }

    private Component management(String action) {
        String key = "logs.gestao." + action;
        return support.hasText(key) ? support.text(key) : Component.text(action);
    }

    private Component blocks(LogEntry entry) {
        String before = entry.before();
        String after = entry.after();
        if (before == null && after == null) {
            return entry.kind() == LogKind.MANAGEMENT || entry.details() == null
                    ? Component.empty() : support.details(entry.details());
        }
        return entry.kind() == LogKind.CHANGE
                ? block(before).append(Component.text(" → ")).append(block(after))
                : block(entry.kind() == LogKind.BREAK ? before : after);
    }

    /** O nome do bloco no idioma de quem lê. */
    private static Component block(@Nullable String data) {
        if (data == null) {
            return Component.text("?");
        }
        Material material = Materials.ofBlock(data);
        if (material == null) {
            return Component.text(data);
        }
        String name = material.name().toLowerCase(Locale.ROOT);
        return Component.translatable(TRANSLATION_KEYS ? material.getTranslationKey()
                : Api.FLATTENED ? "block.minecraft." + name : name);
    }
}
