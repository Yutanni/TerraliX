package br.com.terralix.config;

/** Um arquivo de configuração não pôde ser lido. A mensagem é escrita para o administrador. */
public final class ConfigException extends Exception {

    private static final long serialVersionUID = 1L;

    public ConfigException(String message) {
        super(message);
    }

    public ConfigException(String message, Throwable cause) {
        super(message, cause);
    }
}
