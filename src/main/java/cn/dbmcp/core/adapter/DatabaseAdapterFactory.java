package cn.dbmcp.core.adapter;

import cn.dbmcp.core.model.DbType;

import java.util.EnumMap;
import java.util.Map;

public final class DatabaseAdapterFactory {
    private final Map<DbType, DatabaseAdapter> adapters = new EnumMap<>(DbType.class);

    public DatabaseAdapterFactory() {
        adapters.put(DbType.SQL_SERVER, new SqlServerAdapter());
        adapters.put(DbType.ORACLE, new OracleAdapter());
        adapters.put(DbType.MYSQL, new MysqlAdapter());
        adapters.put(DbType.DAMENG, new DamengAdapter());
        adapters.put(DbType.POSTGRESQL, new PostgresqlAdapter());
        adapters.put(DbType.KINGBASE_ES, new KingbaseEsAdapter());
        adapters.put(DbType.MONGODB, new MongoDbAdapter());
        adapters.put(DbType.REDIS, new RedisAdapter());
    }

    public DatabaseAdapterFactory(Map<DbType, DatabaseAdapter> customAdapters) {
        if (customAdapters == null || customAdapters.isEmpty()) {
            throw new IllegalArgumentException("数据库适配器不能为空。");
        }
        adapters.putAll(customAdapters);
    }

    public DatabaseAdapter get(DbType type) {
        DatabaseAdapter adapter = adapters.get(type);
        if (adapter == null) {
            throw new IllegalArgumentException("不支持的数据库类型: " + type);
        }
        return adapter;
    }
}
