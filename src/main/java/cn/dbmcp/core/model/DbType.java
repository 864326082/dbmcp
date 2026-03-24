package cn.dbmcp.core.model;

public enum DbType {
    SQL_SERVER(
            "SQL Server",
            1433,
            "数据库名",
            "可留空，默认连接服务器默认库",
            "通常为 dbo",
            "dbo",
            "如 encrypt=false;trustServerCertificate=true",
            "com.microsoft.sqlserver.jdbc.SQLServerDriver",
            true,
            true,
            true
    ),
    ORACLE(
            "Oracle",
            1521,
            "服务名",
            "例如 FREEPDB1",
            "通常与用户名一致，可留空",
            null,
            "通常留空，按 key=value;key=value 填写",
            "oracle.jdbc.OracleDriver",
            true,
            true,
            true
    ),
    MYSQL(
            "MySQL",
            3306,
            "数据库名",
            "例如 appdb",
            "通常与数据库名一致，可留空",
            null,
            "通常留空",
            "com.mysql.cj.jdbc.Driver",
            true,
            true,
            true
    ),
    DAMENG(
            "达梦",
            5236,
            "实例名",
            "可留空",
            "例如 SYSDBA，可留空",
            null,
            "通常留空",
            "dm.jdbc.driver.DmDriver",
            true,
            true,
            true
    ),
    POSTGRESQL(
            "PostgreSQL",
            5432,
            "数据库名",
            "例如 appdb",
            "通常为 public，可留空",
            null,
            "通常留空，按 key=value;key=value 填写",
            "org.postgresql.Driver",
            true,
            true,
            true
    ),
    KINGBASE_ES(
            "KingbaseES",
            54321,
            "数据库名",
            "例如 test",
            "通常为 public，可留空",
            null,
            "通常留空，按 key=value;key=value 填写",
            "com.kingbase8.Driver",
            true,
            true,
            true
    ),
    MONGODB(
            "MongoDB",
            27017,
            "默认数据库/认证库",
            "可留空；如需认证可填写 admin 或业务库",
            "",
            null,
            "通常留空，按 key=value;key=value 填写",
            null,
            false,
            false,
            false
    ),
    REDIS(
            "Redis",
            6379,
            "默认逻辑库",
            "可留空；填写时请输入数字，如 0",
            "",
            null,
            "通常留空，按 key=value;key=value 填写",
            null,
            false,
            false,
            false
    );

    private final String displayName;
    private final int defaultPort;
    private final String databaseFieldLabel;
    private final String databaseFieldPrompt;
    private final String schemaFieldPrompt;
    private final String schemaSuggestedValue;
    private final String extraOptionsPrompt;
    private final String driverClassName;
    private final boolean schemaFieldVisible;
    private final boolean usernameRequired;
    private final boolean passwordRequiredOnCreate;

    DbType(String displayName,
           int defaultPort,
           String databaseFieldLabel,
           String databaseFieldPrompt,
           String schemaFieldPrompt,
           String schemaSuggestedValue,
           String extraOptionsPrompt,
           String driverClassName,
           boolean schemaFieldVisible,
           boolean usernameRequired,
           boolean passwordRequiredOnCreate) {
        this.displayName = displayName;
        this.defaultPort = defaultPort;
        this.databaseFieldLabel = databaseFieldLabel;
        this.databaseFieldPrompt = databaseFieldPrompt;
        this.schemaFieldPrompt = schemaFieldPrompt;
        this.schemaSuggestedValue = schemaSuggestedValue;
        this.extraOptionsPrompt = extraOptionsPrompt;
        this.driverClassName = driverClassName;
        this.schemaFieldVisible = schemaFieldVisible;
        this.usernameRequired = usernameRequired;
        this.passwordRequiredOnCreate = passwordRequiredOnCreate;
    }

    public String displayName() {
        return displayName;
    }

    public int defaultPort() {
        return defaultPort;
    }

    public String databaseFieldLabel() {
        return databaseFieldLabel;
    }

    public String databaseFieldPrompt() {
        return databaseFieldPrompt;
    }

    public String schemaFieldPrompt() {
        return schemaFieldPrompt;
    }

    public String schemaSuggestedValue() {
        return schemaSuggestedValue;
    }

    public String extraOptionsPrompt() {
        return extraOptionsPrompt;
    }

    public String driverClassName() {
        return driverClassName;
    }

    public boolean schemaFieldVisible() {
        return schemaFieldVisible;
    }

    public boolean usernameRequired() {
        return usernameRequired;
    }

    public boolean passwordRequiredOnCreate() {
        return passwordRequiredOnCreate;
    }

    public boolean isRelational() {
        return switch (this) {
            case SQL_SERVER, ORACLE, MYSQL, DAMENG, POSTGRESQL, KINGBASE_ES -> true;
            case MONGODB, REDIS -> false;
        };
    }

    public String schemaTerm() {
        return switch (this) {
            case MONGODB -> "数据库";
            case REDIS -> "逻辑库";
            default -> "Schema";
        };
    }

    public String objectTerm() {
        return switch (this) {
            case MONGODB -> "集合";
            case REDIS -> "键";
            default -> "对象";
        };
    }

    public String fieldTerm() {
        return isRelational() ? "列" : "字段";
    }

    @Override
    public String toString() {
        return displayName;
    }
}
