package cn.dbmcp.tools;

import cn.dbmcp.core.adapter.DatabaseAdapter;
import cn.dbmcp.core.adapter.DatabaseAdapterFactory;
import cn.dbmcp.core.model.ColumnMetadata;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;
import cn.dbmcp.core.model.SchemaMetadata;
import cn.dbmcp.core.model.TableMetadata;
import cn.dbmcp.core.service.ConnectionService;
import cn.dbmcp.core.store.ProfileRepository;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class ConnectionSmokeMain {
    private ConnectionSmokeMain() {
    }

    public static void main(String[] args) throws Exception {
        Map<String, String> options = parseArgs(args);
        DbType dbType = DbType.valueOf(required(options, "dbType").toUpperCase());
        ConnectionDraft draft = new ConnectionDraft(
                null,
                "smoke",
                dbType,
                required(options, "host"),
                Integer.parseInt(required(options, "port")),
                options.get("database"),
                options.get("schema"),
                options.getOrDefault("username", ""),
                options.get("password"),
                options.get("extraOptions"),
                true
        );

        DatabaseAdapter adapter = new DatabaseAdapterFactory().get(dbType);
        ConnectionService connectionService = new ConnectionService(new DatabaseAdapterFactory(), noopRepository());
        ConnectionDraft normalizedDraft = connectionService.normalizeDraft(draft);
        connectionService.validateConnectionDraft(normalizedDraft);

        System.out.println("CONNECTED " + adapter.testConnection(normalizedDraft));
        if (Boolean.parseBoolean(options.getOrDefault("connectionOnly", "false"))) {
            return;
        }

        List<SchemaMetadata> schemas = adapter.loadSchemas(normalizedDraft);
        System.out.println("SCHEMAS " + schemas.size());
        schemas.stream().limit(8).forEach(schema -> System.out.println("SCHEMA " + safe(schema.name())));

        String schemaName = firstNonBlank(options.get("schema"), defaultSchemaName(connectionService, normalizedDraft, schemas));
        if (schemaName != null) {
            List<TableMetadata> tables = adapter.loadTables(normalizedDraft, schemaName);
            System.out.println("TABLES " + schemaName + " " + tables.size());
            tables.stream().limit(8).forEach(table ->
                    System.out.println("TABLE " + safe(table.tableName()) + " " + safe(table.tableType())));

            String tableName = firstNonBlank(options.get("table"), firstTableName(tables));
            if (tableName != null) {
                List<ColumnMetadata> columns = adapter.loadColumns(normalizedDraft, schemaName, tableName);
                System.out.println("COLUMNS " + schemaName + "." + tableName + " " + columns.size());
                columns.stream().limit(12).forEach(column ->
                        System.out.println("COLUMN " + safe(column.columnName()) + " " + safe(column.dataType())));

                List<Map<String, Object>> rows = adapter.previewRows(normalizedDraft, schemaName, tableName, 3);
                System.out.println("PREVIEW_ROWS " + rows.size());
                rows.stream().limit(2).forEach(row -> System.out.println("ROW " + row));
            }
        }
    }

    private static String defaultSchemaName(ConnectionService connectionService,
                                            ConnectionDraft draft,
                                            List<SchemaMetadata> schemas) {
        String serviceDefault = connectionService.defaultSchemaName(draft);
        if (serviceDefault != null) {
            return serviceDefault;
        }
        return firstSchemaName(schemas);
    }

    private static Map<String, String> parseArgs(String[] args) {
        Map<String, String> options = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (!arg.startsWith("--")) {
                throw new IllegalArgumentException("Unexpected argument: " + arg + ". Expected --key value pairs.");
            }
            String key = arg.substring(2);
            if (key.isBlank()) {
                throw new IllegalArgumentException("Argument key cannot be blank");
            }
            if (i + 1 >= args.length || args[i + 1].startsWith("--")) {
                throw new IllegalArgumentException("Missing value for argument: " + arg);
            }
            options.put(key, args[++i]);
        }
        return options;
    }

    private static String required(Map<String, String> options, String key) {
        String value = options.get(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing required argument --" + key
                    + ". Provided: " + Arrays.toString(options.keySet().toArray()));
        }
        return value;
    }

    private static String firstSchemaName(List<SchemaMetadata> schemas) {
        return schemas.stream()
                .map(SchemaMetadata::name)
                .filter(ConnectionSmokeMain::notBlank)
                .findFirst()
                .orElse(null);
    }

    private static String firstTableName(List<TableMetadata> tables) {
        return tables.stream()
                .map(TableMetadata::tableName)
                .filter(ConnectionSmokeMain::notBlank)
                .findFirst()
                .orElse(null);
    }

    private static String firstNonBlank(String primary, String fallback) {
        return notBlank(primary) ? primary.trim() : fallback;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static ProfileRepository noopRepository() {
        return (ProfileRepository) Proxy.newProxyInstance(
                ConnectionSmokeMain.class.getClassLoader(),
                new Class<?>[]{ProfileRepository.class},
                (proxy, method, args) -> {
                    if ("findProfiles".equals(method.getName())) {
                        return List.of();
                    }
                    if ("findProfile".equals(method.getName())) {
                        return Optional.empty();
                    }
                    if ("loadAutoSensitiveMaskEnabled".equals(method.getName())) {
                        return false;
                    }
                    throw new UnsupportedOperationException(method.getName());
                }
        );
    }
}
