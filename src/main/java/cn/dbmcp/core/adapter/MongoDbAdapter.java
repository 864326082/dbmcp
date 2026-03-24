package cn.dbmcp.core.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.ConnectionString;
import com.mongodb.client.FindIterable;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import cn.dbmcp.core.model.ColumnMetadata;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;
import cn.dbmcp.core.model.SchemaMetadata;
import cn.dbmcp.core.model.TableMetadata;
import org.bson.Document;
import org.bson.types.Binary;
import org.bson.types.Decimal128;
import org.bson.types.ObjectId;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class MongoDbAdapter implements DatabaseAdapter {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final int COLUMN_SAMPLE_LIMIT = 20;

    @Override
    public DbType type() {
        return DbType.MONGODB;
    }

    @Override
    public String testConnection(ConnectionDraft draft) throws Exception {
        try (MongoClient client = open(draft)) {
            String databaseName = draft.databaseName() == null || draft.databaseName().isBlank()
                    ? "admin"
                    : draft.databaseName().trim();
            client.getDatabase(databaseName).runCommand(new Document("ping", 1));
            return "MongoDB ping 成功";
        }
    }

    @Override
    public List<SchemaMetadata> loadSchemas(ConnectionDraft draft) {
        try (MongoClient client = open(draft)) {
            List<SchemaMetadata> schemas = new ArrayList<>();
            for (String databaseName : client.listDatabaseNames()) {
                schemas.add(new SchemaMetadata(databaseName, databaseName));
            }
            schemas.sort(java.util.Comparator.comparing(SchemaMetadata::name, String.CASE_INSENSITIVE_ORDER));
            return schemas;
        }
    }

    @Override
    public List<TableMetadata> loadTables(ConnectionDraft draft, String schemaName) {
        if (schemaName == null || schemaName.isBlank()) {
            return List.of();
        }
        try (MongoClient client = open(draft)) {
            MongoDatabase database = client.getDatabase(schemaName);
            List<TableMetadata> collections = new ArrayList<>();
            for (String collectionName : database.listCollectionNames()) {
                collections.add(new TableMetadata(schemaName, collectionName, "COLLECTION", null));
            }
            collections.sort(java.util.Comparator.comparing(TableMetadata::tableName, String.CASE_INSENSITIVE_ORDER));
            return collections;
        }
    }

    @Override
    public List<ColumnMetadata> loadColumns(ConnectionDraft draft, String schemaName, String tableName) {
        if (schemaName == null || schemaName.isBlank() || tableName == null || tableName.isBlank()) {
            return List.of();
        }
        try (MongoClient client = open(draft)) {
            MongoCollection<Document> collection = client.getDatabase(schemaName).getCollection(tableName);
            List<Map<String, Object>> rows = readPreviewRows(collection, COLUMN_SAMPLE_LIMIT);
            Map<String, String> inferredTypes = new LinkedHashMap<>();
            Map<String, Integer> observedCounts = new LinkedHashMap<>();
            for (Map<String, Object> row : rows) {
                for (Map.Entry<String, Object> entry : row.entrySet()) {
                    observedCounts.merge(entry.getKey(), 1, Integer::sum);
                    inferredTypes.computeIfAbsent(entry.getKey(), ignored -> inferType(entry.getValue()));
                }
            }
            List<ColumnMetadata> columns = new ArrayList<>();
            int rowCount = Math.max(rows.size(), 1);
            for (Map.Entry<String, String> entry : inferredTypes.entrySet()) {
                String columnName = entry.getKey();
                boolean nullable = observedCounts.getOrDefault(columnName, 0) < rowCount;
                columns.add(new ColumnMetadata(schemaName, tableName, columnName, entry.getValue(), 0, nullable, null));
            }
            columns.sort(java.util.Comparator.comparing(ColumnMetadata::columnName, String.CASE_INSENSITIVE_ORDER));
            return columns;
        }
    }

    @Override
    public List<Map<String, Object>> previewRows(ConnectionDraft draft, String schemaName, String tableName, int limit) {
        if (schemaName == null || schemaName.isBlank() || tableName == null || tableName.isBlank()) {
            return List.of();
        }
        try (MongoClient client = open(draft)) {
            MongoCollection<Document> collection = client.getDatabase(schemaName).getCollection(tableName);
            return readPreviewRows(collection, limit);
        }
    }

    private MongoClient open(ConnectionDraft draft) {
        return MongoClients.create(new ConnectionString(buildConnectionString(draft)));
    }

    private String buildConnectionString(ConnectionDraft draft) {
        StringBuilder builder = new StringBuilder("mongodb://");
        if (draft.username() != null && !draft.username().isBlank()) {
            builder.append(urlEncode(draft.username()));
            if (draft.password() != null && !draft.password().isBlank()) {
                builder.append(':').append(urlEncode(draft.password()));
            }
            builder.append('@');
        }
        builder.append(draft.host()).append(':').append(draft.port());
        if (draft.databaseName() != null && !draft.databaseName().isBlank()) {
            builder.append('/').append(urlEncode(draft.databaseName().trim()));
        }

        Map<String, String> options = parseExtraOptions(draft.extraOptions());
        options.putIfAbsent("serverSelectionTimeoutMS", "10000");
        if (!options.isEmpty()) {
            builder.append('?');
            boolean first = true;
            for (Map.Entry<String, String> entry : options.entrySet()) {
                if (!first) {
                    builder.append('&');
                }
                builder.append(urlEncode(entry.getKey())).append('=').append(urlEncode(entry.getValue()));
                first = false;
            }
        }
        return builder.toString();
    }

    private List<Map<String, Object>> readPreviewRows(MongoCollection<Document> collection, int limit) {
        List<Map<String, Object>> rows = new ArrayList<>();
        FindIterable<Document> iterable = collection.find().limit(Math.max(limit, 1));
        for (Document document : iterable) {
            Map<String, Object> row = new LinkedHashMap<>();
            flattenInto(row, null, document);
            rows.add(row);
        }
        return rows;
    }

    @SuppressWarnings("unchecked")
    private void flattenInto(Map<String, Object> target, String path, Object value) {
        if (value == null) {
            if (path != null) {
                target.put(path, null);
            }
            return;
        }
        if (value instanceof Document document) {
            if (document.isEmpty() && path != null) {
                target.put(path, "{}");
                return;
            }
            for (Map.Entry<String, Object> entry : document.entrySet()) {
                flattenInto(target, nextPath(path, entry.getKey()), entry.getValue());
            }
            return;
        }
        if (value instanceof Map<?, ?> map) {
            if (map.isEmpty() && path != null) {
                target.put(path, "{}");
                return;
            }
            for (Map.Entry<?, ?> entry : ((Map<Object, Object>) map).entrySet()) {
                flattenInto(target, nextPath(path, String.valueOf(entry.getKey())), entry.getValue());
            }
            return;
        }
        if (value instanceof Iterable<?> iterable) {
            target.put(path, toJson(iterable));
            return;
        }
        if (value.getClass().isArray()) {
            int length = java.lang.reflect.Array.getLength(value);
            List<Object> values = new ArrayList<>(length);
            for (int index = 0; index < length; index++) {
                values.add(normalizeScalar(java.lang.reflect.Array.get(value, index)));
            }
            target.put(path, toJson(values));
            return;
        }
        target.put(path, normalizeScalar(value));
    }

    private String nextPath(String currentPath, String segment) {
        return currentPath == null || currentPath.isBlank() ? segment : currentPath + "." + segment;
    }

    private Object normalizeScalar(Object value) {
        if (value == null || value instanceof String || value instanceof Number || value instanceof Boolean) {
            return value;
        }
        if (value instanceof ObjectId objectId) {
            return objectId.toHexString();
        }
        if (value instanceof java.util.Date date) {
            return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(Instant.ofEpochMilli(date.getTime()).atOffset(ZoneOffset.UTC));
        }
        if (value instanceof Instant instant) {
            return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(instant.atOffset(ZoneOffset.UTC));
        }
        if (value instanceof Decimal128 decimal128) {
            return decimal128.toString();
        }
        if (value instanceof Binary binary) {
            return Base64.getEncoder().encodeToString(binary.getData());
        }
        return value.toString();
    }

    private String inferType(Object value) {
        if (value == null) {
            return "UNKNOWN";
        }
        if (value instanceof String) {
            return "STRING";
        }
        if (value instanceof Integer) {
            return "INT32";
        }
        if (value instanceof Long) {
            return "INT64";
        }
        if (value instanceof Float || value instanceof Double) {
            return "DOUBLE";
        }
        if (value instanceof Decimal128) {
            return "DECIMAL128";
        }
        if (value instanceof Boolean) {
            return "BOOLEAN";
        }
        if (value instanceof ObjectId) {
            return "OBJECT_ID";
        }
        if (value instanceof java.util.Date || value instanceof Instant) {
            return "DATE_TIME";
        }
        return value.getClass().getSimpleName().toUpperCase(Locale.ROOT);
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
            String key = entry.substring(0, index).trim();
            String value = entry.substring(index + 1).trim();
            if (!key.isEmpty()) {
                options.put(key, value);
            }
        }
        return options;
    }

    private String toJson(Object value) {
        try {
            return OBJECT_MAPPER.writeValueAsString(toJsonReady(value));
        } catch (Exception ex) {
            return String.valueOf(value);
        }
    }

    private Object toJsonReady(Object value) {
        if (value == null || value instanceof String || value instanceof Number || value instanceof Boolean) {
            return value;
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> normalized = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                normalized.put(String.valueOf(entry.getKey()), toJsonReady(entry.getValue()));
            }
            return normalized;
        }
        if (value instanceof Iterable<?> iterable) {
            List<Object> normalized = new ArrayList<>();
            for (Object item : iterable) {
                normalized.add(toJsonReady(item));
            }
            return normalized;
        }
        if (value.getClass().isArray()) {
            int length = java.lang.reflect.Array.getLength(value);
            List<Object> normalized = new ArrayList<>(length);
            for (int index = 0; index < length; index++) {
                normalized.add(toJsonReady(java.lang.reflect.Array.get(value, index)));
            }
            return normalized;
        }
        return normalizeScalar(value);
    }

    private String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
