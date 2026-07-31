package cn.dbmcp.core.model;

/**
 * Resource limits applied to an MCP read query.
 *
 * <p>The configured values are deliberately kept separate from the request
 * values. A caller may ask for a smaller limit, but can never exceed the
 * product hard ceiling.</p>
 */
public record QueryLimits(int maxRows, int timeoutSeconds, long maxResultBytes) {
    public static final int DEFAULT_MAX_ROWS = 200;
    public static final int HARD_MAX_ROWS = 1_000;
    public static final int DEFAULT_TIMEOUT_SECONDS = 10;
    public static final int HARD_MAX_TIMEOUT_SECONDS = 30;
    public static final long DEFAULT_MAX_RESULT_BYTES = 1L * 1024 * 1024;
    public static final long HARD_MAX_RESULT_BYTES = 5L * 1024 * 1024;

    public QueryLimits {
        if (maxRows <= 0 || timeoutSeconds <= 0 || maxResultBytes <= 0) {
            throw new IllegalArgumentException("查询限制必须是正数。");
        }
    }

    public static QueryLimits defaults() {
        return new QueryLimits(DEFAULT_MAX_ROWS, DEFAULT_TIMEOUT_SECONDS, DEFAULT_MAX_RESULT_BYTES);
    }

    public static QueryLimits hardDefaults() {
        return new QueryLimits(HARD_MAX_ROWS, HARD_MAX_TIMEOUT_SECONDS, HARD_MAX_RESULT_BYTES);
    }

    public QueryLimits clampToProductLimits() {
        return new QueryLimits(
                Math.min(maxRows, HARD_MAX_ROWS),
                Math.min(timeoutSeconds, HARD_MAX_TIMEOUT_SECONDS),
                Math.min(maxResultBytes, HARD_MAX_RESULT_BYTES)
        );
    }

    public int effectiveRows(int requested) {
        return clampRequested(requested, maxRows, HARD_MAX_ROWS);
    }

    public int effectiveTimeoutSeconds(int requested) {
        return clampRequested(requested, timeoutSeconds, HARD_MAX_TIMEOUT_SECONDS);
    }

    public long effectiveResultBytes() {
        return Math.min(maxResultBytes, HARD_MAX_RESULT_BYTES);
    }

    private int clampRequested(int requested, int configured, int hardMaximum) {
        int safeConfigured = Math.max(1, Math.min(configured, hardMaximum));
        if (requested <= 0) {
            return safeConfigured;
        }
        return Math.max(1, Math.min(requested, safeConfigured));
    }
}
