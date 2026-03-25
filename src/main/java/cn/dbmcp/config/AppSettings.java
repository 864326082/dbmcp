package cn.dbmcp.config;

public record AppSettings(String mavenCommand,
                          int previewLimit,
                          Long activeProfileId,
                          boolean showSystemObjects,
                          boolean mcpWriteEnabled) {
    public AppSettings(String mavenCommand, int previewLimit, Long activeProfileId) {
        this(mavenCommand, previewLimit, activeProfileId, false, false);
    }

    public AppSettings(String mavenCommand, int previewLimit, Long activeProfileId, boolean showSystemObjects) {
        this(mavenCommand, previewLimit, activeProfileId, showSystemObjects, false);
    }

    public static AppSettings defaults(String mavenCommand) {
        return new AppSettings(mavenCommand, 20, null, false, false);
    }

    public AppSettings withMavenCommand(String value) {
        return new AppSettings(value, previewLimit, activeProfileId, showSystemObjects, mcpWriteEnabled);
    }

    public AppSettings withPreviewLimit(int value) {
        return new AppSettings(mavenCommand, value, activeProfileId, showSystemObjects, mcpWriteEnabled);
    }

    public AppSettings withActiveProfileId(Long value) {
        return new AppSettings(mavenCommand, previewLimit, value, showSystemObjects, mcpWriteEnabled);
    }

    public AppSettings withShowSystemObjects(boolean value) {
        return new AppSettings(mavenCommand, previewLimit, activeProfileId, value, mcpWriteEnabled);
    }

    public AppSettings withMcpWriteEnabled(boolean value) {
        return new AppSettings(mavenCommand, previewLimit, activeProfileId, showSystemObjects, value);
    }
}
