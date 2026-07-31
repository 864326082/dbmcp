package cn.dbmcp.mcp;

import cn.dbmcp.app.AppContext;
import cn.dbmcp.app.BuildInfo;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpJsonRpcServerTest {
    private static final Object SYSTEM_PROPERTY_LOCK = new Object();

    private final ObjectMapper objectMapper = new ObjectMapper();

    @TempDir
    Path tempDir;

    @Test
    void toolsListSchemaMatchesOptionalProfileFallbackContract() throws Exception {
        withTestContext(context -> {
            List<JsonNode> responses = runServer(context,
                    """
                    {"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}
                    """,
                    """
                    {"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}
                    """,
                    """
                    {"jsonrpc":"2.0","id":3,"method":"shutdown","params":{}}
                    """);

            assertEquals(3, responses.size());
            assertEquals(BuildInfo.version(), responses.get(0).path("result").path("serverInfo").path("version").asText());

            JsonNode tools = responses.get(1).path("result").path("tools");
            JsonNode loadSchemas = findTool(tools, "load_schemas");
            JsonNode loadColumns = findTool(tools, "load_columns");
            JsonNode previewData = findTool(tools, "preview_data");
            JsonNode validateQuerySql = findTool(tools, "validate_query_sql");
            JsonNode executeQuerySql = findTool(tools, "execute_query_sql");
            JsonNode validateChangeSql = findTool(tools, "validate_change_sql");
            JsonNode executeChangeSql = findTool(tools, "execute_change_sql");
            JsonNode exportConfig = findTool(tools, "export_mcp_config");

            assertFalse(loadSchemas.path("inputSchema").has("required"));
            assertEquals(List.of("tableName"), requiredFields(loadColumns.path("inputSchema")));
            assertEquals(List.of("tableName"), requiredFields(previewData.path("inputSchema")));
            assertEquals(List.of("sql"), requiredFields(validateQuerySql.path("inputSchema")));
            assertEquals(List.of("sql"), requiredFields(executeQuerySql.path("inputSchema")));
            assertEquals(List.of("sql"), requiredFields(validateChangeSql.path("inputSchema")));
            assertEquals(List.of("sql"), requiredFields(executeChangeSql.path("inputSchema")));
            assertFalse(exportConfig.path("inputSchema").has("required"));
        });
    }

    @Test
    void queryValidationReportsIndependentPermissionStateWithoutConnecting() throws Exception {
        withTestContext(context -> {
            long profileId = context.repository().saveConnection(new ConnectionDraft(
                    null,
                    "demo-query-off",
                    DbType.MYSQL,
                    "127.0.0.1",
                    3306,
                    "appdb",
                    "appdb",
                    "dbmcp",
                    "secret-password",
                    null,
                    true
            ));

            List<JsonNode> responses = runServer(context,
                    """
                    {"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"validate_query_sql","arguments":{"profileId":%d,"sql":"SELECT id, email FROM users WHERE id = ?"}}}
                    """.formatted(profileId),
                    """
                    {"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"execute_query_sql","arguments":{"profileId":%d,"sql":"SELECT id FROM users"}}}
                    """.formatted(profileId),
                    """
                    {"jsonrpc":"2.0","id":3,"method":"shutdown","params":{}}
                    """
            );

            JsonNode validation = parseToolTextPayload(responses.get(0));
            assertTrue(validation.path("supported").asBoolean());
            assertFalse(validation.path("allowed").asBoolean());
            assertFalse(validation.path("globalQueryEnabled").asBoolean());
            assertFalse(validation.path("profileQueryEnabled").asBoolean());
            assertTrue(validation.path("message").asText().contains("查询"));
            assertTrue(errorMessage(responses.get(1)).contains("查询"));
        });
    }

    @Test
    void queryValidationRejectsNonRelationalProfiles() throws Exception {
        withTestContext(context -> {
            long profileId = context.repository().saveConnection(new ConnectionDraft(
                    null,
                    "demo-query-redis",
                    DbType.REDIS,
                    "127.0.0.1",
                    6379,
                    "0",
                    null,
                    "",
                    "secret-password",
                    null,
                    true
            ));

            List<JsonNode> responses = runServer(context,
                    """
                    {"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"validate_query_sql","arguments":{"profileId":%d,"sql":"SELECT 1"}}}
                    """.formatted(profileId),
                    """
                    {"jsonrpc":"2.0","id":2,"method":"shutdown","params":{}}
                    """
            );

            JsonNode validation = parseToolTextPayload(responses.get(0));
            assertFalse(validation.path("supported").asBoolean());
            assertFalse(validation.path("allowed").asBoolean());
            assertEquals("REDIS", validation.path("dbType").asText());
        });
    }

    @Test
    void listProfilesDoesNotExposePasswordsAndExportBuildsConfig() throws Exception {
        withTestContext(context -> {
            long profileId = context.repository().saveConnection(new ConnectionDraft(
                    null,
                    "demo-profile",
                    DbType.MYSQL,
                    "127.0.0.1",
                    3306,
                    "appdb",
                    "appdb",
                    "dbmcp",
                    "secret-password",
                    null,
                    true
            ));

            List<JsonNode> responses = runServer(context,
                    """
                    {"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"list_profiles","arguments":{}}}
                    """,
                    """
                    {"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"export_mcp_config","arguments":{"profileId":%d,"target":"TRAE"}}}
                    """.formatted(profileId),
                    """
                    {"jsonrpc":"2.0","id":3,"method":"shutdown","params":{}}
                    """);

            JsonNode profilesPayload = parseToolTextPayload(responses.get(0));
            JsonNode profile = profilesPayload.path("profiles").get(0);
            assertEquals("demo-profile", profile.path("name").asText());
            assertFalse(profile.has("password"));
            assertFalse(profile.has("passwordCipher"));

            JsonNode exportPayload = parseToolTextPayload(responses.get(1));
            assertEquals("trae-mcp.json", exportPayload.path("suggestedFileName").asText());
            String json = exportPayload.path("json").asText();
            assertTrue(json.contains("\"mcpServers\""));
            assertTrue(json.contains("\"DBMCP_PROFILE_ID\""));
            assertTrue(json.contains("\"command\""));
        });
    }

    @Test
    void writesJsonLinesWhenCompatOutputModeIsEnabled() throws Exception {
        withTestContext(context -> {
            String propertyName = "dbmcp.stdioOutputMode";
            String original = System.getProperty(propertyName);
            try {
                System.setProperty(propertyName, "jsonl");

                ByteArrayOutputStream request = new ByteArrayOutputStream();
                byte[] payload = compactJson("""
                        {"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}
                        """).getBytes(StandardCharsets.UTF_8);
                request.write(("Content-Length: " + payload.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                request.write(payload);

                ByteArrayOutputStream response = new ByteArrayOutputStream();
                ByteArrayOutputStream error = new ByteArrayOutputStream();
                McpJsonRpcServer server = new McpJsonRpcServer(
                        context,
                        new ByteArrayInputStream(request.toByteArray()),
                        response,
                        new PrintStream(error, true, StandardCharsets.UTF_8)
                );
                server.run();

                String text = response.toString(StandardCharsets.UTF_8);
                assertFalse(text.startsWith("Content-Length:"));
                JsonNode responseNode = objectMapper.readTree(text.trim());
                assertEquals("2.0", responseNode.path("jsonrpc").asText());
                assertTrue(responseNode.path("result").has("protocolVersion"));
                assertEquals("", error.toString(StandardCharsets.UTF_8));
            } finally {
                if (original == null) {
                    System.clearProperty(propertyName);
                } else {
                    System.setProperty(propertyName, original);
                }
            }
        });
    }

    @Test
    void executeChangeSqlRejectsWhenWriteTogglesAreDisabled() throws Exception {
        withTestContext(context -> {
            long profileId = context.repository().saveConnection(new ConnectionDraft(
                    null,
                    "demo-write-off",
                    DbType.MYSQL,
                    "127.0.0.1",
                    3306,
                    "appdb",
                    "appdb",
                    "dbmcp",
                    "secret-password",
                    null,
                    true
            ));

            List<JsonNode> responses = runServer(context,
                    """
                    {"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"execute_change_sql","arguments":{"profileId":%d,"sql":"UPDATE users SET name = 'Alice' WHERE id = 1"}}}
                    """.formatted(profileId),
                    """
                    {"jsonrpc":"2.0","id":2,"method":"shutdown","params":{}}
                    """);

            assertTrue(errorMessage(responses.get(0)).contains("写入"));
        });
    }

    @Test
    void executeChangeSqlRequiresConfirmedForDdl() throws Exception {
        withTestContext(context -> {
            long profileId = context.repository().saveConnection(new ConnectionDraft(
                    null,
                    "demo-ddl-confirm",
                    DbType.MYSQL,
                    "127.0.0.1",
                    3306,
                    "appdb",
                    "appdb",
                    "dbmcp",
                    "secret-password",
                    null,
                    true
            ));
            context.updateSettings(context.settings().withMcpWriteEnabled(true));
            context.repository().saveMcpWriteEnabled(profileId, true);

            List<JsonNode> responses = runServer(context,
                    """
                    {"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"execute_change_sql","arguments":{"profileId":%d,"sql":"ALTER TABLE users ADD COLUMN nickname VARCHAR(32)"}}}
                    """.formatted(profileId),
                    """
                    {"jsonrpc":"2.0","id":2,"method":"shutdown","params":{}}
                    """);

            assertTrue(errorMessage(responses.get(0)).contains("confirmed=true"));
        });
    }

    @Test
    void validateChangeSqlMarksNonRelationalProfilesUnsupported() throws Exception {
        withTestContext(context -> {
            long profileId = context.repository().saveConnection(new ConnectionDraft(
                    null,
                    "demo-redis-readonly",
                    DbType.REDIS,
                    "127.0.0.1",
                    6379,
                    "0",
                    null,
                    "",
                    "secret-password",
                    null,
                    true
            ));

            List<JsonNode> responses = runServer(context,
                    """
                    {"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"validate_change_sql","arguments":{"profileId":%d,"sql":"DELETE FROM users WHERE id = 1"}}}
                    """.formatted(profileId),
                    """
                    {"jsonrpc":"2.0","id":2,"method":"shutdown","params":{}}
                    """);

            JsonNode payload = parseToolTextPayload(responses.get(0));
            assertFalse(payload.path("supported").asBoolean());
            assertFalse(payload.path("allowed").asBoolean());
            assertEquals("REDIS", payload.path("dbType").asText());
        });
    }

    @Test
    void safeMessageSanitizesSqlExceptionBeforeReturningToMcpClient() throws Exception {
        withTestContext(context -> {
            McpJsonRpcServer server = new McpJsonRpcServer(
                    context,
                    new ByteArrayInputStream(new byte[0]),
                    new ByteArrayOutputStream(),
                    new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8)
            );
            Method safeMessage = McpJsonRpcServer.class.getDeclaredMethod("safeMessage", Exception.class);
            safeMessage.setAccessible(true);

            String message = (String) safeMessage.invoke(
                    server,
                    new IllegalStateException(
                            "wrapper",
                            new SQLException("syntax error near UPDATE users SET password='secret'", "42000", 1064)
                    )
            );

            assertTrue(message.contains("SQLState=42000"));
            assertTrue(message.contains("Code=1064"));
            assertFalse(message.contains("password"));
            assertFalse(message.contains("secret"));
        });
    }

    private void withTestContext(ThrowingConsumer<AppContext> consumer) throws Exception {
        synchronized (SYSTEM_PROPERTY_LOCK) {
            String originalUserHome = System.getProperty("user.home");
            try {
                System.setProperty("user.home", tempDir.toString());
                try (AppContext context = AppContext.create()) {
                    consumer.accept(context);
                }
            } finally {
                if (originalUserHome == null) {
                    System.clearProperty("user.home");
                } else {
                    System.setProperty("user.home", originalUserHome);
                }
            }
        }
    }

    private List<JsonNode> runServer(AppContext context, String... messages) throws Exception {
        ByteArrayOutputStream request = new ByteArrayOutputStream();
        for (String message : messages) {
            byte[] payload = compactJson(message).getBytes(StandardCharsets.UTF_8);
            request.write(("Content-Length: " + payload.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            request.write(payload);
        }

        ByteArrayOutputStream response = new ByteArrayOutputStream();
        ByteArrayOutputStream error = new ByteArrayOutputStream();
        McpJsonRpcServer server = new McpJsonRpcServer(
                context,
                new ByteArrayInputStream(request.toByteArray()),
                response,
                new PrintStream(error, true, StandardCharsets.UTF_8)
        );
        server.run();

        assertEquals("", error.toString(StandardCharsets.UTF_8));
        return parseResponses(response.toByteArray());
    }

    private List<JsonNode> parseResponses(byte[] bytes) throws Exception {
        List<JsonNode> responses = new ArrayList<>();
        int offset = 0;
        while (offset < bytes.length) {
            int headerEnd = findHeaderEnd(bytes, offset);
            assertTrue(headerEnd >= 0);
            String header = new String(bytes, offset, headerEnd - offset, StandardCharsets.US_ASCII);
            String prefix = "Content-Length: ";
            assertTrue(header.startsWith(prefix));
            int length = Integer.parseInt(header.substring(prefix.length()).trim());
            int bodyStart = headerEnd + 4;
            responses.add(objectMapper.readTree(bytes, bodyStart, length));
            offset = bodyStart + length;
        }
        return responses;
    }

    private JsonNode parseToolTextPayload(JsonNode response) throws Exception {
        assertFalse(response.path("result").path("isError").asBoolean());
        JsonNode content = response.path("result").path("content");
        assertTrue(content.isArray());
        assertEquals("text", content.get(0).path("type").asText());
        return objectMapper.readTree(content.get(0).path("text").asText());
    }

    private String errorMessage(JsonNode response) {
        return response.path("error").path("message").asText();
    }

    private JsonNode findTool(JsonNode tools, String name) {
        for (JsonNode tool : tools) {
            if (name.equals(tool.path("name").asText())) {
                return tool;
            }
        }
        throw new IllegalArgumentException("Missing tool: " + name);
    }

    private List<String> requiredFields(JsonNode schema) {
        List<String> required = new ArrayList<>();
        JsonNode node = schema.path("required");
        if (node.isArray()) {
            for (JsonNode item : node) {
                required.add(item.asText());
            }
        }
        return required;
    }

    private String compactJson(String json) {
        return json.replace("\r", "").replace("\n", "").trim();
    }

    private int findHeaderEnd(byte[] bytes, int start) {
        for (int i = start; i <= bytes.length - 4; i++) {
            if (bytes[i] == '\r' && bytes[i + 1] == '\n' && bytes[i + 2] == '\r' && bytes[i + 3] == '\n') {
                return i;
            }
        }
        return -1;
    }

    @FunctionalInterface
    private interface ThrowingConsumer<T> {
        void accept(T value) throws Exception;
    }
}
