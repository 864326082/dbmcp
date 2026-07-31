package cn.dbmcp.mcp;

import cn.dbmcp.app.AppContext;
import cn.dbmcp.app.BuildInfo;
import cn.dbmcp.config.AppSettings;
import cn.dbmcp.core.model.ColumnMetadata;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.ConnectionProfile;
import cn.dbmcp.core.model.ExportedMcpConfig;
import cn.dbmcp.core.model.IdeTarget;
import cn.dbmcp.core.model.PreviewData;
import cn.dbmcp.core.model.QueryColumn;
import cn.dbmcp.core.model.QueryLimits;
import cn.dbmcp.core.model.QueryResult;
import cn.dbmcp.core.model.SchemaMetadata;
import cn.dbmcp.core.model.SqlChangeAnalysis;
import cn.dbmcp.core.model.SqlQueryAnalysis;
import cn.dbmcp.core.model.TableMetadata;
import cn.dbmcp.core.model.WriteExecutionResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.List;
import java.util.Map;

public final class McpJsonRpcServer {
    private static final String JSON_RPC_VERSION = "2.0";
    private static final String MCP_PROTOCOL_VERSION = "2024-11-05";
    private static final String SERVER_NAME = "dbmcp";
    private static final String SERVER_VERSION = BuildInfo.version();
    private static final String STDIO_OUTPUT_MODE_ENV = "DBMCP_STDIO_OUTPUT_MODE";
    private static final String STDIO_OUTPUT_MODE_PROPERTY = "dbmcp.stdioOutputMode";

    private final AppContext context;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final InputStream input;
    private final OutputStream output;
    private final PrintStream errorOutput;
    private final Long defaultProfileId;
    private final StdioOutputMode outputMode;

    public McpJsonRpcServer(AppContext context) {
        this(context, System.in, System.out, System.err);
    }

    McpJsonRpcServer(AppContext context, InputStream input, OutputStream output, PrintStream errorOutput) {
        this.context = context;
        this.input = input;
        this.output = output;
        this.errorOutput = errorOutput;
        this.defaultProfileId = resolveDefaultProfileId();
        this.outputMode = resolveOutputMode();
    }

    public void run() throws IOException {
        BufferedInputStream bufferedInput = new BufferedInputStream(input);
        BufferedOutputStream bufferedOutput = new BufferedOutputStream(output);

        while (true) {
            JsonNode message = readMessage(bufferedInput);
            if (message == null) {
                break;
            }
            if (!message.isObject()) {
                continue;
            }

            ObjectNode request = (ObjectNode) message;
            String method = request.path("method").asText("");
            if ("exit".equals(method)) {
                break;
            }

            boolean shouldRespond = request.hasNonNull("id");
            try {
                if ("initialize".equals(method)) {
                    writeResponse(bufferedOutput, request.get("id"), initializeResult());
                } else if ("shutdown".equals(method)) {
                    writeResponse(bufferedOutput, request.get("id"), NullNode.getInstance());
                    break;
                } else if ("tools/list".equals(method)) {
                    writeResponse(bufferedOutput, request.get("id"), toolsListResult());
                } else if ("tools/call".equals(method)) {
                    writeResponse(bufferedOutput, request.get("id"), callTool(request.path("params")));
                } else if (shouldRespond) {
                    writeError(bufferedOutput, request.get("id"), -32601, "Method not found: " + method);
                }
            } catch (Exception ex) {
                if (shouldRespond) {
                    writeError(bufferedOutput, request.get("id"), -32603, safeMessage(ex));
                } else {
                    errorOutput.println(safeMessage(ex));
                }
            }
        }

        bufferedOutput.flush();
    }

    private JsonNode readMessage(BufferedInputStream input) throws IOException {
        String firstLine = readLine(input);
        if (firstLine == null) {
            return null;
        }
        while (firstLine.isEmpty()) {
            firstLine = readLine(input);
            if (firstLine == null) {
                return null;
            }
        }

        if (firstLine.startsWith("{")) {
            return objectMapper.readTree(firstLine);
        }

        Map<String, String> headers = new LinkedHashMap<>();
        String line = firstLine;
        while (line != null && !line.isEmpty()) {
            int separator = line.indexOf(':');
            if (separator > 0) {
                String key = line.substring(0, separator).trim();
                String value = line.substring(separator + 1).trim();
                headers.put(key.toLowerCase(Locale.ROOT), value);
            }
            line = readLine(input);
        }
        if (line == null) {
            return null;
        }

        String lengthValue = headers.get("content-length");
        if (lengthValue == null || lengthValue.isBlank()) {
            throw new IOException("Missing Content-Length header");
        }

        int length;
        try {
            length = Integer.parseInt(lengthValue.trim());
        } catch (NumberFormatException ex) {
            throw new IOException("Invalid Content-Length header: " + lengthValue, ex);
        }

        byte[] body = input.readNBytes(length);
        if (body.length != length) {
            return null;
        }
        return objectMapper.readTree(body);
    }

    private String readLine(InputStream input) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        boolean readAny = false;
        while (true) {
            int value = input.read();
            if (value == -1) {
                if (!readAny) {
                    return null;
                }
                break;
            }
            readAny = true;
            if (value == '\n') {
                break;
            }
            if (value != '\r') {
                buffer.write(value);
            }
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }

    private ObjectNode initializeResult() {
        ObjectNode result = objectMapper.createObjectNode();
        result.put("protocolVersion", MCP_PROTOCOL_VERSION);

        ObjectNode serverInfo = result.putObject("serverInfo");
        serverInfo.put("name", SERVER_NAME);
        serverInfo.put("version", SERVER_VERSION);

        ObjectNode capabilities = result.putObject("capabilities");
        capabilities.putObject("tools").put("listChanged", false);
        return result;
    }

    private ObjectNode toolsListResult() {
        ObjectNode result = objectMapper.createObjectNode();
        ArrayNode tools = result.putArray("tools");
        tools.add(tool("list_profiles",
                "List all stored connection profiles without exposing passwords.",
                schema(properties())));
        tools.add(tool("load_schemas",
                "Load logical schemas for a profile. For relational databases this means schemas, for MongoDB databases, and for Redis logical dbs. profileId can be omitted when DBMCP_PROFILE_ID is configured.",
                schema(properties(
                        property("profileId", "integer", "Connection profile id")))));
        tools.add(tool("load_tables",
                "Load objects for a profile and optional logical schema. This returns tables/views, MongoDB collections, or Redis keys grouped into the existing table contract. profileId can be omitted when DBMCP_PROFILE_ID is configured.",
                schema(properties(
                        property("profileId", "integer", "Connection profile id"),
                        property("schemaName", "string", "Logical schema name to query")))));
        tools.add(tool("load_columns",
                "Load fields/columns for an object. profileId can be omitted when DBMCP_PROFILE_ID is configured.",
                schema(properties(
                        property("profileId", "integer", "Connection profile id"),
                        property("schemaName", "string", "Logical schema name to query"),
                        property("tableName", "string", "Object name")),
                        "tableName")));
        tools.add(tool("preview_data",
                "Preview masked rows for an object. profileId can be omitted when DBMCP_PROFILE_ID is configured.",
                schema(properties(
                        property("profileId", "integer", "Connection profile id"),
                        property("schemaName", "string", "Logical schema name to query"),
                        property("tableName", "string", "Object name"),
                        property("limit", "integer", "Preview row limit")),
                        "tableName")));
        tools.add(tool("validate_query_sql",
                "Analyze one single read-only SELECT or WITH query before execution. Writes, DDL, transaction control, metadata commands, locking clauses, and multi-statement scripts are rejected. profileId can be omitted when DBMCP_PROFILE_ID is configured.",
                schema(properties(
                        property("profileId", "integer", "Connection profile id"),
                        property("sql", "string", "One single read-only SELECT or WITH query")),
                        "sql")));
        tools.add(tool("execute_query_sql",
                "Execute one validated read-only SELECT or WITH query. The server re-validates the SQL and permissions on every call, binds optional scalar ? parameters, applies row/time/result-size limits, and masks returned columns before exposing them.",
                schema(properties(
                        property("profileId", "integer", "Connection profile id"),
                        property("sql", "string", "One single read-only SELECT or WITH query"),
                        scalarArrayProperty("parameters", "Optional scalar values bound to ? placeholders in order"),
                        property("limit", "integer", "Optional requested row limit; it is clamped to the desktop setting"),
                        property("timeoutSeconds", "integer", "Optional requested timeout; it is clamped to the desktop setting")),
                        "sql")));
        tools.add(tool("validate_change_sql",
                "Analyze one DML or DDL SQL statement before execution. Call this first, explain the risk to the user, then execute only after confirmation. profileId can be omitted when DBMCP_PROFILE_ID is configured.",
                schema(properties(
                        property("profileId", "integer", "Connection profile id"),
                        property("sql", "string", "One single change SQL statement")),
                        "sql")));
        tools.add(tool("execute_change_sql",
                "Execute one validated DML or DDL SQL statement. Always call validate_change_sql first. For DDL you must obtain user confirmation and pass confirmed=true. profileId can be omitted when DBMCP_PROFILE_ID is configured.",
                schema(properties(
                        property("profileId", "integer", "Connection profile id"),
                        property("sql", "string", "One single change SQL statement"),
                        property("confirmed", "boolean", "Set true only after the user has explicitly confirmed the DDL change")),
                        "sql")));
        tools.add(tool("export_mcp_config",
                "Build a copyable MCP configuration snippet. profileId can be omitted when DBMCP_PROFILE_ID is configured.",
                schema(properties(
                        property("profileId", "integer", "Connection profile id"),
                        property("target", "string", "IDE target: KIRO, CURSOR, TRAE, CLAUDE_CODE, or CODEX")))));
        return result;
    }

    private ObjectNode tool(String name, String description, ObjectNode inputSchema) {
        ObjectNode tool = objectMapper.createObjectNode();
        tool.put("name", name);
        tool.put("description", description);
        tool.set("inputSchema", inputSchema);
        return tool;
    }

    private ObjectNode schema(Map<String, ObjectNode> properties, String... required) {
        ObjectNode schema = objectMapper.createObjectNode();
        schema.put("type", "object");
        if (required != null && required.length > 0) {
            ArrayNode requiredArray = schema.putArray("required");
            for (String value : required) {
                requiredArray.add(value);
            }
        }
        ObjectNode props = schema.putObject("properties");
        for (Map.Entry<String, ObjectNode> entry : properties.entrySet()) {
            props.set(entry.getKey(), entry.getValue());
        }
        return schema;
    }

    @SafeVarargs
    private final Map<String, ObjectNode> properties(Map.Entry<String, ObjectNode>... entries) {
        Map<String, ObjectNode> properties = new LinkedHashMap<>();
        if (entries != null) {
            for (Map.Entry<String, ObjectNode> entry : entries) {
                properties.put(entry.getKey(), entry.getValue());
            }
        }
        return properties;
    }

    private Map.Entry<String, ObjectNode> property(String name, String type, String description) {
        ObjectNode property = objectMapper.createObjectNode();
        property.put("type", type);
        property.put("description", description);
        return new AbstractMap.SimpleImmutableEntry<>(name, property);
    }

    private Map.Entry<String, ObjectNode> scalarArrayProperty(String name, String description) {
        ObjectNode property = objectMapper.createObjectNode();
        property.put("type", "array");
        property.put("description", description);
        ArrayNode oneOf = property.putObject("items").putArray("oneOf");
        for (String type : List.of("string", "number", "boolean", "null")) {
            oneOf.addObject().put("type", type);
        }
        return new AbstractMap.SimpleImmutableEntry<>(name, property);
    }

    private JsonNode callTool(JsonNode params) throws Exception {
        String name = params.path("name").asText("");
        JsonNode arguments = params.path("arguments");
        ObjectNode result = objectMapper.createObjectNode();
        ArrayNode content = result.putArray("content");
        ObjectNode textItem = content.addObject();
        textItem.put("type", "text");

        switch (name) {
            case "list_profiles" -> textItem.put("text", toPrettyJson(listProfiles()));
            case "load_schemas" -> textItem.put("text", toPrettyJson(loadSchemas(arguments)));
            case "load_tables" -> textItem.put("text", toPrettyJson(loadTables(arguments)));
            case "load_columns" -> textItem.put("text", toPrettyJson(loadColumns(arguments)));
            case "preview_data" -> textItem.put("text", toPrettyJson(previewData(arguments)));
            case "validate_query_sql" -> textItem.put("text", toPrettyJson(validateQuerySql(arguments)));
            case "execute_query_sql" -> textItem.put("text", toPrettyJson(executeQuerySql(arguments)));
            case "validate_change_sql" -> textItem.put("text", toPrettyJson(validateChangeSql(arguments)));
            case "execute_change_sql" -> textItem.put("text", toPrettyJson(executeChangeSql(arguments)));
            case "export_mcp_config" -> textItem.put("text", toPrettyJson(exportConfig(arguments)));
            default -> throw new IllegalArgumentException("Unknown tool: " + name);
        }

        result.put("isError", false);
        return result;
    }

    private JsonNode listProfiles() throws Exception {
        ObjectNode result = objectMapper.createObjectNode();
        ArrayNode profiles = result.putArray("profiles");
        for (ConnectionProfile profile : context.repository().findProfiles()) {
            profiles.add(profileNode(profile));
        }
        return result;
    }

    private JsonNode loadSchemas(JsonNode arguments) throws Exception {
        ConnectionDraft draft = loadDraft(arguments);
        List<SchemaMetadata> schemas = context.metadataService().loadSchemas(draft);
        ObjectNode result = objectMapper.createObjectNode();
        result.put("profileId", draft.id() == null ? -1L : draft.id());
        result.put("databaseName", nullToEmpty(draft.databaseName()));
        ArrayNode schemaArray = result.putArray("schemas");
        for (SchemaMetadata schema : schemas) {
            ObjectNode item = schemaArray.addObject();
            item.put("catalog", nullToEmpty(schema.catalog()));
            item.put("name", nullToEmpty(schema.name()));
        }
        return result;
    }

    private JsonNode loadTables(JsonNode arguments) throws Exception {
        ConnectionDraft draft = loadDraft(arguments);
        String schemaName = optionalText(arguments, "schemaName");
        if (schemaName == null || schemaName.isBlank()) {
            schemaName = draft.schemaName();
        }
        List<TableMetadata> tables = context.metadataService().loadTables(draft, schemaName);
        ObjectNode result = objectMapper.createObjectNode();
        result.put("profileId", draft.id() == null ? -1L : draft.id());
        result.put("schemaName", nullToEmpty(schemaName));
        ArrayNode tableArray = result.putArray("tables");
        for (TableMetadata table : tables) {
            ObjectNode item = tableArray.addObject();
            item.put("schemaName", nullToEmpty(table.schemaName()));
            item.put("tableName", nullToEmpty(table.tableName()));
            item.put("tableType", nullToEmpty(table.tableType()));
            item.put("remarks", nullToEmpty(table.remarks()));
        }
        return result;
    }

    private JsonNode loadColumns(JsonNode arguments) throws Exception {
        ConnectionDraft draft = loadDraft(arguments);
        String schemaName = optionalText(arguments, "schemaName");
        if (schemaName == null || schemaName.isBlank()) {
            schemaName = draft.schemaName();
        }
        String tableName = requiredText(arguments, "tableName");
        List<ColumnMetadata> columns = context.metadataService().loadColumns(draft, schemaName, tableName);
        ObjectNode result = objectMapper.createObjectNode();
        result.put("profileId", draft.id() == null ? -1L : draft.id());
        result.put("schemaName", nullToEmpty(schemaName));
        result.put("tableName", tableName);
        ArrayNode columnArray = result.putArray("columns");
        for (ColumnMetadata column : columns) {
            ObjectNode item = columnArray.addObject();
            item.put("schemaName", nullToEmpty(column.schemaName()));
            item.put("tableName", nullToEmpty(column.tableName()));
            item.put("columnName", nullToEmpty(column.columnName()));
            item.put("dataType", nullToEmpty(column.dataType()));
            item.put("columnSize", column.columnSize());
            item.put("nullable", column.nullable());
            item.put("remarks", nullToEmpty(column.remarks()));
        }
        return result;
    }

    private JsonNode previewData(JsonNode arguments) throws Exception {
        ConnectionDraft draft = loadDraft(arguments);
        String schemaName = optionalText(arguments, "schemaName");
        if (schemaName == null || schemaName.isBlank()) {
            schemaName = draft.schemaName();
        }
        String tableName = requiredText(arguments, "tableName");
        int limit = optionalInt(arguments, "limit");
        if (limit <= 0) {
            limit = context.settings().previewLimit();
        }
        boolean autoSensitiveMaskEnabled = draft.id() != null && context.repository().loadAutoSensitiveMaskEnabled(draft.id());
        PreviewData previewData = context.metadataService().preview(
                draft,
                schemaName,
                tableName,
                limit,
                context.sensitiveColumnSettings(),
                autoSensitiveMaskEnabled
        );
        ObjectNode result = objectMapper.createObjectNode();
        result.put("profileId", draft.id() == null ? -1L : draft.id());
        result.put("schemaName", nullToEmpty(schemaName));
        result.put("tableName", tableName);
        result.put("limit", limit);
        ArrayNode columns = result.putArray("columns");
        for (String column : previewData.columns()) {
            columns.add(column);
        }
        ArrayNode rows = result.putArray("rows");
        for (Map<String, Object> row : previewData.rows()) {
            rows.addPOJO(row);
        }
        return result;
    }

    private JsonNode validateQuerySql(JsonNode arguments) throws Exception {
        ConnectionDraft draft = loadDraft(arguments);
        String sql = requiredText(arguments, "sql");
        SqlQueryAnalysis analysis = context.queryService().analyze(sql);
        QueryPermissionState permissions = loadQueryPermissionState(draft.id());
        boolean supported = draft.dbType().isRelational() && analysis.supported();
        boolean allowed = supported && permissions.globalQueryEnabled() && permissions.profileQueryEnabled();

        ObjectNode result = objectMapper.createObjectNode();
        result.put("profileId", draft.id() == null ? -1L : draft.id());
        result.put("dbType", draft.dbType().name());
        result.put("supported", supported);
        result.put("readOnly", analysis.readOnly());
        result.put("statementType", nullToEmpty(analysis.statementType()));
        result.put("statementHash", nullToEmpty(analysis.statementHash()));
        result.put("riskLevel", analysis.riskLevel().name());
        result.put("globalQueryEnabled", permissions.globalQueryEnabled());
        result.put("profileQueryEnabled", permissions.profileQueryEnabled());
        result.put("allowed", allowed);
        QueryLimits limits = permissions.settings().mcpQueryLimits();
        result.put("maxRows", limits.maxRows());
        result.put("timeoutSeconds", limits.timeoutSeconds());
        result.put("maxResultBytes", limits.maxResultBytes());
        result.put("message", buildQueryValidationMessage(draft, analysis, permissions, supported, allowed));
        return result;
    }

    private JsonNode executeQuerySql(JsonNode arguments) throws Exception {
        ConnectionDraft draft = loadDraft(arguments);
        String sql = requiredText(arguments, "sql");
        SqlQueryAnalysis analysis = context.queryService().analyze(sql);
        QueryPermissionState permissions = loadQueryPermissionState(draft.id());

        if (!draft.dbType().isRelational()) {
            throw new IllegalArgumentException("当前连接类型暂不支持只读 SQL 查询。");
        }
        if (!analysis.supported()) {
            throw new IllegalArgumentException(analysis.message());
        }
        if (!permissions.globalQueryEnabled()) {
            throw new IllegalArgumentException("桌面端全局 MCP 查询开关未开启，无法执行只读 SQL。");
        }
        if (!permissions.profileQueryEnabled()) {
            throw new IllegalArgumentException("当前连接的 MCP 查询开关未开启，无法执行只读 SQL。");
        }

        int requestedLimit = optionalInt(arguments, "limit");
        int requestedTimeoutSeconds = optionalInt(arguments, "timeoutSeconds");
        QueryLimits configuredLimits = permissions.settings().mcpQueryLimits();
        QueryLimits effectiveLimits = new QueryLimits(
                configuredLimits.effectiveRows(requestedLimit),
                configuredLimits.effectiveTimeoutSeconds(requestedTimeoutSeconds),
                configuredLimits.effectiveResultBytes()
        );
        QueryResult queryResult = context.queryService().execute(
                draft,
                analysis,
                parseQueryParameters(arguments),
                effectiveLimits,
                context.sensitiveColumnSettings(),
                draft.id() != null && context.repository().loadAutoSensitiveMaskEnabled(draft.id())
        );

        ObjectNode result = objectMapper.createObjectNode();
        result.put("profileId", draft.id() == null ? -1L : draft.id());
        result.put("dbType", draft.dbType().name());
        result.put("statementType", nullToEmpty(analysis.statementType()));
        result.put("statementHash", nullToEmpty(analysis.statementHash()));
        result.put("limit", effectiveLimits.maxRows());
        result.put("timeoutSeconds", effectiveLimits.timeoutSeconds());
        result.put("maxResultBytes", effectiveLimits.maxResultBytes());
        result.put("rowCount", queryResult.rows().size());
        result.put("truncated", queryResult.truncated());
        result.put("truncationReason", nullToEmpty(queryResult.truncationReason()));
        result.put("durationMillis", queryResult.durationMillis());
        result.put("resultBytes", queryResult.resultBytes());
        ArrayNode columns = result.putArray("columns");
        for (QueryColumn column : queryResult.columns()) {
            ObjectNode item = columns.addObject();
            item.put("label", nullToEmpty(column.label()));
            item.put("dataType", nullToEmpty(column.dataType()));
            item.put("sourceCatalog", nullToEmpty(column.sourceCatalog()));
            item.put("sourceSchema", nullToEmpty(column.sourceSchema()));
            item.put("sourceTable", nullToEmpty(column.sourceTable()));
            item.put("sourceColumn", nullToEmpty(column.sourceColumn()));
            item.put("sourceTraceable", column.sourceTraceable());
            item.put("masked", column.masked());
            item.put("maskReason", nullToEmpty(column.maskReason()));
        }
        ArrayNode rows = result.putArray("rows");
        for (Map<String, Object> row : queryResult.rows()) {
            rows.addPOJO(row);
        }
        result.put("message", queryResult.truncated()
                ? "查询成功，但结果已按安全限制截断。"
                : "查询成功，返回结果已按当前脱敏规则处理。");
        return result;
    }

    private List<Object> parseQueryParameters(JsonNode arguments) {
        JsonNode parameters = arguments.get("parameters");
        if (parameters == null || parameters.isNull()) {
            return List.of();
        }
        if (!parameters.isArray()) {
            throw new IllegalArgumentException("parameters 必须是 JSON 数组。");
        }
        List<Object> values = new ArrayList<>();
        for (JsonNode parameter : parameters) {
            if (parameter == null || parameter.isNull()) {
                values.add(null);
            } else if (parameter.isTextual()) {
                values.add(parameter.textValue());
            } else if (parameter.isBoolean()) {
                values.add(parameter.booleanValue());
            } else if (parameter.isNumber()) {
                values.add(parameter.numberValue());
            } else {
                throw new IllegalArgumentException("查询参数只支持字符串、数字、布尔值或 null。");
            }
        }
        return values;
    }

    private JsonNode exportConfig(JsonNode arguments) throws Exception {
        ConnectionDraft draft = loadDraft(arguments);
        IdeTarget target = parseTarget(optionalText(arguments, "target"));
        ExportedMcpConfig config = context.exportService().buildConfig(target, draft);
        ObjectNode result = objectMapper.createObjectNode();
        result.put("profileId", draft.id() == null ? -1L : draft.id());
        result.put("target", config.target().name());
        result.put("suggestedFileName", config.suggestedFileName());
        result.put("format", config.formatName());
        result.put("content", config.content());
        result.put("usageHint", config.usageHint());
        result.put("json", config.json());
        return result;
    }

    private JsonNode validateChangeSql(JsonNode arguments) throws Exception {
        ConnectionDraft draft = loadDraft(arguments);
        String sql = requiredText(arguments, "sql");
        SqlChangeAnalysis analysis = context.writeService().analyze(sql);
        WritePermissionState permissions = loadWritePermissionState(draft.id());
        boolean supported = draft.dbType().isRelational() && analysis.supported();
        boolean allowed = supported && permissions.globalWriteEnabled() && permissions.profileWriteEnabled();

        ObjectNode result = objectMapper.createObjectNode();
        result.put("profileId", draft.id() == null ? -1L : draft.id());
        result.put("dbType", draft.dbType().name());
        result.put("supported", supported);
        result.put("statementClass", analysis.statementClass() == null ? "" : analysis.statementClass().name());
        result.put("statementType", nullToEmpty(analysis.statementType()));
        result.put("destructive", analysis.destructive());
        result.put("requiresConfirmation", analysis.requiresConfirmation());
        result.put("riskLevel", analysis.riskLevel().name());
        result.put("globalWriteEnabled", permissions.globalWriteEnabled());
        result.put("profileWriteEnabled", permissions.profileWriteEnabled());
        result.put("allowed", allowed);
        result.put("message", buildValidationMessage(draft, analysis, permissions, supported, allowed));
        return result;
    }

    private JsonNode executeChangeSql(JsonNode arguments) throws Exception {
        ConnectionDraft draft = loadDraft(arguments);
        String sql = requiredText(arguments, "sql");
        boolean confirmed = optionalBoolean(arguments, "confirmed");
        SqlChangeAnalysis analysis = context.writeService().analyze(sql);
        WritePermissionState permissions = loadWritePermissionState(draft.id());

        if (!draft.dbType().isRelational()) {
            throw new IllegalArgumentException("当前连接类型暂不支持 MCP 写入。");
        }
        if (!analysis.supported()) {
            throw new IllegalArgumentException(analysis.message());
        }
        if (!permissions.globalWriteEnabled() && !permissions.profileWriteEnabled()) {
            throw new IllegalArgumentException("桌面端全局写入和当前连接写入都未开启，无法执行变更 SQL。");
        }
        if (!permissions.globalWriteEnabled()) {
            throw new IllegalArgumentException("桌面端全局 MCP 写入开关未开启，无法执行变更 SQL。");
        }
        if (!permissions.profileWriteEnabled()) {
            throw new IllegalArgumentException("当前连接的 MCP 写入开关未开启，无法执行变更 SQL。");
        }
        if (analysis.isDdl() && !confirmed) {
            throw new IllegalArgumentException("DDL 执行前必须先调用 validate_change_sql，向用户说明影响并在确认后传入 confirmed=true。");
        }

        WriteExecutionResult execution = context.writeService().execute(draft, analysis, confirmed);
        ObjectNode result = objectMapper.createObjectNode();
        result.put("profileId", draft.id() == null ? -1L : draft.id());
        result.put("dbType", draft.dbType().name());
        result.put("statementClass", analysis.statementClass().name());
        result.put("statementType", analysis.statementType());
        result.put("destructive", analysis.destructive());
        result.put("committed", execution.committed());
        result.put("updateCount", execution.updateCount());
        result.put("auditId", execution.auditId());
        result.put("message", execution.message());
        return result;
    }

    private ConnectionDraft loadDraft(JsonNode arguments) throws Exception {
        Long profileId = optionalLong(arguments, "profileId");
        if (profileId == null) {
            profileId = defaultProfileId;
        }
        if (profileId == null) {
            throw new IllegalArgumentException("Missing required field: profileId");
        }
        return context.repository().loadDraft(profileId);
    }

    private ObjectNode profileNode(ConnectionProfile profile) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("id", profile.id() == null ? -1L : profile.id());
        node.put("name", nullToEmpty(profile.name()));
        node.put("dbType", profile.dbType().name());
        node.put("dbTypeLabel", profile.dbType().displayName());
        node.put("host", nullToEmpty(profile.host()));
        node.put("port", profile.port());
        node.put("databaseName", nullToEmpty(profile.databaseName()));
        node.put("schemaName", nullToEmpty(profile.schemaName()));
        node.put("username", nullToEmpty(profile.username()));
        node.put("active", profile.active());
        return node;
    }

    private long requiredLong(JsonNode node, String fieldName) {
        Long value = optionalLong(node, fieldName);
        if (value == null) {
            throw new IllegalArgumentException("Missing required field: " + fieldName);
        }
        return value;
    }

    private Long optionalLong(JsonNode node, String fieldName) {
        JsonNode field = node.get(fieldName);
        if (field == null || field.isNull()) {
            return null;
        }
        if (field.isNumber()) {
            return field.longValue();
        }
        String text = field.asText("");
        if (text.isBlank()) {
            return null;
        }
        return Long.parseLong(text.trim());
    }

    private int optionalInt(JsonNode node, String fieldName) {
        JsonNode field = node.get(fieldName);
        if (field == null || field.isNull()) {
            return 0;
        }
        if (field.isNumber()) {
            return field.intValue();
        }
        String text = field.asText("");
        if (text.isBlank()) {
            return 0;
        }
        return Integer.parseInt(text.trim());
    }

    private boolean optionalBoolean(JsonNode node, String fieldName) {
        JsonNode field = node.get(fieldName);
        if (field == null || field.isNull()) {
            return false;
        }
        if (field.isBoolean()) {
            return field.booleanValue();
        }
        String text = field.asText("");
        return !text.isBlank() && Boolean.parseBoolean(text.trim());
    }

    private String requiredText(JsonNode node, String fieldName) {
        String value = optionalText(node, fieldName);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing required field: " + fieldName);
        }
        return value;
    }

    private String optionalText(JsonNode node, String fieldName) {
        JsonNode field = node.get(fieldName);
        if (field == null || field.isNull()) {
            return null;
        }
        String text = field.asText("");
        return text.isBlank() ? null : text.trim();
    }

    private IdeTarget parseTarget(String value) {
        if (value == null || value.isBlank()) {
            return IdeTarget.CODEX;
        }
        String normalized = value.trim().replace('-', '_').replace(' ', '_').toUpperCase(Locale.ROOT);
        for (IdeTarget target : IdeTarget.values()) {
            if (target.name().equals(normalized)) {
                return target;
            }
        }
        throw new IllegalArgumentException("Unsupported target: " + value);
    }

    private void writeResponse(BufferedOutputStream output, JsonNode id, JsonNode result) throws IOException {
        ObjectNode response = baseResponse(id);
        response.set("result", result == null ? NullNode.getInstance() : result);
        writeMessage(output, response);
    }

    private void writeError(BufferedOutputStream output, JsonNode id, int code, String message) throws IOException {
        ObjectNode response = baseResponse(id);
        ObjectNode error = response.putObject("error");
        error.put("code", code);
        error.put("message", message);
        writeMessage(output, response);
    }

    private ObjectNode baseResponse(JsonNode id) {
        ObjectNode response = objectMapper.createObjectNode();
        response.put("jsonrpc", JSON_RPC_VERSION);
        response.set("id", id == null ? NullNode.getInstance() : id);
        return response;
    }

    private void writeMessage(BufferedOutputStream output, ObjectNode message) throws IOException {
        byte[] payload = objectMapper.writeValueAsBytes(message);
        if (outputMode == StdioOutputMode.JSON_LINE) {
            output.write(payload);
            output.write('\n');
            output.flush();
            return;
        }
        byte[] header = ("Content-Length: " + payload.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
        output.write(header);
        output.write(payload);
        output.flush();
    }

    private String toPrettyJson(JsonNode node) throws JsonProcessingException {
        return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(node);
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private String buildValidationMessage(ConnectionDraft draft,
                                          SqlChangeAnalysis analysis,
                                          WritePermissionState permissions,
                                          boolean supported,
                                          boolean allowed) {
        if (!draft.dbType().isRelational()) {
            return "当前连接类型为 " + draft.dbType().displayName() + "，MCP 写入一期仍仅支持关系型数据库。";
        }
        if (!analysis.supported()) {
            return analysis.message();
        }
        if (!permissions.globalWriteEnabled() && !permissions.profileWriteEnabled()) {
            return analysis.message() + " 但桌面端全局写入和当前连接写入都未开启。";
        }
        if (!permissions.globalWriteEnabled()) {
            return analysis.message() + " 但桌面端全局 MCP 写入开关尚未开启。";
        }
        if (!permissions.profileWriteEnabled()) {
            return analysis.message() + " 但当前连接的 MCP 写入开关尚未开启。";
        }
        if (!supported || !allowed) {
            return analysis.message();
        }
        if (analysis.requiresConfirmation()) {
            return analysis.message() + " 当前权限已就绪，执行时仍需传入 confirmed=true。";
        }
        return analysis.message() + " 当前权限已就绪。";
    }

    private String buildQueryValidationMessage(ConnectionDraft draft,
                                               SqlQueryAnalysis analysis,
                                               QueryPermissionState permissions,
                                               boolean supported,
                                               boolean allowed) {
        if (!draft.dbType().isRelational()) {
            return "当前连接类型为 " + draft.dbType().displayName() + "，MCP 只读 SQL 一期仅支持关系型数据库。";
        }
        if (!analysis.supported()) {
            return analysis.message();
        }
        if (!permissions.globalQueryEnabled() && !permissions.profileQueryEnabled()) {
            return analysis.message() + " 但全局查询和当前连接查询开关都未开启。";
        }
        if (!permissions.globalQueryEnabled()) {
            return analysis.message() + " 但桌面端全局 MCP 查询开关尚未开启。";
        }
        if (!permissions.profileQueryEnabled()) {
            return analysis.message() + " 但当前连接的 MCP 查询开关尚未开启。";
        }
        if (!supported || !allowed) {
            return analysis.message();
        }
        return analysis.message() + " 当前权限已就绪。";
    }

    private WritePermissionState loadWritePermissionState(Long profileId) throws Exception {
        AppSettings currentSettings = context.repository().loadAppSettings(context.paths().defaultMavenCommand());
        boolean profileWriteEnabled = profileId != null && context.repository().loadMcpWriteEnabled(profileId);
        return new WritePermissionState(currentSettings.mcpWriteEnabled(), profileWriteEnabled);
    }

    private QueryPermissionState loadQueryPermissionState(Long profileId) throws Exception {
        AppSettings currentSettings = context.repository().loadAppSettings(context.paths().defaultMavenCommand());
        boolean profileQueryEnabled = profileId != null && context.repository().loadMcpQueryEnabled(profileId);
        return new QueryPermissionState(currentSettings, currentSettings.mcpQueryEnabled(), profileQueryEnabled);
    }

    private String safeMessage(Exception ex) {
        SQLException sqlException = findSqlException(ex);
        if (sqlException != null) {
            return buildSqlExceptionMessage(sqlException);
        }
        String message = ex.getMessage();
        if (message == null || message.isBlank()) {
            return ex.getClass().getSimpleName();
        }
        return message;
    }

    private SQLException findSqlException(Throwable error) {
        Throwable cursor = error;
        while (cursor != null) {
            if (cursor instanceof SQLException sqlException) {
                return sqlException;
            }
            cursor = cursor.getCause();
        }
        return null;
    }

    private String buildSqlExceptionMessage(SQLException sqlException) {
        StringBuilder builder = new StringBuilder("数据库执行失败");
        String sqlState = blankToNull(sqlException.getSQLState());
        if (sqlState != null) {
            builder.append("（SQLState=").append(sqlState).append("）");
        }
        int errorCode = sqlException.getErrorCode();
        if (errorCode != 0) {
            builder.append("（Code=").append(errorCode).append("）");
        }
        builder.append("。");
        return builder.toString();
    }

    private String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private Long resolveDefaultProfileId() {
        String value = System.getenv("DBMCP_PROFILE_ID");
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ex) {
            errorOutput.println("Ignoring invalid DBMCP_PROFILE_ID: " + value);
            return null;
        }
    }

    private StdioOutputMode resolveOutputMode() {
        String value = System.getProperty(STDIO_OUTPUT_MODE_PROPERTY);
        if (value == null || value.isBlank()) {
            value = System.getenv(STDIO_OUTPUT_MODE_ENV);
        }
        if (value == null || value.isBlank()) {
            return StdioOutputMode.CONTENT_LENGTH;
        }
        String normalized = value.trim().replace('-', '_').replace(' ', '_').toUpperCase(Locale.ROOT);
        if ("JSONL".equals(normalized) || "JSON_LINE".equals(normalized) || "JSONLINES".equals(normalized)) {
            return StdioOutputMode.JSON_LINE;
        }
        return StdioOutputMode.CONTENT_LENGTH;
    }

    private enum StdioOutputMode {
        CONTENT_LENGTH,
        JSON_LINE
    }

    private record WritePermissionState(boolean globalWriteEnabled, boolean profileWriteEnabled) {
    }

    private record QueryPermissionState(AppSettings settings,
                                        boolean globalQueryEnabled,
                                        boolean profileQueryEnabled) {
    }

}
