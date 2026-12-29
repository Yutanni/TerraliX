package br.com.terralix.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.storage.backup.BackupService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletionException;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DatabaseTest {

    private static final Logger LOGGER = Logger.getAnonymousLogger();
    private static final int LATEST = 9;
    private static final String INSERT_CLAIM = """
            INSERT INTO claims (owner_uuid, world_uuid, min_x, min_z, max_x, max_z, name, created_at, last_activity_at)
            VALUES ('dono', 'mundo', 0, 0, 9, 9, 'Casa', 1, 1)""";

    @TempDir
    Path folder;

    @Test
    void criaTodasAsTabelasDaEspecificacao() {
        try (Database database = open()) {
            Set<String> tables = database.query(c -> {
                Set<String> names = new TreeSet<>();
                try (Statement s = c.createStatement(); ResultSet r = s.executeQuery(
                        "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'")) {
                    while (r.next()) {
                        names.add(r.getString(1));
                    }
                }
                return names;
            }).join();

            assertEquals(Set.of("claims", "claim_members", "claim_permissions", "claim_subdivisions", "claim_invites",
                    "homes", "warps", "teleport_requests", "claim_visits", "claim_logs", "player_settings",
                    "rental_contracts", "rental_guests", "pending_payouts", "rental_storage", "player_favorites",
                    "player_reputation", "player_achievements",
                    "player_extras", "claim_access_list", "player_blocks", "home_shares", "home_uses", "claim_ratings",
                    "claim_portals", "rental_offers", "rental_payments", "player_mail", "claim_inactivity",
                    "property_listings", "property_viewpoints", "property_proposals", "property_sales",
                    "property_auctions", "property_bids",
                    "property_financings", "property_visits", "property_favorites", "property_taxes",
                    "claim_flags", "block_balances", "claim_vaults", "claim_vault_entries", "imports",
                    "schema_migrations"), tables);
            assertEquals(LATEST, database.schemaVersion());
        }
    }

    @Test
    void dadosSobrevivemAoReinicio() {
        try (Database database = open()) {
            database.transaction(c -> execute(c, INSERT_CLAIM));
            // Sem join: close() precisa esperar a gravação pendente.
        }
        try (Database database = open()) {
            assertEquals(1, count(database, "claims"));
        }
    }

    @Test
    void transacaoComErroNaoDeixaNada() {
        try (Database database = open()) {
            CompletionException error = assertThrows(CompletionException.class, () -> database.transaction(c -> {
                execute(c, INSERT_CLAIM);
                return execute(c, "INSERT INTO tabela_inexistente VALUES (1)");
            }).join());

            assertInstanceOf(SQLException.class, error.getCause());
            assertEquals(0, count(database, "claims"));
            database.transaction(c -> execute(c, INSERT_CLAIM)).join();
            assertEquals(1, count(database, "claims"));
        }
    }

    @Test
    void excluirTerrenoRemoveDependentesMasGuardaLogs() {
        try (Database database = open()) {
            database.transaction(c -> {
                execute(c, INSERT_CLAIM);
                execute(c, "INSERT INTO claim_members VALUES (1, 'amigo', 'BUILDER', 'dono', 1)");
                execute(c, "INSERT INTO claim_logs (claim_id, action, created_at) VALUES (1, 'CLAIM_CREATED', 1)");
                return execute(c, "DELETE FROM claims");
            }).join();

            assertEquals(0, count(database, "claim_members"));
            assertEquals(1, count(database, "claim_logs"));
        }
    }

    @Test
    void permissaoDoTerrenoInteiroNaoSeRepete() {
        String insert = "INSERT INTO claim_permissions (claim_id, subject_type, subject, permission, allowed) "
                + "VALUES (1, 'ROLE', 'MEMBER', 'BUILD', 1)";
        try (Database database = open()) {
            database.transaction(c -> {
                execute(c, INSERT_CLAIM);
                return execute(c, insert);
            }).join();

            assertThrows(CompletionException.class, () -> database.transaction(c -> execute(c, insert)).join());
        }
    }

    @Test
    void migracaoPendenteFazBackupAntes() throws Exception {
        open().close();
        Migration next = new Migration(LATEST + 1, "teste", List.of("CREATE TABLE nova (id INTEGER)"));

        try (Database database = open(next)) {
            assertEquals(LATEST + 1, database.schemaVersion());
            assertEquals(0, count(database, "nova"));
        }
        assertEquals(1, backups("antes-da-estrutura-" + (LATEST + 1)).size());
    }

    @Test
    void contratosAntigosPassamParaOAluguelNovo() throws Exception {
        try (Database old = open(3)) {
            old.transaction(c -> {
                execute(c, INSERT_CLAIM);
                for (int id = 1; id <= 3; id++) {
                    execute(c, "INSERT INTO claim_subdivisions (id, claim_id, name, min_x, min_y, min_z, max_x, max_y, max_z, "
                            + "restricted, created_at) VALUES (" + id + ", 1, 'Loja " + id + "', 0, 0, 0, 1, 1, 1, 1, 1)");
                }
                execute(c, "INSERT INTO claim_rentals (id, subdivision_id, tenant_uuid, price, period_seconds, auto_renew, "
                        + "status, started_at, expires_at) VALUES (1, 1, 'bia', 100, 60, 1, 'ACTIVE', 5, 9), "
                        + "(2, 2, 'bia', 200, 60, 0, 'ACTIVE', 5, 9), (3, 3, 'bia', 300, 60, 0, 'EXPIRED', 5, 9)");
                execute(c, "INSERT INTO rental_offers (subdivision_id, price, period_seconds, created_at) VALUES (1, 100, 60, 1)");
                execute(c, "INSERT INTO rental_payments (rental_id, claim_id, place, payer_uuid, receiver_uuid, amount, kind, "
                        + "paid_at) VALUES (1, 1, 'Casa/Loja', 'bia', 'dono', 100, 'RENT', 5)");
                execute(c, "INSERT INTO claim_permissions (claim_id, subdivision_id, subject_type, subject, permission, allowed) "
                        + "VALUES (1, 1, 'PLAYER', 'bia', 'BUILD', 1), (1, 1, 'PLAYER', 'caio', 'BUILD', 1)");
                return null;
            }).join();
        }
        try (Database database = open()) {
            assertEquals(1, count(database, "rental_contracts WHERE id = 1 AND status = 'ACTIVE' AND payments = 0 "
                    + "AND ends_at IS NULL AND paid_until = 9 AND renewable = 1 AND deposit = 0"));
            assertEquals(1, count(database, "rental_contracts WHERE id = 2 AND status = 'ACTIVE' AND payments = 1 "
                    + "AND ends_at = 9 AND renewable = 0"));
            assertEquals(1, count(database, "rental_contracts WHERE id = 3 AND status = 'COMPLETED'"));
            assertEquals(1, count(database, "rental_guests WHERE contract_id = 1 AND player_uuid = 'caio'"));
            assertEquals(1, count(database, "rental_guests"));
            assertEquals(1, count(database, "rental_offers WHERE is_open = 1 AND payments = 1 AND sharing = 1"));
            assertEquals(1, count(database, "rental_payments WHERE kind = 'RENT' AND amount = 100"));
        }
    }

    @Test
    void semCorretoresAsVendasEOsAnunciosContinuam() throws Exception {
        try (Database old = open(5)) {
            old.transaction(c -> execute(c, INSERT_CLAIM)).join();
            old.transaction(c -> execute(c, "INSERT INTO property_listings (claim_id, seller_uuid, announcer_uuid, price, category, "
                    + "created_at) VALUES (1, 'ana', 'caio', 500, 'rural', 1)")).join();
            old.transaction(c -> execute(c, "INSERT INTO property_sales (claim_id, place, world_uuid, min_x, min_z, max_x, max_z, "
                    + "blocks, seller_uuid, buyer_uuid, broker_uuid, kind, price, tax, commission, sold_at) "
                    + "VALUES (1, 'Vila', 'w', 0, 0, 1, 1, 4, 'ana', 'bia', 'caio', 'FINANCED', 500, 0, 50, 1)")).join();
            old.transaction(c -> execute(c, "INSERT INTO property_commissions (sale_id, player_uuid, amount, paid_at) "
                    + "VALUES (1, 'caio', 50, 1)")).join();
            old.transaction(c -> execute(c, "INSERT INTO property_financings (sale_id, claim_id, seller_uuid, buyer_uuid, official, "
                    + "installment, installments, interval_days, due_at, tax_percent, broker_uuid, commission_percent, "
                    + "leader_percent, status) VALUES (1, 1, 'ana', 'bia', 0, 100, 4, 7, 9, 5, 'caio', 10, 0, 'OPEN')")).join();
        }

        try (Database database = open()) {
            assertEquals(1, count(database, "property_listings WHERE seller_uuid = 'ana' AND price = 500"));
            assertEquals(1, count(database, "property_sales WHERE buyer_uuid = 'bia' AND price = 500"));
            assertEquals(1, count(database, "property_financings WHERE installment = 100 AND tax_percent = 5"));
        }
    }

    @Test
    void quemJaTinhaTerrenosGanhaOsBlocosQueOcupa() throws Exception {
        try (Database old = open(6)) {
            old.transaction(c -> execute(c, INSERT_CLAIM)).join();
            old.transaction(c -> execute(c, "INSERT INTO claims (owner_uuid, world_uuid, min_x, min_z, max_x, max_z, name, "
                    + "created_at, last_activity_at) VALUES ('dono', 'mundo', 1000, 0, 2999, 1999, 'Reino', 1, 1)")).join();
            old.transaction(c -> execute(c, "INSERT INTO claims (owner_uuid, world_uuid, min_x, min_z, max_x, max_z, name, "
                    + "created_at, last_activity_at, abandoned_at) VALUES ('outro', 'mundo', 50, 0, 59, 9, 'Velho', 1, 1, 1)")).join();
        }
        try (Database database = open()) {
            assertEquals(1, count(database, "block_balances WHERE player_uuid = 'dono' AND granted = 10100 AND bought = 0"));
            assertEquals(1, count(database, "block_balances"));
        }
    }

    @Test
    void bancoDaFaseUmGanhaAEstruturaNova() throws Exception {
        try (Database old = open(1)) {
            old.transaction(c -> execute(c, INSERT_CLAIM)).join();
            assertEquals(1, old.schemaVersion());
        }

        try (Database database = open()) {
            assertEquals(LATEST, database.schemaVersion());
            assertEquals(1, count(database, "claims WHERE level = 1 AND abandoned_at IS NULL"));
            assertEquals(0, count(database, "claim_invites"));
        }
        assertEquals(1, backups("antes-da-estrutura-" + LATEST).size());
    }

    @Test
    void migracaoComErroNaoDeixaMudancaPelaMetade() {
        open().close();
        Migration broken = new Migration(LATEST + 1, "quebrada", List.of("CREATE TABLE nova (id INTEGER)", "ISTO NÃO É SQL"));

        assertThrows(StorageException.class, () -> open(broken));

        try (Database database = open()) {
            assertEquals(LATEST, database.schemaVersion());
            assertThrows(CompletionException.class, () -> count(database, "nova"));
        }
    }

    @Test
    void recusaBancoDeVersaoMaisNova() {
        open(new Migration(LATEST + 1, "futura", List.of("CREATE TABLE nova (id INTEGER)"))).close();

        StorageException error = assertThrows(StorageException.class, this::open);

        assertTrue(error.getMessage().contains("mais novo"), error.getMessage());
    }

    @Test
    void depoisDeFechadoRecusaTrabalho() {
        Database database = open();
        database.close();
        database.close();

        CompletionException error = assertThrows(CompletionException.class, () -> count(database, "claims"));
        assertInstanceOf(StorageException.class, error.getCause());
    }

    @Test
    void backupPodeSerAbertoEOsAntigosSaoApagados() throws Exception {
        Path folderOfBackups = folder.resolve("backups");
        Files.createDirectories(folderOfBackups);
        Files.writeString(folderOfBackups.resolve("backup-2020-01-01_00-00-00-000.db"), "antigo");
        Files.writeString(folderOfBackups.resolve("backup-do-admin.db"), "não apagar");

        Path created;
        try (Database database = open()) {
            database.transaction(c -> execute(c, INSERT_CLAIM)).join();
            created = new BackupService(database, folderOfBackups).create(1).join();
        }

        assertEquals(List.of(created.getFileName().toString(), "backup-do-admin.db"), backups("backup-"));
        try (Database copy = Database.open(new SqliteDialect(created), folderOfBackups, LOGGER)) {
            assertEquals(1, count(copy, "claims"));
        }
    }

    @Test
    void scriptIncompletoERecusado() {
        assertEquals(List.of("SELECT 1", "SELECT\n2"), Migration.parse("-- nota;\nSELECT 1;\n\nSELECT\n2;\n"));
        assertThrows(StorageException.class, () -> Migration.parse("SELECT 1"));
        assertFalse(new SqliteDialect(folder.resolve("x.db")).migrations().isEmpty());
    }

    private Database open(Migration... extra) {
        return open(Integer.MAX_VALUE, extra);
    }

    /** @param version última estrutura do plugin a usar, para simular uma versão antiga */
    private Database open(int version, Migration... extra) {
        SqliteDialect sqlite = new SqliteDialect(folder.resolve("teste.db"));
        SqlDialect dialect = new SqlDialect() {
            @Override
            public Connection connect() throws SQLException {
                return sqlite.connect();
            }

            @Override
            public List<Migration> migrations() {
                return Stream.concat(sqlite.migrations().stream().limit(version), Stream.of(extra)).toList();
            }

            @Override
            public void backup(Connection connection, Path target) throws SQLException {
                sqlite.backup(connection, target);
            }

            @Override
            public long sizeInBytes(Connection connection) throws SQLException {
                return sqlite.sizeInBytes(connection);
            }
        };
        return Database.open(dialect, folder.resolve("backups"), LOGGER);
    }

    private List<String> backups(String prefix) throws Exception {
        try (Stream<Path> files = Files.list(folder.resolve("backups"))) {
            return files.map(f -> f.getFileName().toString()).filter(n -> n.startsWith(prefix)).sorted().toList();
        }
    }

    private static int count(Database database, String table) {
        return database.query(c -> {
            try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT COUNT(*) FROM " + table)) {
                r.next();
                return r.getInt(1);
            }
        }).join();
    }

    private static Void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
        return null;
    }
}
