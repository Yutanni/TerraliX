package br.com.terralix.utils;

import org.bukkit.Sound;
import org.bukkit.entity.Player;

/** Toca um som só para um jogador. Os nomes mudaram na 1.9 e na 1.13. */
public final class Sounds {

    private Sounds() {
    }

    /** @param names do mais novo para o mais antigo; toca o primeiro que esta versão tiver */
    public static void play(Player player, float volume, float pitch, String... names) {
        for (String name : names) {
            try {
                // Sound já foi enum e hoje é interface, então só o campo é igual em todas as versões.
                player.playSound(player.getLocation(), (Sound) Sound.class.getField(name).get(null), volume, pitch);
                return;
            } catch (ReflectiveOperationException e) {
                // Esta versão usa outro nome.
            }
        }
    }
}
