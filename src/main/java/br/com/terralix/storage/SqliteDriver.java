package br.com.terralix.storage;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HexFormat;
import java.util.Properties;
import org.jspecify.annotations.Nullable;

/**
 * Escolhe o driver do SQLite. O dos servidores antigos não tem comandos que o plugin usa, então nesses ele baixa um
 * mais novo na primeira vez, e o mantém separado para não mudar o banco dos outros plugins.
 */
final class SqliteDriver {

    private static final int MAJOR = 3;
    /** A primeira com RETURNING e DROP COLUMN. */
    private static final int MINOR = 35;

    private static final String JAR = "sqlite-jdbc-3.49.1.0.jar";
    private static final String SOURCE = "https://repo1.maven.org/maven2/org/xerial/sqlite-jdbc/3.49.1.0/" + JAR;
    private static final String SHA_256 = "5c8609d2ca341deb8c6f71778974b5ba4995c7d32d7c7c89d9392a3e72c39291";
    private static final int TIMEOUT_MILLIS = 30_000;

    /** O driver baixado, se foi preciso. */
    private static @Nullable Driver own;

    private SqliteDriver() {
    }

    /** @param libraries onde guardar o driver baixado */
    static synchronized Connection connect(String url, Path libraries) throws SQLException {
        if (own == null && !isServerDriverRecent()) {
            own = load(libraries.resolve(JAR));
        }
        return own == null ? DriverManager.getConnection(url) : own.connect(url, new Properties());
    }

    private static boolean isServerDriverRecent() {
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            return false;
        }
        try (Connection memory = DriverManager.getConnection("jdbc:sqlite::memory:");
             Statement statement = memory.createStatement();
             ResultSet result = statement.executeQuery("SELECT sqlite_version()")) {
            return result.next() && isRecent(result.getString(1));
        } catch (SQLException | LinkageError e) {
            // O driver antigo não roda em qualquer computador. O nosso roda em mais.
            return false;
        }
    }

    static boolean isRecent(String version) {
        String[] parts = version.split("\\.");
        int major = Integer.parseInt(parts[0]);
        return major > MAJOR || major == MAJOR && Integer.parseInt(parts[1]) >= MINOR;
    }

    private static Driver load(Path jar) throws SQLException {
        try {
            if (!Files.exists(jar)) {
                download(jar);
            }
            // Sem o servidor como pai, senão viria o driver antigo. Fica aberto enquanto o servidor roda.
            URLClassLoader loader = new URLClassLoader(new URL[] {jar.toUri().toURL()},
                    ClassLoader.getSystemClassLoader().getParent());
            return (Driver) Class.forName("org.sqlite.JDBC", true, loader).getDeclaredConstructor().newInstance();
        } catch (IOException e) {
            throw new StorageException("O SQLite deste servidor é antigo demais, e não foi possível baixar um mais novo ("
                    + e + "). Baixe " + SOURCE + " e coloque o arquivo em " + jar.getParent() + ".", e);
        } catch (ReflectiveOperationException e) {
            throw new SQLException("O arquivo " + jar + " não é o driver do SQLite", e);
        }
    }

    private static void download(Path jar) throws IOException {
        Files.createDirectories(jar.getParent());
        Path partial = jar.resolveSibling(jar.getFileName() + ".parcial");
        HttpURLConnection connection = (HttpURLConnection) URI.create(SOURCE).toURL().openConnection();
        connection.setConnectTimeout(TIMEOUT_MILLIS);
        connection.setReadTimeout(TIMEOUT_MILLIS);
        try (InputStream input = connection.getInputStream()) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            Files.copy(new DigestInputStream(input, digest), partial, StandardCopyOption.REPLACE_EXISTING);
            if (!HexFormat.of().formatHex(digest.digest()).equals(SHA_256)) {
                throw new IOException("o arquivo baixado não é o esperado");
            }
            Files.move(partial, jar, StandardCopyOption.REPLACE_EXISTING);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        } finally {
            Files.deleteIfExists(partial);
        }
    }
}
