package com.labellens.label_lens_backend.migration;

import org.flywaydb.core.Flyway;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * One-off copy of the legacy H2 file database into MySQL.
 * <ul>
 *     <li>Opens H2 READ-ONLY (the original file is never modified).</li>
 *     <li>Applies the Flyway schema to MySQL, then refuses to run if the target tables already contain data.</li>
 *     <li>Copies users, profiles, sessions and scan history with their original ids; timestamps are converted to UTC.</li>
 *     <li>Verifies row counts per table and prints a report.</li>
 * </ul>
 * Usage (from label-lens-backend, H2 driver comes from the test classpath):
 * <pre>
 * mvnw exec:java -Dexec.mainClass=com.labellens.label_lens_backend.migration.H2ToMySqlMigrator \
 *     -Dexec.args="--h2-file=./data/labellens --mysql-url=jdbc:mysql://localhost:3306/labellens --mysql-user=labellens --mysql-password=... [--dry-run]"
 * </pre>
 * MySQL settings default to DB_URL / DB_USERNAME / DB_PASSWORD.
 */
public final class H2ToMySqlMigrator {

    /** Copy order respects foreign keys. */
    private static final List<String> TABLES = List.of("app_users", "user_profiles", "auth_tokens", "scan_history");

    private H2ToMySqlMigrator() {
    }

    public static void main(String[] args) throws Exception {
        Map<String, String> options = parse(args);
        String h2File = options.getOrDefault("h2-file", "./data/labellens");
        String h2Url = options.getOrDefault("h2-url", "jdbc:h2:file:" + h2File + ";ACCESS_MODE_DATA=r;IFEXISTS=TRUE");
        String mysqlUrl = options.getOrDefault("mysql-url", System.getenv("DB_URL"));
        String mysqlUser = options.getOrDefault("mysql-user", System.getenv("DB_USERNAME"));
        String mysqlPassword = options.getOrDefault("mysql-password", System.getenv("DB_PASSWORD"));
        boolean dryRun = options.containsKey("dry-run");
        boolean skipSessions = options.containsKey("skip-sessions");
        ZoneId sourceZone = ZoneId.of(options.getOrDefault("source-zone", ZoneId.systemDefault().getId()));
        if (mysqlUrl == null || mysqlUser == null) {
            fail("MySQL connection not set: pass --mysql-url/--mysql-user/--mysql-password or set DB_URL/DB_USERNAME/DB_PASSWORD.");
        }

        System.out.println("Label Lens H2 -> MySQL migration");
        System.out.println("  source : " + h2Url.replaceAll("password=[^;]*", "password=***"));
        System.out.println("  target : " + mysqlUrl);
        System.out.println("  source timestamps without zone interpreted as: " + sourceZone);
        System.out.println("  mode   : " + (dryRun ? "DRY RUN (no changes)" : "COPY"));

        try (Connection h2 = DriverManager.getConnection(h2Url, options.getOrDefault("h2-user", "sa"),
                options.getOrDefault("h2-password", ""))) {
            Map<String, Integer> sourceCounts = new LinkedHashMap<>();
            for (String table : TABLES) {
                sourceCounts.put(table, tableExists(h2, table) ? count(h2, table) : -1);
            }
            System.out.println("Source rows: " + sourceCounts);
            if (dryRun) {
                System.out.println("Dry run finished. Nothing was written.");
                return;
            }

            Flyway.configure().dataSource(mysqlUrl, mysqlUser, mysqlPassword)
                    .locations("classpath:db/migration")
                    .placeholders(Map.of("text_type", "LONGTEXT", "blob_type", "LONGBLOB"))
                    .load().migrate();

            try (Connection mysql = DriverManager.getConnection(mysqlUrl, mysqlUser, mysqlPassword)) {
                for (String table : TABLES) {
                    if (count(mysql, table) > 0) {
                        fail("Target table '" + table + "' already contains data. Migrate into an empty database "
                                + "to avoid duplicates (nothing was copied).");
                    }
                }
                mysql.setAutoCommit(false);
                Map<String, Integer> copied = new LinkedHashMap<>();
                try {
                    for (String table : TABLES) {
                        if (sourceCounts.get(table) < 0) {
                            System.out.println("  " + table + ": not present in H2, skipped");
                            copied.put(table, 0);
                            continue;
                        }
                        if (skipSessions && table.equals("auth_tokens")) {
                            System.out.println("  auth_tokens: skipped (--skip-sessions); users will sign in again");
                            copied.put(table, 0);
                            continue;
                        }
                        copied.put(table, copyTable(h2, mysql, table, sourceZone));
                    }
                    try (Statement statement = mysql.createStatement()) {
                        int legacy = statement.executeUpdate("UPDATE scan_history SET extraction_method = "
                                + "COALESCE(text_source, 'legacy') WHERE extraction_method IS NULL");
                        System.out.println("  scan_history: extraction_method set for " + legacy + " row(s)");
                    }
                    mysql.commit();
                } catch (Exception e) {
                    mysql.rollback();
                    throw e;
                }
                System.out.println("Verification:");
                boolean ok = true;
                for (String table : TABLES) {
                    int target = count(mysql, table);
                    int expected = copied.get(table);
                    boolean match = target == expected;
                    ok &= match;
                    System.out.printf(Locale.ROOT, "  %-14s source=%-6d copied=%-6d target=%-6d %s%n", table,
                            Math.max(sourceCounts.get(table), 0), expected, target, match ? "OK" : "MISMATCH");
                }
                if (!ok) {
                    fail("Row counts do not match. Review the output above.");
                }
                System.out.println("Migration completed successfully. The H2 file was not modified.");
            }
        }
    }

    private static int copyTable(Connection h2, Connection mysql, String table, ZoneId sourceZone) throws SQLException {
        Set<String> targetColumns = columns(mysql, table);
        try (Statement select = h2.createStatement(); ResultSet rows = select.executeQuery("SELECT * FROM " + table)) {
            ResultSetMetaData meta = rows.getMetaData();
            List<String> shared = new ArrayList<>();
            Map<String, Integer> sourceTypes = new HashMap<>();
            for (int i = 1; i <= meta.getColumnCount(); i++) {
                String column = meta.getColumnName(i).toLowerCase(Locale.ROOT);
                if (targetColumns.contains(column)) {
                    shared.add(column);
                    sourceTypes.put(column, meta.getColumnType(i));
                }
            }
            String sql = "INSERT INTO " + table + " (" + String.join(", ", shared) + ") VALUES ("
                    + String.join(", ", shared.stream().map(c -> "?").toList()) + ")";
            int copied = 0;
            try (PreparedStatement insert = mysql.prepareStatement(sql)) {
                while (rows.next()) {
                    for (int i = 0; i < shared.size(); i++) {
                        String column = shared.get(i);
                        insert.setObject(i + 1, convert(rows, column, sourceTypes.get(column), sourceZone));
                    }
                    insert.addBatch();
                    if (++copied % 200 == 0) {
                        insert.executeBatch();
                    }
                }
                insert.executeBatch();
            }
            System.out.println("  " + table + ": copied " + copied + " row(s) (" + shared.size() + " columns)");
            return copied;
        }
    }

    /** Timestamps are written as UTC wall-clock values, matching how the application stores Instants. */
    private static Object convert(ResultSet rows, String column, int type, ZoneId sourceZone) throws SQLException {
        return switch (type) {
            case Types.TIMESTAMP_WITH_TIMEZONE -> {
                OffsetDateTime value = rows.getObject(column, OffsetDateTime.class);
                yield value == null ? null : LocalDateTime.ofInstant(value.toInstant(), ZoneOffset.UTC);
            }
            case Types.TIMESTAMP -> {
                LocalDateTime value = rows.getObject(column, LocalDateTime.class);
                yield value == null ? null : LocalDateTime.ofInstant(value.atZone(sourceZone).toInstant(), ZoneOffset.UTC);
            }
            case Types.CLOB, Types.NCLOB, Types.LONGVARCHAR -> rows.getString(column);
            case Types.BOOLEAN, Types.BIT -> {
                boolean value = rows.getBoolean(column);
                yield rows.wasNull() ? null : value;
            }
            default -> rows.getObject(column);
        };
    }

    private static Set<String> columns(Connection connection, String table) throws SQLException {
        Set<String> result = new LinkedHashSet<>();
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT * FROM " + table + " WHERE 1 = 0")) {
            ResultSetMetaData meta = rs.getMetaData();
            for (int i = 1; i <= meta.getColumnCount(); i++) {
                result.add(meta.getColumnName(i).toLowerCase(Locale.ROOT));
            }
        }
        return result;
    }

    private static boolean tableExists(Connection connection, String table) {
        try (Statement statement = connection.createStatement()) {
            statement.executeQuery("SELECT 1 FROM " + table + " WHERE 1 = 0").close();
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    private static int count(Connection connection, String table) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static Map<String, String> parse(String[] args) {
        Map<String, String> options = new HashMap<>();
        for (String arg : args) {
            if (!arg.startsWith("--")) {
                continue;
            }
            int eq = arg.indexOf('=');
            if (eq < 0) {
                options.put(arg.substring(2), "true");
            } else {
                options.put(arg.substring(2, eq), arg.substring(eq + 1));
            }
        }
        return options;
    }

    private static void fail(String message) {
        System.err.println("ERROR: " + message);
        System.exit(1);
    }
}
