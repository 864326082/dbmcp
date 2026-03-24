package cn.dbmcp.core.adapter;

import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;

public final class MysqlAdapter extends AbstractJdbcAdapter {
    @Override
    public DbType type() {
        return DbType.MYSQL;
    }

    @Override
    protected String driverClassName() {
        return type().driverClassName();
    }

    @Override
    protected String buildJdbcUrl(ConnectionDraft draft) {
        StringBuilder url = new StringBuilder("jdbc:mysql://");
        url.append(draft.host()).append(":").append(draft.port());
        if (draft.databaseName() != null && !draft.databaseName().isBlank()) {
            url.append("/").append(draft.databaseName().trim());
        }
        url.append("?useUnicode=true&characterEncoding=utf8&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai");
        return url.toString();
    }
}
