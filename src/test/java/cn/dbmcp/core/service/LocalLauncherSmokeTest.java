package cn.dbmcp.core.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class LocalLauncherSmokeTest {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void generatedDesktopLauncherUsesJavaw() throws Exception {
        assumeTrue(System.getProperty("os.name").toLowerCase().contains("win"));

        Path projectRoot = Path.of(System.getProperty("user.dir"));
        Path launcher = projectRoot.resolve("target").resolve("dbmcp.cmd");
        assumeTrue(Files.isRegularFile(launcher), "desktop launcher must exist after compile phase");

        String content = Files.readString(launcher, StandardCharsets.UTF_8);
        assertTrue(content.contains("javaw.exe"));
        assertTrue(content.contains("cn.dbmcp.Main"));
        assertTrue(content.contains("start \"\""));
    }

    @Test
    void generatedLauncherCompletesMcpHandshake() throws Exception {
        assumeTrue(System.getProperty("os.name").toLowerCase().contains("win"));

        Path projectRoot = Path.of(System.getProperty("user.dir"));
        Path launcher = projectRoot.resolve("target").resolve("dbmcp-mcp.cmd");
        assumeTrue(Files.isRegularFile(launcher), "launcher must exist after compile phase");

        Process process = new ProcessBuilder("cmd.exe", "/c", launcher.toString(), "mcp")
                .directory(projectRoot.toFile())
                .start();

        byte[] request = requestBytes(
                """
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}
                """,
                """
                {"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}
                """,
                """
                {"jsonrpc":"2.0","id":3,"method":"shutdown","params":{}}
                """
        );
        process.getOutputStream().write(request);
        process.getOutputStream().flush();
        process.getOutputStream().close();

        CompletableFuture<byte[]> stdoutFuture = readAsync(process.getInputStream());
        CompletableFuture<byte[]> stderrFuture = readAsync(process.getErrorStream());
        boolean finished = process.waitFor(30, TimeUnit.SECONDS);
        assertTrue(finished, "launcher process did not exit in time");
        assertEquals(0, process.exitValue());

        String stderr = new String(stderrFuture.get(5, TimeUnit.SECONDS), StandardCharsets.UTF_8);
        assertEquals("", stderr);

        List<JsonNode> responses = parseResponses(stdoutFuture.get(5, TimeUnit.SECONDS));
        assertEquals(3, responses.size());
        assertEquals("2024-11-05", responses.get(0).path("result").path("protocolVersion").asText());
        assertTrue(responses.get(1).path("result").path("tools").isArray());
        assertTrue(responses.get(1).path("result").path("tools").size() >= 1);
        assertTrue(responses.get(2).path("result").isNull());
    }

    @Test
    void packagedMcpLauncherCompletesMcpHandshakeWithoutExtraArgs() throws Exception {
        assumeTrue(System.getProperty("os.name").toLowerCase().contains("win"));

        Path projectRoot = Path.of(System.getProperty("user.dir"));
        Path launcher = projectRoot.resolve("target").resolve("jpackage").resolve("dbmcp").resolve("dbmcp-mcp.exe");
        assumeTrue(Files.isRegularFile(launcher), "packaged MCP launcher must exist after windows-installer packaging");

        Process process = new ProcessBuilder(launcher.toString())
                .directory(launcher.getParent().toFile())
                .start();

        byte[] request = requestBytes(
                """
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}
                """,
                """
                {"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}
                """,
                """
                {"jsonrpc":"2.0","id":3,"method":"shutdown","params":{}}
                """
        );
        process.getOutputStream().write(request);
        process.getOutputStream().flush();
        process.getOutputStream().close();

        CompletableFuture<byte[]> stdoutFuture = readAsync(process.getInputStream());
        CompletableFuture<byte[]> stderrFuture = readAsync(process.getErrorStream());
        boolean finished = process.waitFor(30, TimeUnit.SECONDS);
        assertTrue(finished, "packaged launcher process did not exit in time");
        assertEquals(0, process.exitValue());

        String stderr = new String(stderrFuture.get(5, TimeUnit.SECONDS), StandardCharsets.UTF_8);
        assertEquals("", stderr);

        List<JsonNode> responses = parseResponses(stdoutFuture.get(5, TimeUnit.SECONDS));
        assertEquals(3, responses.size());
        assertEquals("2024-11-05", responses.get(0).path("result").path("protocolVersion").asText());
        assertTrue(responses.get(1).path("result").path("tools").isArray());
        assertTrue(responses.get(2).path("result").isNull());
    }

    private byte[] requestBytes(String... messages) {
        ByteArrayOutputStream request = new ByteArrayOutputStream();
        for (String message : messages) {
            byte[] payload = compactJson(message).getBytes(StandardCharsets.UTF_8);
            byte[] header = ("Content-Length: " + payload.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
            request.writeBytes(header);
            request.writeBytes(payload);
        }
        return request.toByteArray();
    }

    private byte[] readAll(InputStream inputStream) throws Exception {
        return inputStream.readAllBytes();
    }

    private CompletableFuture<byte[]> readAsync(InputStream inputStream) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return readAll(inputStream);
            } catch (Exception exception) {
                throw new CompletionException(exception);
            }
        });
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

    private int findHeaderEnd(byte[] bytes, int start) {
        for (int i = start; i <= bytes.length - 4; i++) {
            if (bytes[i] == '\r' && bytes[i + 1] == '\n' && bytes[i + 2] == '\r' && bytes[i + 3] == '\n') {
                return i;
            }
        }
        return -1;
    }

    private String compactJson(String json) {
        return json.replace("\r", "").replace("\n", "").trim();
    }
}
