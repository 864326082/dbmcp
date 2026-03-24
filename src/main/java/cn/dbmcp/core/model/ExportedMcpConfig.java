package cn.dbmcp.core.model;

public record ExportedMcpConfig(IdeTarget target,
                                String suggestedFileName,
                                String content,
                                ContentFormat format,
                                String usageHint) {
    public String json() {
        return content;
    }

    public String formatName() {
        return format.wireName();
    }

    public enum ContentFormat {
        JSON("json"),
        TOML("toml");

        private final String wireName;

        ContentFormat(String wireName) {
            this.wireName = wireName;
        }

        public String wireName() {
            return wireName;
        }
    }
}
