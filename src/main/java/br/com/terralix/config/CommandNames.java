package br.com.terralix.config;

/** Como os comandos aparecem para os jogadores. O código sempre usa os nomes em português. */
public interface CommandNames {

    CommandNames ORIGINAL = new CommandNames() {
        @Override
        public String translate(String command) {
            return command;
        }

        @Override
        public String word(String original) {
            return original;
        }
    };

    /** Traduz um comando ou a explicação de um, como {@code /terreno cor <cor>}. */
    String translate(String command);

    /** Traduz uma palavra que se digita em um comando, como o nome de uma permissão. */
    String word(String original);
}
