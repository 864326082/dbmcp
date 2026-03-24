package cn.dbmcp.core.model;

public enum RuleOrigin {
    MANUAL,
    AUTO,
    DEFAULT_ALLOW,
    @Deprecated
    DEFAULT_DENY
}
