package cn.dbmcp.tools;

import cn.dbmcp.core.adapter.AbstractJdbcAdapter;
import cn.dbmcp.core.adapter.DatabaseAdapterFactory;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;
import org.bson.Document;
import redis.clients.jedis.DefaultJedisClientConfig;
import redis.clients.jedis.HostAndPort;
import redis.clients.jedis.Jedis;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

public final class SeedSupportedDbSamplesMain {
    private static final String RELATIONAL_SAMPLE_TABLE = "DBMCP_UI_PREVIEW_SAMPLE";
    private static final String POSTGRES_SAMPLE_TABLE = "dbmcp_ui_preview_sample";
    private static final String MONGO_SAMPLE_COLLECTION = "dbmcp_ui_preview_sample";
    private static final String REDIS_STRING_KEY = "dbmcp_ui_preview_string";
    private static final String REDIS_HASH_KEY = "dbmcp_ui_preview_hash";
    private static final String REDIS_LIST_KEY = "dbmcp_ui_preview_list";
    private static final String REDIS_SET_KEY = "dbmcp_ui_preview_set";
    private static final String REDIS_ZSET_KEY = "dbmcp_ui_preview_zset";

    private static final List<SampleRow> SAMPLE_ROWS = List.of(
            new SampleRow(1001L, "Alice Zhang", "13800008000", "alice.zhang@example.com", "110101199001011234", "123456789", "alicewx01", "SH", "Shanghai Pudong Zhangjiang Tech Park 88", new BigDecimal("128.50"), "Y", "seed row 1"),
            new SampleRow(1002L, "Bob Chen", "13900009001", "bob.chen@example.com", "320311198812120045", "876543210", "bobwechat88", "BJ", "Beijing Haidian Zhongguancun Avenue 27", new BigDecimal("256.00"), "N", "seed row 2"),
            new SampleRow(1003L, "Carol Liu", "13700007002", "carol.liu@example.com", "440101199511112233", "665544332", "carolwx66", "SZ", "Shenzhen Nanshan Keji Road 15", new BigDecimal("0.99"), "Y", "seed row 3")
    );

    private SeedSupportedDbSamplesMain() {
    }

    public static void main(String[] args) throws Exception {
        Map<String, String> options = parseArgs(args);
        for (TargetConfig target : resolveTargets(options)) {
            seedTarget(target);
        }
        shutdownKnownJdbcCleanupThreads();
    }

    private static void seedTarget(TargetConfig target) throws Exception {
        switch (target.dbType()) {
            case MONGODB -> seedMongo(target);
            case REDIS -> seedRedis(target);
            default -> seedRelational(target);
        }
    }

    private static void seedRelational(TargetConfig target) throws Exception {
        AbstractJdbcAdapter adapter = requireJdbcAdapter(target.dbType());
        try (Connection connection = adapter.open(toDraft(target))) {
            ensureTableExists(connection, target);
            ensureColumnsExist(connection, target);
            int insertedRows = ensureSampleRows(connection, target);
            long totalRows = countRows(connection, target);
            System.out.println("SEEDED_DB " + target.dbType().name());
            System.out.println("SEEDED_ENDPOINT " + target.host() + ":" + target.port());
            System.out.println("SEEDED_SCHEMA " + blankToDash(target.schemaName()));
            System.out.println("SEEDED_TABLE " + qualifiedTable(connection, target.schemaName(), target.tableName()));
            System.out.println("SEEDED_ROWS " + insertedRows);
            System.out.println("TOTAL_ROWS " + totalRows);
            System.out.println("AUTO_COLUMNS PHONE_NO,EMAIL,ID_CARD_NO,QQ_NO,WECHAT_ID,CONTACT_ADDRESS");
            System.out.println("----");
        }
    }

    private static void seedMongo(TargetConfig target) {
        try (MongoClient client = MongoClients.create(mongoConnectionString(toDraft(target)))) {
            MongoDatabase database = client.getDatabase(target.databaseName());
            MongoCollection<Document> collection = database.getCollection(target.tableName());
            ReplaceOptions upsert = new ReplaceOptions().upsert(true);
            for (SampleRow row : SAMPLE_ROWS) {
                collection.replaceOne(Filters.eq("_id", row.id()), mongoDocument(row), upsert);
            }
            System.out.println("SEEDED_DB " + target.dbType().name());
            System.out.println("SEEDED_ENDPOINT " + target.host() + ":" + target.port());
            System.out.println("SEEDED_SCHEMA " + target.databaseName());
            System.out.println("SEEDED_TABLE " + target.databaseName() + "." + target.tableName());
            System.out.println("SEEDED_ROWS " + SAMPLE_ROWS.size());
            System.out.println("TOTAL_ROWS " + collection.countDocuments());
            System.out.println("AUTO_COLUMNS phone_no,email,id_card_no,qq_no,wechat_id,contact.address,contact.phone");
            System.out.println("----");
        }
    }

    private static void seedRedis(TargetConfig target) {
        try (Jedis jedis = openRedis(target)) {
            jedis.set(REDIS_STRING_KEY, "{\"customer_name\":\"Alice Zhang\",\"phone_no\":\"13800008000\",\"email\":\"alice.zhang@example.com\"}");

            SampleRow firstRow = SAMPLE_ROWS.getFirst();
            jedis.del(REDIS_HASH_KEY);
            jedis.hset(REDIS_HASH_KEY, Map.of(
                    "customer_name", firstRow.customerName(),
                    "phone_no", firstRow.phoneNo(),
                    "email", firstRow.email(),
                    "id_card_no", firstRow.idCardNo(),
                    "qq_no", firstRow.qqNo(),
                    "wechat_id", firstRow.wechatId(),
                    "contact_address", firstRow.contactAddress(),
                    "region_code", firstRow.regionCode()
            ));

            jedis.del(REDIS_LIST_KEY);
            jedis.del(REDIS_SET_KEY);
            jedis.del(REDIS_ZSET_KEY);
            for (SampleRow row : SAMPLE_ROWS) {
                jedis.rpush(REDIS_LIST_KEY, row.customerName() + "|" + row.email());
                jedis.sadd(REDIS_SET_KEY, row.regionCode());
                jedis.zadd(REDIS_ZSET_KEY, row.orderAmount().doubleValue(), row.customerName());
            }

            System.out.println("SEEDED_DB " + target.dbType().name());
            System.out.println("SEEDED_ENDPOINT " + target.host() + ":" + target.port());
            System.out.println("SEEDED_SCHEMA db" + defaultRedisDb(target));
            System.out.println("SEEDED_TABLE " + REDIS_STRING_KEY);
            System.out.println("SEEDED_TABLE " + REDIS_HASH_KEY);
            System.out.println("SEEDED_TABLE " + REDIS_LIST_KEY);
            System.out.println("SEEDED_TABLE " + REDIS_SET_KEY);
            System.out.println("SEEDED_TABLE " + REDIS_ZSET_KEY);
            System.out.println("SEEDED_ROWS " + SAMPLE_ROWS.size());
            System.out.println("TOTAL_ROWS 5");
            System.out.println("AUTO_COLUMNS phone_no,email,id_card_no,qq_no,wechat_id,contact_address");
            System.out.println("----");
        }
    }

    private static ConnectionDraft toDraft(TargetConfig target) {
        return new ConnectionDraft(
                null,
                "seed-" + target.dbType().name().toLowerCase(Locale.ROOT),
                target.dbType(),
                target.host(),
                target.port(),
                target.databaseName(),
                target.schemaName(),
                target.username(),
                target.password(),
                target.extraOptions(),
                true
        );
    }

    private static void ensureTableExists(Connection connection, TargetConfig target) throws Exception {
        if (target.dbType() == DbType.SQL_SERVER) {
            String sql = """
                    SELECT 1
                    FROM INFORMATION_SCHEMA.TABLES
                    WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?
                    """;
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, sqlServerNamespace(target));
                statement.setString(2, sqlServerRelationName(target.tableName()));
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (resultSet.next()) {
                        return;
                    }
                }
            }
        } else {
            DatabaseMetaData metaData = connection.getMetaData();
            try (ResultSet resultSet = metaData.getTables(catalog(connection, target), target.schemaName(), target.tableName(), new String[]{"TABLE"})) {
                if (resultSet.next()) {
                    return;
                }
            }
        }

        String sql = switch (target.dbType()) {
            case MYSQL -> """
                    CREATE TABLE %s (
                        ID BIGINT NOT NULL,
                        CUSTOMER_NAME VARCHAR(100),
                        PHONE_NO VARCHAR(32),
                        EMAIL VARCHAR(120),
                        ID_CARD_NO VARCHAR(32),
                        QQ_NO VARCHAR(32),
                        WECHAT_ID VARCHAR(64),
                        REGION_CODE VARCHAR(16),
                        CONTACT_ADDRESS VARCHAR(255),
                        ORDER_AMOUNT DECIMAL(18,2),
                        ACTIVE_FLAG CHAR(1),
                        CREATED_AT TIMESTAMP NULL,
                        REMARK VARCHAR(255),
                        PRIMARY KEY (ID)
                    )
                    """.formatted(qualifiedTable(connection, target.schemaName(), target.tableName()));
            case SQL_SERVER -> """
                    CREATE TABLE %s (
                        ID BIGINT NOT NULL PRIMARY KEY,
                        CUSTOMER_NAME VARCHAR(100) NULL,
                        PHONE_NO VARCHAR(32) NULL,
                        EMAIL VARCHAR(120) NULL,
                        ID_CARD_NO VARCHAR(32) NULL,
                        QQ_NO VARCHAR(32) NULL,
                        WECHAT_ID VARCHAR(64) NULL,
                        REGION_CODE VARCHAR(16) NULL,
                        CONTACT_ADDRESS VARCHAR(255) NULL,
                        ORDER_AMOUNT DECIMAL(18,2) NULL,
                        ACTIVE_FLAG CHAR(1) NULL,
                        CREATED_AT DATETIME2 NULL,
                        REMARK VARCHAR(255) NULL
                    )
                    """.formatted(qualifiedTable(connection, target.schemaName(), target.tableName()));
            case ORACLE -> """
                    CREATE TABLE %s (
                        ID NUMBER(19) PRIMARY KEY,
                        CUSTOMER_NAME VARCHAR2(100),
                        PHONE_NO VARCHAR2(32),
                        EMAIL VARCHAR2(120),
                        ID_CARD_NO VARCHAR2(32),
                        QQ_NO VARCHAR2(32),
                        WECHAT_ID VARCHAR2(64),
                        REGION_CODE VARCHAR2(16),
                        CONTACT_ADDRESS VARCHAR2(255),
                        ORDER_AMOUNT NUMBER(18,2),
                        ACTIVE_FLAG CHAR(1),
                        CREATED_AT TIMESTAMP,
                        REMARK VARCHAR2(255)
                    )
                    """.formatted(qualifiedTable(connection, target.schemaName(), target.tableName()));
            case DAMENG -> """
                    CREATE TABLE %s (
                        ID BIGINT NOT NULL,
                        CUSTOMER_NAME VARCHAR(100),
                        PHONE_NO VARCHAR(32),
                        EMAIL VARCHAR(120),
                        ID_CARD_NO VARCHAR(32),
                        QQ_NO VARCHAR(32),
                        WECHAT_ID VARCHAR(64),
                        REGION_CODE VARCHAR(16),
                        CONTACT_ADDRESS VARCHAR(255),
                        ORDER_AMOUNT DECIMAL(18,2),
                        ACTIVE_FLAG CHAR(1),
                        CREATED_AT TIMESTAMP,
                        REMARK VARCHAR(255),
                        CONSTRAINT PK_%s PRIMARY KEY (ID)
                    )
                    """.formatted(qualifiedTable(connection, target.schemaName(), target.tableName()), target.tableName());
            case POSTGRESQL, KINGBASE_ES -> """
                    CREATE TABLE %s (
                        ID BIGINT PRIMARY KEY,
                        CUSTOMER_NAME VARCHAR(100),
                        PHONE_NO VARCHAR(32),
                        EMAIL VARCHAR(120),
                        ID_CARD_NO VARCHAR(32),
                        QQ_NO VARCHAR(32),
                        WECHAT_ID VARCHAR(64),
                        REGION_CODE VARCHAR(16),
                        CONTACT_ADDRESS VARCHAR(255),
                        ORDER_AMOUNT NUMERIC(18,2),
                        ACTIVE_FLAG CHAR(1),
                        CREATED_AT TIMESTAMP,
                        REMARK VARCHAR(255)
                    )
                    """.formatted(qualifiedTable(connection, target.schemaName(), target.tableName()));
            default -> throw new IllegalArgumentException("Unsupported relational target: " + target.dbType());
        };
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static void ensureColumnsExist(Connection connection, TargetConfig target) throws Exception {
        Map<String, String> expectedColumns = expectedColumns(target.dbType());
        Map<String, String> existingColumns = new LinkedHashMap<>();
        if (target.dbType() == DbType.SQL_SERVER) {
            String sql = """
                    SELECT COLUMN_NAME, DATA_TYPE
                    FROM INFORMATION_SCHEMA.COLUMNS
                    WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?
                    ORDER BY ORDINAL_POSITION
                    """;
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, sqlServerNamespace(target));
                statement.setString(2, sqlServerRelationName(target.tableName()));
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        existingColumns.put(resultSet.getString("COLUMN_NAME").toUpperCase(Locale.ROOT), resultSet.getString("DATA_TYPE"));
                    }
                }
            }
        } else {
            DatabaseMetaData metaData = connection.getMetaData();
            try (ResultSet resultSet = metaData.getColumns(catalog(connection, target), target.schemaName(), target.tableName(), "%")) {
                while (resultSet.next()) {
                    existingColumns.put(resultSet.getString("COLUMN_NAME").toUpperCase(Locale.ROOT), resultSet.getString("TYPE_NAME"));
                }
            }
        }

        for (Map.Entry<String, String> entry : expectedColumns.entrySet()) {
            if (existingColumns.containsKey(entry.getKey().toUpperCase(Locale.ROOT))) {
                continue;
            }
            String sql = "ALTER TABLE %s ADD %s %s".formatted(
                    qualifiedTable(connection, target.schemaName(), target.tableName()),
                    entry.getKey(),
                    entry.getValue()
            );
            try (Statement statement = connection.createStatement()) {
                statement.execute(sql);
            }
        }
    }

    private static Map<String, String> expectedColumns(DbType dbType) {
        Map<String, String> columns = new LinkedHashMap<>();
        switch (dbType) {
            case MYSQL -> {
                columns.put("ID_CARD_NO", "VARCHAR(32)");
                columns.put("QQ_NO", "VARCHAR(32)");
                columns.put("WECHAT_ID", "VARCHAR(64)");
                columns.put("REGION_CODE", "VARCHAR(16)");
                columns.put("CONTACT_ADDRESS", "VARCHAR(255)");
                columns.put("REMARK", "VARCHAR(255)");
            }
            case SQL_SERVER -> {
                columns.put("ID_CARD_NO", "VARCHAR(32) NULL");
                columns.put("QQ_NO", "VARCHAR(32) NULL");
                columns.put("WECHAT_ID", "VARCHAR(64) NULL");
                columns.put("REGION_CODE", "VARCHAR(16) NULL");
                columns.put("CONTACT_ADDRESS", "VARCHAR(255) NULL");
                columns.put("REMARK", "VARCHAR(255) NULL");
            }
            case ORACLE -> {
                columns.put("ID_CARD_NO", "VARCHAR2(32)");
                columns.put("QQ_NO", "VARCHAR2(32)");
                columns.put("WECHAT_ID", "VARCHAR2(64)");
                columns.put("REGION_CODE", "VARCHAR2(16)");
                columns.put("CONTACT_ADDRESS", "VARCHAR2(255)");
                columns.put("REMARK", "VARCHAR2(255)");
            }
            case DAMENG, POSTGRESQL, KINGBASE_ES -> {
                columns.put("ID_CARD_NO", "VARCHAR(32)");
                columns.put("QQ_NO", "VARCHAR(32)");
                columns.put("WECHAT_ID", "VARCHAR(64)");
                columns.put("REGION_CODE", "VARCHAR(16)");
                columns.put("CONTACT_ADDRESS", "VARCHAR(255)");
                columns.put("REMARK", "VARCHAR(255)");
            }
            default -> {
            }
        }
        return columns;
    }

    private static int ensureSampleRows(Connection connection, TargetConfig target) throws Exception {
        int inserted = 0;
        String sql = """
                INSERT INTO %s (
                    ID, CUSTOMER_NAME, PHONE_NO, EMAIL, ID_CARD_NO, QQ_NO, WECHAT_ID,
                    REGION_CODE, CONTACT_ADDRESS, ORDER_AMOUNT, ACTIVE_FLAG, CREATED_AT, REMARK
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.formatted(qualifiedTable(connection, target.schemaName(), target.tableName()));
        for (SampleRow row : SAMPLE_ROWS) {
            if (rowExists(connection, target, row.id())) {
                continue;
            }
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setLong(1, row.id());
                statement.setString(2, row.customerName());
                statement.setString(3, row.phoneNo());
                statement.setString(4, row.email());
                statement.setString(5, row.idCardNo());
                statement.setString(6, row.qqNo());
                statement.setString(7, row.wechatId());
                statement.setString(8, row.regionCode());
                statement.setString(9, row.contactAddress());
                statement.setBigDecimal(10, row.orderAmount());
                statement.setString(11, row.activeFlag());
                statement.setTimestamp(12, Timestamp.from(Instant.now()));
                statement.setString(13, row.remark());
                inserted += statement.executeUpdate();
            }
        }
        return inserted;
    }

    private static boolean rowExists(Connection connection, TargetConfig target, long id) throws Exception {
        String sql = "SELECT COUNT(*) FROM %s WHERE ID = ?".formatted(qualifiedTable(connection, target.schemaName(), target.tableName()));
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() && resultSet.getLong(1) > 0;
            }
        }
    }

    private static long countRows(Connection connection, TargetConfig target) throws Exception {
        String sql = "SELECT COUNT(*) FROM %s".formatted(qualifiedTable(connection, target.schemaName(), target.tableName()));
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            return resultSet.next() ? resultSet.getLong(1) : 0L;
        }
    }

    private static String catalog(Connection connection, TargetConfig target) throws SQLException {
        return switch (target.dbType()) {
            case MYSQL, SQL_SERVER, POSTGRESQL, KINGBASE_ES -> connection.getCatalog();
            default -> null;
        };
    }

    private static String qualifiedTable(Connection connection, String schemaName, String tableName) throws Exception {
        String quote = connection.getMetaData().getIdentifierQuoteString();
        if (schemaName == null || schemaName.isBlank()) {
            return quoteIdentifier(quote, tableName);
        }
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

    private static String sqlServerNamespace(TargetConfig target) {
        return (target.databaseName() + "_" + target.schemaName()).toLowerCase(Locale.ROOT);
    }

    private static String sqlServerRelationName(String tableName) {
        return tableName == null ? null : tableName.trim().toLowerCase(Locale.ROOT);
    }

    private static List<TargetConfig> resolveTargets(Map<String, String> options) {
        String dbType = options.get("dbType");
        if (dbType != null && !dbType.isBlank()) {
            DbType targetType = DbType.valueOf(dbType.trim().toUpperCase(Locale.ROOT));
            return List.of(defaultTarget(targetType).override(options));
        }
        return List.of(
                defaultTarget(DbType.MYSQL).override(prefixed(options, "mysql")),
                defaultTarget(DbType.SQL_SERVER).override(prefixed(options, "sqlserver")),
                defaultTarget(DbType.ORACLE).override(prefixed(options, "oracle")),
                defaultTarget(DbType.DAMENG).override(prefixed(options, "dameng")),
                defaultTarget(DbType.POSTGRESQL).override(prefixed(options, "postgresql")),
                defaultTarget(DbType.MONGODB).override(prefixed(options, "mongodb")),
                defaultTarget(DbType.REDIS).override(prefixed(options, "redis"))
        );
    }

    private static Map<String, String> prefixed(Map<String, String> options, String prefix) {
        String normalized = prefix + ".";
        return options.entrySet().stream()
                .filter(entry -> entry.getKey().startsWith(normalized))
                .collect(Collectors.toMap(
                        entry -> entry.getKey().substring(normalized.length()),
                        Map.Entry::getValue,
                        (left, right) -> right,
                        LinkedHashMap::new
                ));
    }

    private static TargetConfig defaultTarget(DbType dbType) {
        return switch (dbType) {
            case MYSQL -> new TargetConfig(dbType, "192.168.141.128", 3306, "appdb", "appdb", "dbmcp", "dbmcp123", null, RELATIONAL_SAMPLE_TABLE);
            case SQL_SERVER -> new TargetConfig(dbType, "192.168.141.128", 1433, "master", "dbo", "babelfish_user", "12345678", null, RELATIONAL_SAMPLE_TABLE);
            case ORACLE -> new TargetConfig(dbType, "192.168.141.128", 1521, "FREEPDB1", "DBMCP", "dbmcp", "Dbmcp123!", null, RELATIONAL_SAMPLE_TABLE);
            case DAMENG -> new TargetConfig(dbType, "192.168.141.128", 5236, null, "SYSDBA", "SYSDBA", "Dbmcp123", null, RELATIONAL_SAMPLE_TABLE);
            case POSTGRESQL -> new TargetConfig(dbType, "192.168.141.128", 5432, "appdb", "public", "dbmcp", "dbmcp123", null, POSTGRES_SAMPLE_TABLE);
            case KINGBASE_ES -> new TargetConfig(dbType, "127.0.0.1", 54321, "test", "public", "system", "123456", null, POSTGRES_SAMPLE_TABLE);
            case MONGODB -> new TargetConfig(dbType, "192.168.141.128", 27017, "appdb", null, "", "", null, MONGO_SAMPLE_COLLECTION);
            case REDIS -> new TargetConfig(dbType, "192.168.141.128", 6379, "0", null, "", "dbmcp123", null, REDIS_HASH_KEY);
        };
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

    private static String mongoConnectionString(ConnectionDraft draft) {
        StringBuilder builder = new StringBuilder("mongodb://");
        if (draft.username() != null && !draft.username().isBlank()) {
            builder.append(draft.username().trim());
            if (draft.password() != null && !draft.password().isBlank()) {
                builder.append(':').append(draft.password());
            }
            builder.append('@');
        }
        builder.append(draft.host()).append(':').append(draft.port());
        if (draft.databaseName() != null && !draft.databaseName().isBlank()) {
            builder.append('/').append(draft.databaseName().trim());
        }
        if (draft.extraOptions() != null && !draft.extraOptions().isBlank()) {
            builder.append('?').append(draft.extraOptions().trim());
        }
        return builder.toString();
    }

    private static Document mongoDocument(SampleRow row) {
        return new Document("_id", row.id())
                .append("customer_name", row.customerName())
                .append("phone_no", row.phoneNo())
                .append("email", row.email())
                .append("id_card_no", row.idCardNo())
                .append("qq_no", row.qqNo())
                .append("wechat_id", row.wechatId())
                .append("region_code", row.regionCode())
                .append("contact_address", row.contactAddress())
                .append("order_amount", row.orderAmount())
                .append("active_flag", row.activeFlag())
                .append("created_at", Instant.now().toString())
                .append("remark", row.remark())
                .append("contact", new Document("phone", row.phoneNo()).append("address", row.contactAddress()))
                .append("tags", List.of("sample", "preview", row.regionCode().toLowerCase(Locale.ROOT)));
    }

    private static Jedis openRedis(TargetConfig target) {
        DefaultJedisClientConfig.Builder builder = DefaultJedisClientConfig.builder()
                .database(defaultRedisDb(target))
                .timeoutMillis(10_000);
        if (target.username() != null && !target.username().isBlank()) {
            builder.user(target.username());
        }
        if (target.password() != null && !target.password().isBlank()) {
            builder.password(target.password());
        }
        return new Jedis(new HostAndPort(target.host(), target.port()), builder.build());
    }

    private static int defaultRedisDb(TargetConfig target) {
        if (target.databaseName() == null || target.databaseName().isBlank()) {
            return 0;
        }
        return Integer.parseInt(target.databaseName().trim());
    }

    private static String blankToDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    private record TargetConfig(DbType dbType,
                                String host,
                                int port,
                                String databaseName,
                                String schemaName,
                                String username,
                                String password,
                                String extraOptions,
                                String tableName) {
        private TargetConfig override(Map<String, String> options) {
            if (options.isEmpty()) {
                return this;
            }
            return new TargetConfig(
                    dbType,
                    options.getOrDefault("host", host),
                    Integer.parseInt(options.getOrDefault("port", String.valueOf(port))),
                    blankToNull(options.getOrDefault("database", databaseName)),
                    blankToNull(options.getOrDefault("schema", schemaName)),
                    options.getOrDefault("username", username),
                    options.getOrDefault("password", password),
                    blankToNull(options.getOrDefault("extraOptions", extraOptions)),
                    options.getOrDefault("table", tableName)
            );
        }

        private String blankToNull(String value) {
            return value == null || value.isBlank() ? null : value.trim();
        }
    }

    private record SampleRow(long id,
                             String customerName,
                             String phoneNo,
                             String email,
                             String idCardNo,
                             String qqNo,
                             String wechatId,
                             String regionCode,
                             String contactAddress,
                             BigDecimal orderAmount,
                             String activeFlag,
                             String remark) {
    }
}
