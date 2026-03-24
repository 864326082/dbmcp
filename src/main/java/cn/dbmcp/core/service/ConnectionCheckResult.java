package cn.dbmcp.core.service;

public record ConnectionCheckResult(boolean success, String message) {
    public static ConnectionCheckResult ok(String message) {
        return new ConnectionCheckResult(true, message);
    }

    public static ConnectionCheckResult fail(String message) {
        return new ConnectionCheckResult(false, message);
    }
}
