package cn.dbmcp.core.adapter;

import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;

public final class PostgresqlAdapter extends AbstractJdbcAdapter {
    @Override
    public DbType type() {
        return DbType.POSTGRESQL;
    }

    @Override
    protected String driverClassName() {
        return type().driverClassName();
    }

    @Override
    protected String buildJdbcUrl(ConnectionDraft draft) {
        StringBuilder url = new StringBuilder("jdbc:postgresql://");
        url.append(draft.host()).append(":").append(draft.port());
        if (draft.databaseName() != null && !draft.databaseName().isBlank()) {
            url.append("/").append(draft.databaseName().trim());
        }
        return url.toString();
    }
}
