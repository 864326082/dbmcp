package cn.dbmcp.core.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import cn.dbmcp.core.model.ColumnMetadata;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;
import cn.dbmcp.core.model.SchemaMetadata;
import cn.dbmcp.core.model.TableMetadata;
import redis.clients.jedis.DefaultJedisClientConfig;
import redis.clients.jedis.HostAndPort;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.params.ScanParams;
import redis.clients.jedis.resps.ScanResult;
import redis.clients.jedis.resps.Tuple;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class RedisAdapter implements DatabaseAdapter {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final String OBJECT_TYPE_OTHER = "OTHER";
    private static final int MAX_KEY_SCAN_COUNT = 5_000;

    public static int maxKeyScanCount() {
        return MAX_KEY_SCAN_COUNT;
    }

    @Override
    public DbType type() {
        return DbType.REDIS;
    }

    @Override
    public String testConnection(ConnectionDraft draft) throws Exception {
        try (Jedis jedis = open(draft, defaultDbIndex(draft))) {
            return "Redis " + jedis.ping();
        }
    }

    @Override
    public List<SchemaMetadata> loadSchemas(ConnectionDraft draft) throws Exception {
        try (Jedis jedis = open(draft, defaultDbIndex(draft))) {
            int databases = configuredDatabaseCount(jedis);
            List<SchemaMetadata> schemas = new ArrayList<>(databases);
            for (int index = 0; index < databases; index++) {
                schemas.add(new SchemaMetadata(null, "db" + index));
            }
            return schemas;
        }
    }

    @Override
    public List<TableMetadata> loadTables(ConnectionDraft draft, String schemaName) throws Exception {
        int dbIndex = parseSchemaName(schemaName);
        try (Jedis jedis = open(draft, dbIndex)) {
            List<TableMetadata> tables = new ArrayList<>();
            for (String key : scanKeys(jedis)) {
                String type = normalizeObjectType(jedis.type(key));
                tables.add(new TableMetadata(schemaName, key, type, null));
            }
            tables.sort(Comparator.comparing(TableMetadata::tableName, String.CASE_INSENSITIVE_ORDER));
            return tables;
        }
    }

    @Override
    public List<ColumnMetadata> loadColumns(ConnectionDraft draft, String schemaName, String tableName) throws Exception {
        if (schemaName == null || tableName == null || tableName.isBlank()) {
            return List.of();
        }
        int dbIndex = parseSchemaName(schemaName);
        try (Jedis jedis = open(draft, dbIndex)) {
            String type = normalizeObjectType(jedis.type(tableName));
            return switch (type) {
                case "STRING" -> List.of(new ColumnMetadata(schemaName, tableName, "value", "string", 0, true, null));
                case "HASH" -> loadHashColumns(jedis, schemaName, tableName);
                case "LIST" -> List.of(
                        new ColumnMetadata(schemaName, tableName, "index", "integer", 0, false, null),
                        new ColumnMetadata(schemaName, tableName, "value", "string", 0, true, null)
                );
                case "SET" -> List.of(new ColumnMetadata(schemaName, tableName, "member", "string", 0, true, null));
                case "ZSET" -> List.of(
                        new ColumnMetadata(schemaName, tableName, "member", "string", 0, true, null),
                        new ColumnMetadata(schemaName, tableName, "score", "double", 0, true, null)
                );
                default -> List.of(new ColumnMetadata(schemaName, tableName, "value_json", "json", 0, true, null));
            };
        }
    }

    @Override
    public List<Map<String, Object>> previewRows(ConnectionDraft draft, String schemaName, String tableName, int limit) throws Exception {
        if (schemaName == null || tableName == null || tableName.isBlank()) {
            return List.of();
        }
        int dbIndex = parseSchemaName(schemaName);
        try (Jedis jedis = open(draft, dbIndex)) {
            String type = normalizeObjectType(jedis.type(tableName));
            return switch (type) {
                case "STRING" -> previewString(jedis, tableName);
                case "HASH" -> previewHash(jedis, tableName);
                case "LIST" -> previewList(jedis, tableName, limit);
                case "SET" -> previewSet(jedis, tableName, limit);
                case "ZSET" -> previewZset(jedis, tableName, limit);
                default -> previewOther(jedis, tableName, type);
            };
        }
    }

    private Jedis open(ConnectionDraft draft, int dbIndex) {
        Map<String, String> options = parseExtraOptions(draft.extraOptions());
        DefaultJedisClientConfig.Builder builder = DefaultJedisClientConfig.builder()
                .database(dbIndex)
                .timeoutMillis(parseInt(options.get("timeoutMillis"), 10_000));
        if (draft.username() != null && !draft.username().isBlank()) {
            builder.user(draft.username().trim());
        }
        if (draft.password() != null && !draft.password().isBlank()) {
            builder.password(draft.password());
        }
        if (Boolean.parseBoolean(options.getOrDefault("ssl", "false"))) {
            builder.ssl(true);
        }
        return new Jedis(new HostAndPort(draft.host(), draft.port()), builder.build());
    }

    private int configuredDatabaseCount(Jedis jedis) {
        try {
            Map<String, String> response = jedis.configGet("databases");
            String value = response.get("databases");
            if (value != null) {
                return Math.max(parseInt(value, 16), 1);
            }
        } catch (Exception ignored) {
            // Redis may disallow CONFIG GET; fall back to the common default.
        }
        return 16;
    }

    private List<String> scanKeys(Jedis jedis) {
        List<String> keys = new ArrayList<>();
        String cursor = ScanParams.SCAN_POINTER_START;
        ScanParams params = new ScanParams().count(200);
        do {
            ScanResult<String> result = jedis.scan(cursor, params);
            int remaining = MAX_KEY_SCAN_COUNT - keys.size();
            if (remaining <= 0) {
                break;
            }
            List<String> batch = result.getResult();
            keys.addAll(batch.subList(0, Math.min(batch.size(), remaining)));
            cursor = result.getCursor();
        } while (!"0".equals(cursor) && keys.size() < MAX_KEY_SCAN_COUNT);
        return keys;
    }

    private List<ColumnMetadata> loadHashColumns(Jedis jedis, String schemaName, String tableName) {
        List<ColumnMetadata> columns = new ArrayList<>();
        List<String> fields = new ArrayList<>(jedis.hkeys(tableName));
        fields.sort(String.CASE_INSENSITIVE_ORDER);
        for (String field : fields) {
            columns.add(new ColumnMetadata(schemaName, tableName, field, "string", 0, true, null));
        }
        return columns;
    }

    private List<Map<String, Object>> previewString(Jedis jedis, String tableName) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("value", jedis.get(tableName));
        return List.of(row);
    }

    private List<Map<String, Object>> previewHash(Jedis jedis, String tableName) {
        Map<String, String> values = jedis.hgetAll(tableName);
        Map<String, Object> row = new LinkedHashMap<>();
        values.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(String.CASE_INSENSITIVE_ORDER))
                .forEach(entry -> row.put(entry.getKey(), entry.getValue()));
        return List.of(row);
    }

    private List<Map<String, Object>> previewList(Jedis jedis, String tableName, int limit) {
        List<String> values = jedis.lrange(tableName, 0, Math.max(limit, 1) - 1L);
        List<Map<String, Object>> rows = new ArrayList<>(values.size());
        for (int index = 0; index < values.size(); index++) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("index", index);
            row.put("value", values.get(index));
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> previewSet(Jedis jedis, String tableName, int limit) {
        List<String> members = new ArrayList<>(jedis.smembers(tableName));
        members.sort(String.CASE_INSENSITIVE_ORDER);
        List<Map<String, Object>> rows = new ArrayList<>(Math.min(members.size(), Math.max(limit, 1)));
        for (String member : members.subList(0, Math.min(members.size(), Math.max(limit, 1)))) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("member", member);
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> previewZset(Jedis jedis, String tableName, int limit) {
        List<Tuple> tuples = new ArrayList<>(jedis.zrangeWithScores(tableName, 0, Math.max(limit, 1) - 1L));
        List<Map<String, Object>> rows = new ArrayList<>(tuples.size());
        for (Tuple tuple : tuples) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("member", tuple.getElement());
            row.put("score", tuple.getScore());
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> previewOther(Jedis jedis, String tableName, String type) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("value_json", toJson(Map.of(
                "type", type,
                "encoding", jedis.objectEncoding(tableName),
                "refCount", jedis.objectRefcount(tableName)
        )));
        return List.of(row);
    }

    private String normalizeObjectType(String type) {
        if (type == null || type.isBlank()) {
            return OBJECT_TYPE_OTHER;
        }
        String normalized = type.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "STRING", "HASH", "LIST", "SET", "ZSET" -> normalized;
            default -> OBJECT_TYPE_OTHER;
        };
    }

    private int parseSchemaName(String schemaName) {
        if (schemaName == null || schemaName.isBlank()) {
            return 0;
        }
        String normalized = schemaName.trim().toLowerCase(Locale.ROOT);
        if (normalized.startsWith("db")) {
            normalized = normalized.substring(2);
        }
        return parseInt(normalized, 0);
    }

    private int defaultDbIndex(ConnectionDraft draft) {
        if (draft == null || draft.databaseName() == null || draft.databaseName().isBlank()) {
            return 0;
        }
        return parseInt(draft.databaseName().trim(), 0);
    }

    private int parseInt(String value, int fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private Map<String, String> parseExtraOptions(String extraOptions) {
        Map<String, String> options = new LinkedHashMap<>();
        if (extraOptions == null || extraOptions.isBlank()) {
            return options;
        }
        String[] pairs = extraOptions.split("[;\\n&]");
        for (String pair : pairs) {
            String entry = pair.trim();
            if (entry.isEmpty() || entry.startsWith("#")) {
                continue;
            }
            int index = entry.indexOf('=');
            if (index <= 0) {
                continue;
            }
            options.put(entry.substring(0, index).trim(), entry.substring(index + 1).trim());
        }
        return options;
    }

    private String toJson(Object value) {
        try {
            return OBJECT_MAPPER.writeValueAsString(value);
        } catch (Exception ex) {
            return String.valueOf(value);
        }
    }
}
