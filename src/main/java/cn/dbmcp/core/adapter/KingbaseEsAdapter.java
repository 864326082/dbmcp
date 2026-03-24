package cn.dbmcp.core.adapter;

import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;

public final class KingbaseEsAdapter extends AbstractJdbcAdapter {
    @Override
    public DbType type() {
        return DbType.KINGBASE_ES;
    }

    @Override
    protected String driverClassName() {
        return type().driverClassName();
    }

    @Override
    protected String buildJdbcUrl(ConnectionDraft draft) {
        StringBuilder url = new StringBuilder("jdbc:kingbase8://");
        url.append(draft.host()).append(":").append(draft.port());
        if (draft.databaseName() != null && !draft.databaseName().isBlank()) {
            url.append("/").append(draft.databaseName().trim());
        }
        return url.toString();
    }
}
