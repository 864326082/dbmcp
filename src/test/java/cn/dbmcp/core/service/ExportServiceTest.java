package cn.dbmcp.core.service;

import cn.dbmcp.config.AppSettings;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;
import cn.dbmcp.core.model.ExportedMcpConfig;
import cn.dbmcp.core.model.IdeTarget;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExportServiceTest {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @TempDir
    Path tempDir;

    @Test
    void fallsBackToMavenWhenLauncherAssetsAreMissing() throws Exception {
        ExportService service = new ExportService(tempDir, tempDir, new AppSettings("mvn", 20, null));

        ExportedMcpConfig config = service.buildConfig(IdeTarget.KIRO, draft(12L));
        JsonNode server = jsonServerNode(config);

        assertEquals(ExportedMcpConfig.ContentFormat.JSON, config.format());
        assertEquals("mcp.json", config.suggestedFileName());
        assertEquals("mvn", server.path("command").asText());
        assertTrue(server.path("args").isArray());
        assertTrue(server.path("args").toString().contains("exec:java"));
        assertEquals("jsonl", server.path("env").path("DBMCP_STDIO_OUTPUT_MODE").asText());
        assertTrue(config.usageHint().contains("只读 SELECT / WITH"));
        assertTrue(config.usageHint().contains("不会授予查询或写入权限"));
    }

    @Test
    void prefersGeneratedLocalLauncherWhenRuntimeAssetsExist() throws Exception {
        Files.createDirectories(tempDir.resolve("target/classes"));
        Files.createDirectories(tempDir.resolve("target/lib"));
        Files.writeString(tempDir.resolve("target/lib/example.jar"), "placeholder");

        ExportService service = new ExportService(tempDir, tempDir, new AppSettings("mvn", 20, null));

        ExportedMcpConfig config = service.buildConfig(IdeTarget.KIRO, draft(42L));
        JsonNode server = jsonServerNode(config);
        Path launcher = tempDir.resolve("target/dbmcp-mcp.cmd");

        assertEquals(launcher.toString(), server.path("command").asText());
        assertEquals("mcp", server.path("args").get(0).asText());
        assertEquals("42", server.path("env").path("DBMCP_PROFILE_ID").asText());
        assertTrue(Files.exists(launcher));

        String script = Files.readString(launcher);
        assertTrue(script.contains("cn.dbmcp.Main"));
        assertTrue(script.contains("%ROOT%classes"));
        assertTrue(script.contains("%ROOT%lib\\*"));
        assertTrue(script.contains("java.exe"));
        assertFalse(script.contains("pom.xml"));
    }

    @Test
    void cursorTargetAddsExplicitStdioType() throws Exception {
        ExportService service = new ExportService(tempDir, tempDir, new AppSettings("mvn", 20, null));

        ExportedMcpConfig config = service.buildConfig(IdeTarget.CURSOR, draft(7L));
        JsonNode server = jsonServerNode(config);

        assertEquals("mcp.json", config.suggestedFileName());
        assertEquals("stdio", server.path("type").asText());
        assertEquals("jsonl", server.path("env").path("DBMCP_STDIO_OUTPUT_MODE").asText());
    }

    @Test
    void traeTargetKeepsJsonShapeAndJsonlEnv() throws Exception {
        ExportService service = new ExportService(tempDir, tempDir, new AppSettings("mvn", 20, null));

        ExportedMcpConfig config = service.buildConfig(IdeTarget.TRAE, draft(7L));
        JsonNode server = jsonServerNode(config);

        assertEquals(IdeTarget.TRAE, config.target());
        assertEquals("trae-mcp.json", config.suggestedFileName());
        assertEquals("", server.path("type").asText(""));
        assertEquals("7", server.path("env").path("DBMCP_PROFILE_ID").asText());
        assertEquals("jsonl", server.path("env").path("DBMCP_STDIO_OUTPUT_MODE").asText());
    }

    @Test
    void claudeCodeTargetUsesProjectMcpJsonShape() throws Exception {
        ExportService service = new ExportService(tempDir, tempDir, new AppSettings("mvn", 20, null));

        ExportedMcpConfig config = service.buildConfig(IdeTarget.CLAUDE_CODE, draft(9L));
        JsonNode server = jsonServerNode(config);

        assertEquals(".mcp.json", config.suggestedFileName());
        assertEquals("stdio", server.path("type").asText());
        assertTrue(config.usageHint().contains(".mcp.json"));
    }

    @Test
    void codexTargetBuildsTomlConfig() {
        ExportService service = new ExportService(tempDir, tempDir, new AppSettings("mvn", 20, null));

        ExportedMcpConfig config = service.buildConfig(IdeTarget.CODEX, draft(5L));

        assertEquals(ExportedMcpConfig.ContentFormat.TOML, config.format());
        assertEquals("config.toml", config.suggestedFileName());
        assertTrue(config.content().contains("[mcp_servers.dbmcp]"));
        assertTrue(config.content().contains("command = "));
        assertTrue(config.content().contains("args = ["));
        assertTrue(config.content().contains("[mcp_servers.dbmcp.env]"));
        assertTrue(config.content().contains("DBMCP_PROFILE_ID = \"5\""));
        assertTrue(config.content().contains("DBMCP_STDIO_OUTPUT_MODE = \"jsonl\""));
    }

    @Test
    void prefersInstalledLauncherWhenPackagedAppExists() throws Exception {
        Files.writeString(tempDir.resolve("dbmcp.exe"), "placeholder");
        Files.writeString(tempDir.resolve("dbmcp-mcp.exe"), "placeholder");

        ExportService service = new ExportService(tempDir, tempDir.resolve("workspace"), new AppSettings("mvn", 20, null));

        ExportedMcpConfig config = service.buildConfig(IdeTarget.KIRO, draft(88L));
        JsonNode server = jsonServerNode(config);

        assertEquals(tempDir.resolve("dbmcp-mcp.exe").toString(), server.path("command").asText());
        assertEquals(0, server.path("args").size());
        assertEquals(tempDir.toString(), server.path("env").path("DBMCP_PROJECT_ROOT").asText());
        assertEquals("88", server.path("env").path("DBMCP_PROFILE_ID").asText());
    }

    @Test
    void installedBuildFailsFastWhenPackagedMcpLauncherIsMissing() throws Exception {
        Files.writeString(tempDir.resolve("dbmcp.exe"), "placeholder");

        ExportService service = new ExportService(tempDir, tempDir.resolve("workspace"), new AppSettings("mvn", 20, null));

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> service.buildConfig(IdeTarget.KIRO, draft(99L)));

        assertTrue(error.getMessage().contains("dbmcp-mcp.exe"));
    }

    private JsonNode jsonServerNode(ExportedMcpConfig config) throws Exception {
        return objectMapper.readTree(config.content()).path("mcpServers").path("dbmcp");
    }

    private ConnectionDraft draft(Long id) {
        return new ConnectionDraft(
                id,
                "demo",
                DbType.MYSQL,
                "127.0.0.1",
                3306,
                "appdb",
                "appdb",
                "dbmcp",
                "secret",
                null,
                true
        );
    }
}
