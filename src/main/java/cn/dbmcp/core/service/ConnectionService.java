package cn.dbmcp.core.service;

import cn.dbmcp.core.adapter.DatabaseAdapter;
import cn.dbmcp.core.adapter.DatabaseAdapterFactory;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;
import cn.dbmcp.core.store.ProfileRepository;

public final class ConnectionService {
    private final DatabaseAdapterFactory adapterFactory;
    private final ProfileRepository repository;

    public ConnectionService(DatabaseAdapterFactory adapterFactory, ProfileRepository repository) {
        this.adapterFactory = adapterFactory;
        this.repository = repository;
    }

    public DatabaseAdapter adapterFor(DbType dbType) {
        return adapterFactory.get(dbType);
    }

    public void validateConnectionDraft(ConnectionDraft draft) {
        if (draft == null) {
            throw new IllegalArgumentException("连接信息不能为空。");
        }
        if (isBlank(draft.name())) {
            throw new IllegalArgumentException("连接名称不能为空。");
        }
        if (draft.dbType() == null) {
            throw new IllegalArgumentException("数据库类型不能为空。");
        }
        if (isBlank(draft.host())) {
            throw new IllegalArgumentException("主机不能为空。");
        }
        if (draft.port() <= 0) {
            throw new IllegalArgumentException("端口必须是正整数。");
        }
        if (draft.dbType().usernameRequired() && isBlank(draft.username())) {
            throw new IllegalArgumentException("用户名不能为空。");
        }
        if (draft.id() == null && draft.dbType().passwordRequiredOnCreate() && isBlank(draft.password())) {
            throw new IllegalArgumentException("新建连接时密码不能为空。");
        }
        if (draft.dbType() == DbType.ORACLE && isBlank(draft.databaseName())) {
            throw new IllegalArgumentException("Oracle 连接需要填写服务名。");
        }
        if (draft.dbType() == DbType.REDIS && !isBlank(draft.databaseName())) {
            try {
                int value = Integer.parseInt(draft.databaseName().trim());
                if (value < 0) {
                    throw new IllegalArgumentException("Redis 默认逻辑库必须是非负数字。");
                }
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("Redis 默认逻辑库必须是数字。");
            }
        }
    }

    public String defaultSchemaName(ConnectionDraft draft) {
        if (draft == null || draft.dbType() == null) {
            return null;
        }
        if (!isBlank(draft.schemaName())) {
            return draft.schemaName().trim();
        }
        return switch (draft.dbType()) {
            case MONGODB -> blankToNull(draft.databaseName());
            case REDIS -> isBlank(draft.databaseName()) ? null : "db" + draft.databaseName().trim();
            default -> null;
        };
    }

    public ConnectionCheckResult testConnection(ConnectionDraft draft) {
        try {
            validateConnectionDraft(draft);
            String message = adapterFor(draft.dbType()).testConnection(normalizeDraft(draft));
            return ConnectionCheckResult.ok(message == null || message.isBlank() ? "连接成功" : message);
        } catch (Exception ex) {
            return ConnectionCheckResult.fail(ex.getMessage());
        }
    }

    public ConnectionCheckResult testSavedConnection(long profileId) {
        try {
            ConnectionDraft draft = repository.loadDraft(profileId);
            return testConnection(draft);
        } catch (Exception ex) {
            return ConnectionCheckResult.fail(ex.getMessage());
        }
    }

    public ConnectionDraft normalizeDraft(ConnectionDraft draft) {
        if (draft == null) {
            return null;
        }
        String username = draft.username();
        if ((draft.dbType() == DbType.MONGODB || draft.dbType() == DbType.REDIS) && isBlank(username)) {
            username = "";
        }
        String schemaName = draft.dbType() != null && draft.dbType().schemaFieldVisible()
                ? blankToNull(draft.schemaName())
                : null;
        return new ConnectionDraft(
                draft.id(),
                blankToNull(draft.name()),
                draft.dbType(),
                blankToNull(draft.host()),
                draft.port(),
                blankToNull(draft.databaseName()),
                schemaName,
                username == null ? null : username.trim(),
                draft.password(),
                blankToNull(draft.extraOptions()),
                draft.active()
        );
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String blankToNull(String value) {
        return isBlank(value) ? null : value.trim();
    }
}
