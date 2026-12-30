package br.com.terralix.platform;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

/** Um bloco e a variação dele, do jeito que o servidor guarda. */
public sealed interface BlockLook {

    Material material();

    /** Como fica no registro de blocos. */
    String text();

    /** Põe no mundo sem atualizar os vizinhos: areia não cai e a água não corre. */
    void place(Block block);

    /** Mostra só para um jogador, sem mudar o mundo. */
    void show(Player player, Location at);

    /** Da 1.13 em diante. */
    record Named(BlockData data) implements BlockLook {

        @Override
        public Material material() {
            return data.getMaterial();
        }

        @Override
        public String text() {
            return data.getAsString();
        }

        @Override
        public void place(Block block) {
            block.setBlockData(data, false);
        }

        @Override
        public void show(Player player, Location at) {
            player.sendBlockChange(at, data);
        }
    }

    /** Até a 1.12, com a variação em um número. */
    @SuppressWarnings("deprecation")
    record Numbered(Material material, byte variant) implements BlockLook {

        @Override
        public String text() {
            // O conversor para Java 8 erra ao juntar um byte direto no texto.
            return material.name() + ":" + Byte.toString(variant);
        }

        @Override
        public void place(Block block) {
            BlockState state = block.getState();
            state.setType(material);
            state.setRawData(variant);
            state.update(true, false);
        }

        @Override
        public void show(Player player, Location at) {
            player.sendBlockChange(at, material, variant);
        }
    }
}
