package cn.dbmcp.config;

public record AppSettings(String mavenCommand,
                          int previewLimit,
                          Long activeProfileId,
                          boolean showSystemObjects) {
    public AppSettings(String mavenCommand, int previewLimit, Long activeProfileId) {
        this(mavenCommand, previewLimit, activeProfileId, false);
    }

    public static AppSettings defaults(String mavenCommand) {
        return new AppSettings(mavenCommand, 20, null, false);
    }

    public AppSettings withMavenCommand(String value) {
        return new AppSettings(value, previewLimit, activeProfileId, showSystemObjects);
    }

    public AppSettings withPreviewLimit(int value) {
        return new AppSettings(mavenCommand, value, activeProfileId, showSystemObjects);
    }

    public AppSettings withActiveProfileId(Long value) {
        return new AppSettings(mavenCommand, previewLimit, value, showSystemObjects);
    }

    public AppSettings withShowSystemObjects(boolean value) {
        return new AppSettings(mavenCommand, previewLimit, activeProfileId, value);
    }
}
