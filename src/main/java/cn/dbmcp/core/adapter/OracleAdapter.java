package cn.dbmcp.core.adapter;

import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;

public final class OracleAdapter extends AbstractJdbcAdapter {
    @Override
    public DbType type() {
        return DbType.ORACLE;
    }

    @Override
    protected String driverClassName() {
        return type().driverClassName();
    }

    @Override
    protected String buildJdbcUrl(ConnectionDraft draft) {
        if (draft.databaseName() == null || draft.databaseName().isBlank()) {
            throw new IllegalArgumentException("Oracle 连接需要填写服务名");
        }
        return "jdbc:oracle:thin:@//" + draft.host() + ":" + draft.port() + "/" + draft.databaseName().trim();
    }
}
