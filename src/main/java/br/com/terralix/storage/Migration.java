package br.com.terralix.storage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Um passo na evolução da estrutura do banco. Depois de publicada, uma migração não muda mais:
 * qualquer ajuste entra em uma migração nova.
 */
public record Migration(int version, String name, List<String> statements) {

    public Migration {
        statements = List.copyOf(statements);
    }

    static Migration fromResource(int version, String name, String resource) {
        try (InputStream in = Migration.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new StorageException("Migração ausente no jar: " + resource);
            }
            return new Migration(version, name, parse(new String(in.readAllBytes(), StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new StorageException("Não foi possível ler a migração " + resource, e);
        }
    }

    /**
     * Separa o script em comandos. Regras do formato: comentários ocupam a linha inteira e todo
     * comando termina com {@code ;} no fim da linha.
     */
    static List<String> parse(String script) {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String line : script.lines().toList()) {
            String text = line.strip();
            if (text.isEmpty() || text.startsWith("--")) {
                continue;
            }
            current.append(line).append('\n');
            if (text.endsWith(";")) {
                String statement = current.toString().strip();
                statements.add(statement.substring(0, statement.length() - 1));
                current.setLength(0);
            }
        }
        if (!current.isEmpty()) {
            throw new StorageException("Comando sem ';' no fim: " + current);
        }
        return statements;
    }
}
