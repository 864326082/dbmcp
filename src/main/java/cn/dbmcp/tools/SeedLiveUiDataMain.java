package cn.dbmcp.tools;

import cn.dbmcp.core.adapter.AbstractJdbcAdapter;
import cn.dbmcp.core.adapter.DatabaseAdapterFactory;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

public final class SeedLiveUiDataMain {
    private SeedLiveUiDataMain() {
    }

    public static void main(String[] args) throws Exception {
        Map<String, String> options = parseArgs(args);
        SeedConfig config = SeedConfig.from(options);

        AbstractJdbcAdapter adapter = requireJdbcAdapter(DbType.DAMENG);
        ConnectionDraft draft = new ConnectionDraft(
                null,
                "live-ui-seed",
                DbType.DAMENG,
                config.host(),
                config.port(),
                null,
                config.schema(),
                config.username(),
                config.password(),
                config.extraOptions(),
                true
        );

        try (Connection connection = adapter.open(draft)) {
            ensureTableExists(connection, config);
            int insertedRows = ensureSampleRows(connection, config);
            long totalRows = countRows(connection, config);
            System.out.println("SEEDED_TABLE " + config.schema() + "." + config.tableName());
            System.out.println("SEEDED_ROWS " + insertedRows);
            System.out.println("TOTAL_ROWS " + totalRows);
            System.out.println("PREVIEW_COLUMN " + config.previewColumn());
        }
        shutdownKnownJdbcCleanupThreads();
    }

    private static void ensureTableExists(Connection connection, SeedConfig config) throws Exception {
        DatabaseMetaData metaData = connection.getMetaData();
        try (ResultSet resultSet = metaData.getTables(null, config.schema(), config.tableName(), new String[]{"TABLE"})) {
            if (resultSet.next()) {
                return;
            }
        }

        String sql = """
                CREATE TABLE %s (
                    ID BIGINT NOT NULL,
                    CUSTOMER_NAME VARCHAR(64),
                    PHONE_NO VARCHAR(32),
                    EMAIL VARCHAR(128),
                    REGION_CODE VARCHAR(16),
                    ORDER_AMOUNT DECIMAL(18,2),
                    ACTIVE_FLAG CHAR(1),
                    CREATED_AT TIMESTAMP,
                    REMARK VARCHAR(200),
                    CONSTRAINT PK_%s PRIMARY KEY (ID)
                )
                """.formatted(qualifiedTable(connection, config.schema(), config.tableName()), config.tableName());
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static int ensureSampleRows(Connection connection, SeedConfig config) throws Exception {
        SampleRow[] rows = new SampleRow[]{
                new SampleRow(1, "Alice Zhang", "13800138000", "alice@example.com", "SH", "128.50", "Y", "seed row 1"),
                new SampleRow(2, "Bob Li", "13900139000", "bob@example.com", "BJ", "256.00", "N", "seed row 2"),
                new SampleRow(3, "Carol Wang", null, "carol@example.com", "SZ", "0.99", "Y", "seed row 3")
        };

        int inserted = 0;
        for (SampleRow row : rows) {
            if (rowExists(connection, config, row.id())) {
                continue;
            }
            String sql = """
                    INSERT INTO %s (ID, CUSTOMER_NAME, PHONE_NO, EMAIL, REGION_CODE, ORDER_AMOUNT, ACTIVE_FLAG, CREATED_AT, REMARK)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.formatted(qualifiedTable(connection, config.schema(), config.tableName()));
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setInt(1, row.id());
                statement.setString(2, row.customerName());
                statement.setString(3, row.phoneNo());
                statement.setString(4, row.email());
                statement.setString(5, row.regionCode());
                statement.setBigDecimal(6, new java.math.BigDecimal(row.orderAmount()));
                statement.setString(7, row.activeFlag());
                statement.setTimestamp(8, Timestamp.from(Instant.now()));
                statement.setString(9, row.remark());
                inserted += statement.executeUpdate();
            }
        }
        return inserted;
    }

    private static boolean rowExists(Connection connection, SeedConfig config, int id) throws Exception {
        String sql = "SELECT COUNT(*) FROM %s WHERE ID = ?".formatted(qualifiedTable(connection, config.schema(), config.tableName()));
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() && resultSet.getLong(1) > 0;
            }
        }
    }

    private static long countRows(Connection connection, SeedConfig config) throws Exception {
        String sql = "SELECT COUNT(*) FROM %s".formatted(qualifiedTable(connection, config.schema(), config.tableName()));
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            return resultSet.next() ? resultSet.getLong(1) : 0L;
        }
    }

    private static String qualifiedTable(Connection connection, String schemaName, String tableName) throws Exception {
        String quote = connection.getMetaData().getIdentifierQuoteString();
        return quoteIdentifier(quote, schemaName) + "." + quoteIdentifier(quote, tableName);
    }

    private static String quoteIdentifier(String quote, String identifier) {
        if (identifier == null || identifier.isBlank()) {
            return "";
        }
        if (quote == null || quote.isBlank() || " ".equals(quote)) {
            return identifier.trim();
        }
        return quote + identifier.trim().replace(quote, quote + quote) + quote;
    }

    private static void shutdownKnownJdbcCleanupThreads() {
        try {
            Class<?> cleanupThreadClass = Class.forName("com.mysql.cj.jdbc.AbandonedConnectionCleanupThread");
            try {
                cleanupThreadClass.getMethod("checkedShutdown").invoke(null);
            } catch (NoSuchMethodException ex) {
                cleanupThreadClass.getMethod("shutdown").invoke(null);
            }
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // No MySQL cleanup thread on the classpath or no shutdown hook available.
        }
    }

    private static AbstractJdbcAdapter requireJdbcAdapter(DbType dbType) {
        var adapter = new DatabaseAdapterFactory().get(dbType);
        if (adapter instanceof AbstractJdbcAdapter jdbcAdapter) {
            return jdbcAdapter;
        }
        throw new IllegalStateException(dbType + " does not support JDBC seeding");
    }

    private static Map<String, String> parseArgs(String[] args) {
        Map<String, String> options = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (!arg.startsWith("--")) {
                throw new IllegalArgumentException("Unexpected argument: " + arg + ". Expected --key value pairs.");
            }
            String key = arg.substring(2);
            if (i + 1 >= args.length || args[i + 1].startsWith("--")) {
                throw new IllegalArgumentException("Missing value for argument: " + arg);
            }
            options.put(key, args[++i]);
        }
        return options;
    }

    private record SeedConfig(String host,
                              int port,
                              String schema,
                              String username,
                              String password,
                              String extraOptions,
                              String tableName,
                              String previewColumn) {
        private static SeedConfig from(Map<String, String> options) {
            return new SeedConfig(
                    options.getOrDefault("host", "192.168.141.128"),
                    Integer.parseInt(options.getOrDefault("port", "5236")),
                    options.getOrDefault("schema", "SYSDBA"),
                    options.getOrDefault("username", "SYSDBA"),
                    options.getOrDefault("password", "Dbmcp123"),
                    options.get("extraOptions"),
                    options.getOrDefault("table", "DBMCP_UI_PREVIEW_SAMPLE"),
                    options.getOrDefault("previewColumn", "PHONE_NO")
            );
        }
    }

    private record SampleRow(int id,
                             String customerName,
                             String phoneNo,
                             String email,
                             String regionCode,
                             String orderAmount,
                             String activeFlag,
                             String remark) {
    }
}
