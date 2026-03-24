package cn.dbmcp;

import cn.dbmcp.app.AppContext;
import cn.dbmcp.app.DbmcpApplication;
import cn.dbmcp.mcp.McpJsonRpcServer;
import javafx.application.Application;

import java.util.Arrays;

public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        if (isMcpMode(args)) {
            try (AppContext context = AppContext.create()) {
                new McpJsonRpcServer(context).run();
            } catch (Exception ex) {
                ex.printStackTrace(System.err);
                System.exit(1);
            }
            return;
        }

        Application.launch(DbmcpApplication.class, args);
    }

    private static boolean isMcpMode(String[] args) {
        return Arrays.stream(args)
                .anyMatch(arg -> "mcp".equalsIgnoreCase(arg) || "--mcp".equalsIgnoreCase(arg));
    }
}
