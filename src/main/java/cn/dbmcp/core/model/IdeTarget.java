package cn.dbmcp.core.model;

public enum IdeTarget {
    KIRO("Kiro"),
    CURSOR("Cursor"),
    TRAE("Trae"),
    CLAUDE_CODE("Claude Code"),
    CODEX("Codex");

    private final String displayName;

    IdeTarget(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    @Override
    public String toString() {
        return displayName;
    }
}
