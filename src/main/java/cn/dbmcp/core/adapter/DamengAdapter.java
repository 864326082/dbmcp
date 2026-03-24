package cn.dbmcp.core.adapter;

import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;

import java.sql.Connection;
import java.sql.SQLException;

public final class DamengAdapter extends AbstractJdbcAdapter {
    @Override
    public DbType type() {
        return DbType.DAMENG;
    }

    @Override
    protected String driverClassName() {
        return type().driverClassName();
    }

    @Override
    protected String buildJdbcUrl(ConnectionDraft draft) {
        StringBuilder url = new StringBuilder("jdbc:dm://");
        url.append(draft.host()).append(":").append(draft.port());
        return url.toString();
    }

    @Override
    protected String catalogPattern(Connection connection) throws SQLException {
        return null;
    }
}
