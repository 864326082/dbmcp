package cn.dbmcp.config;

import cn.dbmcp.core.model.QueryLimits;

public record AppSettings(String mavenCommand,
                          int previewLimit,
                          Long activeProfileId,
                          boolean showSystemObjects,
                          boolean mcpWriteEnabled,
                          boolean mcpQueryEnabled,
                          int mcpQueryMaxRows,
                          int mcpQueryTimeoutSeconds,
                          long mcpQueryMaxResultBytes) {
    public AppSettings(String mavenCommand, int previewLimit, Long activeProfileId) {
        this(mavenCommand, previewLimit, activeProfileId, false, false, false,
                QueryLimits.DEFAULT_MAX_ROWS,
                QueryLimits.DEFAULT_TIMEOUT_SECONDS,
                QueryLimits.DEFAULT_MAX_RESULT_BYTES);
    }

    public AppSettings(String mavenCommand, int previewLimit, Long activeProfileId, boolean showSystemObjects) {
        this(mavenCommand, previewLimit, activeProfileId, showSystemObjects, false, false,
                QueryLimits.DEFAULT_MAX_ROWS,
                QueryLimits.DEFAULT_TIMEOUT_SECONDS,
                QueryLimits.DEFAULT_MAX_RESULT_BYTES);
    }

    public AppSettings(String mavenCommand,
                       int previewLimit,
                       Long activeProfileId,
                       boolean showSystemObjects,
                       boolean mcpWriteEnabled) {
        this(mavenCommand, previewLimit, activeProfileId, showSystemObjects, mcpWriteEnabled, false,
                QueryLimits.DEFAULT_MAX_ROWS,
                QueryLimits.DEFAULT_TIMEOUT_SECONDS,
                QueryLimits.DEFAULT_MAX_RESULT_BYTES);
    }

    public static AppSettings defaults(String mavenCommand) {
        return new AppSettings(mavenCommand, 20, null, false, false, false,
                QueryLimits.DEFAULT_MAX_ROWS,
                QueryLimits.DEFAULT_TIMEOUT_SECONDS,
                QueryLimits.DEFAULT_MAX_RESULT_BYTES);
    }

    public AppSettings withMavenCommand(String value) {
        return copy(value, previewLimit, activeProfileId, showSystemObjects, mcpWriteEnabled, mcpQueryEnabled,
                mcpQueryMaxRows, mcpQueryTimeoutSeconds, mcpQueryMaxResultBytes);
    }

    public AppSettings withPreviewLimit(int value) {
        return copy(mavenCommand, value, activeProfileId, showSystemObjects, mcpWriteEnabled, mcpQueryEnabled,
                mcpQueryMaxRows, mcpQueryTimeoutSeconds, mcpQueryMaxResultBytes);
    }

    public AppSettings withActiveProfileId(Long value) {
        return copy(mavenCommand, previewLimit, value, showSystemObjects, mcpWriteEnabled, mcpQueryEnabled,
                mcpQueryMaxRows, mcpQueryTimeoutSeconds, mcpQueryMaxResultBytes);
    }

    public AppSettings withShowSystemObjects(boolean value) {
        return copy(mavenCommand, previewLimit, activeProfileId, value, mcpWriteEnabled, mcpQueryEnabled,
                mcpQueryMaxRows, mcpQueryTimeoutSeconds, mcpQueryMaxResultBytes);
    }

    public AppSettings withMcpWriteEnabled(boolean value) {
        return copy(mavenCommand, previewLimit, activeProfileId, showSystemObjects, value, mcpQueryEnabled,
                mcpQueryMaxRows, mcpQueryTimeoutSeconds, mcpQueryMaxResultBytes);
    }

    public AppSettings withMcpQueryEnabled(boolean value) {
        return copy(mavenCommand, previewLimit, activeProfileId, showSystemObjects, mcpWriteEnabled, value,
                mcpQueryMaxRows, mcpQueryTimeoutSeconds, mcpQueryMaxResultBytes);
    }

    public AppSettings withMcpQueryLimits(QueryLimits limits) {
        QueryLimits safe = limits == null ? QueryLimits.defaults() : limits.clampToProductLimits();
        return copy(mavenCommand, previewLimit, activeProfileId, showSystemObjects, mcpWriteEnabled, mcpQueryEnabled,
                safe.maxRows(), safe.timeoutSeconds(), safe.maxResultBytes());
    }

    public QueryLimits mcpQueryLimits() {
        try {
            return new QueryLimits(mcpQueryMaxRows, mcpQueryTimeoutSeconds, mcpQueryMaxResultBytes).clampToProductLimits();
        } catch (IllegalArgumentException ex) {
            return QueryLimits.defaults();
        }
    }

    private AppSettings copy(String newMavenCommand,
                             int newPreviewLimit,
                             Long newActiveProfileId,
                             boolean newShowSystemObjects,
                             boolean newMcpWriteEnabled,
                             boolean newMcpQueryEnabled,
                             int newMcpQueryMaxRows,
                             int newMcpQueryTimeoutSeconds,
                             long newMcpQueryMaxResultBytes) {
        return new AppSettings(
                newMavenCommand,
                newPreviewLimit,
                newActiveProfileId,
                newShowSystemObjects,
                newMcpWriteEnabled,
                newMcpQueryEnabled,
                newMcpQueryMaxRows,
                newMcpQueryTimeoutSeconds,
                newMcpQueryMaxResultBytes
        );
    }
}
