package cn.dbmcp.core.service;

import cn.dbmcp.config.AppSettings;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.ExportedMcpConfig;
import cn.dbmcp.core.model.IdeTarget;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ExportService {
    private static final String INSTALLED_GUI_LAUNCHER_NAME = "dbmcp.exe";
    private static final String INSTALLED_LAUNCHER_NAME = "dbmcp-mcp.exe";
    private static final String LOCAL_LAUNCHER_NAME = "dbmcp-mcp.cmd";
    private static final String SERVER_NAME = "dbmcp";
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Path applicationDir;
    private final Path projectRoot;
    private AppSettings settings;

    public ExportService(Path applicationDir, Path projectRoot, AppSettings settings) {
        this.applicationDir = applicationDir;
        this.projectRoot = projectRoot;
        this.settings = settings;
    }

    public void updateSettings(AppSettings settings) {
        this.settings = settings;
    }

    public ExportedMcpConfig buildConfig(IdeTarget target, ConnectionDraft draft) {
        LaunchCommand launch = buildLaunchCommand(draft);
        return switch (target) {
            case KIRO -> buildJsonExport(
                    target,
                    "mcp.json",
                    false,
                    launch,
                    "放到 .kiro/settings/mcp.json，或按 Kiro 官方 MCP 配置页面导入。"
            );
            case CURSOR -> buildJsonExport(
                    target,
                    "mcp.json",
                    true,
                    launch,
                    "放到 .cursor/mcp.json 或 Cursor 的 MCP 配置入口；Cursor 官方本地 stdio 示例要求 type=stdio。"
            );
            case TRAE -> buildJsonExport(
                    target,
                    "trae-mcp.json",
                    false,
                    launch,
                    "导入 Trae 的 MCP 配置入口；当前环境下 Trae 需要 JSONL 风格 stdout，因此 env 已附带兼容开关。"
            );
            case CLAUDE_CODE -> buildJsonExport(
                    target,
                    ".mcp.json",
                    true,
                    launch,
                    "可合并到项目 .mcp.json，或按 Claude Code 官方文档使用 claude mcp add-json。"
            );
            case CODEX -> buildCodexTomlExport(launch);
        };
    }

    private LaunchCommand buildLaunchCommand(ConnectionDraft draft) {
        String command;
        List<String> args = new ArrayList<>();
        if (isInstalledApplicationDir()) {
            if (!hasInstalledLauncher()) {
                throw new IllegalStateException("已安装版本缺少 dbmcp-mcp.exe，请修复安装后再导出 MCP 配置。");
            }
            command = installedLauncher().toString();
        } else if (useLocalLauncher()) {
            command = ensureLocalLauncherScript().toString();
            args.add("mcp");
        } else {
            command = settings.mavenCommand();
            args.add("-q");
            args.add("-f");
            args.add(projectRoot.resolve("pom.xml").toString());
            args.add("-DskipTests");
            args.add("-Dexec.mainClass=cn.dbmcp.Main");
            args.add("-Dexec.args=mcp");
            args.add("exec:java");
        }

        Map<String, String> env = new LinkedHashMap<>();
        if (draft.id() != null && draft.id() > 0) {
            env.put("DBMCP_PROFILE_ID", String.valueOf(draft.id()));
        }
        env.put("DBMCP_PROJECT_ROOT", resolveProjectRootForExport().toString());
        env.put("DBMCP_STDIO_OUTPUT_MODE", "jsonl");
        return new LaunchCommand(command, List.copyOf(args), Map.copyOf(env));
    }

    private boolean hasInstalledLauncher() {
        return Files.isRegularFile(installedLauncher());
    }

    private boolean isInstalledApplicationDir() {
        return Files.isRegularFile(applicationDir.resolve(INSTALLED_GUI_LAUNCHER_NAME));
    }

    private Path installedLauncher() {
        return applicationDir.resolve(INSTALLED_LAUNCHER_NAME);
    }

    private ExportedMcpConfig buildJsonExport(IdeTarget target,
                                              String suggestedFileName,
                                              boolean includeType,
                                              LaunchCommand launch,
                                              String usageHint) {
        ObjectNode root = objectMapper.createObjectNode();
        ObjectNode servers = root.putObject("mcpServers");
        ObjectNode server = servers.putObject(SERVER_NAME);
        if (includeType) {
            server.put("type", "stdio");
        }
        server.put("command", launch.command());
        ArrayNode args = server.putArray("args");
        for (String value : launch.args()) {
            args.add(value);
        }
        ObjectNode env = server.putObject("env");
        for (Map.Entry<String, String> entry : launch.env().entrySet()) {
            env.put(entry.getKey(), entry.getValue());
        }

        try {
            String content = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(root);
            return new ExportedMcpConfig(
                    target,
                    suggestedFileName,
                    content,
                    ExportedMcpConfig.ContentFormat.JSON,
                    withQuerySafetyHint(usageHint)
            );
        } catch (Exception ex) {
            throw new IllegalStateException("导出 MCP 配置失败", ex);
        }
    }

    private ExportedMcpConfig buildCodexTomlExport(LaunchCommand launch) {
        StringBuilder content = new StringBuilder();
        content.append("[mcp_servers.").append(SERVER_NAME).append("]\n");
        content.append("command = ").append(tomlString(launch.command())).append('\n');
        content.append("args = ").append(tomlArray(launch.args())).append('\n');
        content.append('\n');
        content.append("[mcp_servers.").append(SERVER_NAME).append(".env]\n");
        for (Map.Entry<String, String> entry : launch.env().entrySet()) {
            content.append(entry.getKey()).append(" = ").append(tomlString(entry.getValue())).append('\n');
        }
        return new ExportedMcpConfig(
                IdeTarget.CODEX,
                "config.toml",
                content.toString(),
                ExportedMcpConfig.ContentFormat.TOML,
                withQuerySafetyHint("合并到 ~/.codex/config.toml 或项目 .codex/config.toml；Codex 官方文档使用 TOML 的 mcp_servers 配置。")
        );
    }

    private String withQuerySafetyHint(String usageHint) {
        return usageHint + " 查询工具默认关闭；开启后仅允许受限的只读 SELECT / WITH，结果会按行数、超时、大小和现有脱敏规则处理；导出配置本身不会授予查询或写入权限。";
    }

    private String tomlArray(List<String> values) {
        StringBuilder builder = new StringBuilder("[");
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                builder.append(", ");
            }
            builder.append(tomlString(values.get(index)));
        }
        builder.append(']');
        return builder.toString();
    }

    private String tomlString(String value) {
        String escaped = value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"");
        return "\"" + escaped + "\"";
    }

    private boolean useLocalLauncher() {
        return hasLocalRuntimeClasspath();
    }

    private Path resolveProjectRootForExport() {
        if (hasInstalledLauncher()) {
            return applicationDir;
        }
        return projectRoot;
    }

    private boolean hasLocalRuntimeClasspath() {
        Path classesDir = projectRoot.resolve("target").resolve("classes");
        Path libDir = projectRoot.resolve("target").resolve("lib");
        if (!Files.isDirectory(classesDir) || !Files.isDirectory(libDir)) {
            return false;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(libDir, "*.jar")) {
            return stream.iterator().hasNext();
        } catch (IOException ex) {
            return false;
        }
    }

    private Path ensureLocalLauncherScript() {
        Path launcher = projectRoot.resolve("target").resolve(LOCAL_LAUNCHER_NAME);
        String content = localLauncherContent();
        try {
            Files.createDirectories(launcher.getParent());
            if (!Files.isRegularFile(launcher) || !content.equals(Files.readString(launcher, StandardCharsets.UTF_8))) {
                Files.writeString(launcher, content, StandardCharsets.UTF_8);
            }
            return launcher;
        } catch (IOException ex) {
            throw new IllegalStateException("无法生成本地启动器", ex);
        }
    }

    private String localLauncherContent() {
        String defaultJava = Path.of(System.getProperty("java.home"), "bin", "java.exe").toString();
        return String.join("\r\n",
                "@echo off",
                "setlocal",
                "set \"ROOT=%~dp0\"",
                "set \"JAVA_EXE=" + defaultJava + "\"",
                "if defined JAVA_HOME if exist \"%JAVA_HOME%\\bin\\java.exe\" set \"JAVA_EXE=%JAVA_HOME%\\bin\\java.exe\"",
                "if not exist \"%JAVA_EXE%\" set \"JAVA_EXE=java\"",
                "\"%JAVA_EXE%\" -cp \"%ROOT%classes;%ROOT%lib\\*\" cn.dbmcp.Main %*",
                "endlocal",
                ""
        );
    }

    private record LaunchCommand(String command, List<String> args, Map<String, String> env) {
    }
}
