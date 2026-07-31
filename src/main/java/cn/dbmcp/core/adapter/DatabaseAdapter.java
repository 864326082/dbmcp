package cn.dbmcp.core.adapter;

import cn.dbmcp.core.model.ColumnMetadata;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;
import cn.dbmcp.core.model.QueryLimits;
import cn.dbmcp.core.model.QueryResult;
import cn.dbmcp.core.model.SchemaMetadata;
import cn.dbmcp.core.model.TableMetadata;

import java.util.List;
import java.util.Map;

public interface DatabaseAdapter {
    DbType type();

    String testConnection(ConnectionDraft draft) throws Exception;

    default List<String> loadCatalogs(ConnectionDraft draft) throws Exception {
        return List.of();
    }

    List<SchemaMetadata> loadSchemas(ConnectionDraft draft) throws Exception;

    List<TableMetadata> loadTables(ConnectionDraft draft, String schemaName) throws Exception;

    default List<TableMetadata> loadTables(ConnectionDraft draft, String catalogName, String schemaName) throws Exception {
        return loadTables(draft, schemaName);
    }

    List<ColumnMetadata> loadColumns(ConnectionDraft draft, String schemaName, String tableName) throws Exception;

    default List<ColumnMetadata> loadColumns(ConnectionDraft draft, String catalogName, String schemaName, String tableName) throws Exception {
        return loadColumns(draft, schemaName, tableName);
    }

    List<Map<String, Object>> previewRows(ConnectionDraft draft, String schemaName, String tableName, int limit) throws Exception;

    default boolean supportsWriteSql() {
        return false;
    }

    default boolean supportsReadQuery() {
        return false;
    }

    default QueryResult executeReadQuery(ConnectionDraft draft,
                                         String sql,
                                         List<Object> parameters,
                                         QueryLimits limits) throws Exception {
        throw new UnsupportedOperationException("当前数据库类型暂不支持 SQL 查询。");
    }

    default int executeWriteSql(ConnectionDraft draft, String sql) throws Exception {
        throw new UnsupportedOperationException("当前数据库类型暂不支持 SQL 写入。");
    }

    default List<Map<String, Object>> previewRows(ConnectionDraft draft,
                                                  String catalogName,
                                                  String schemaName,
                                                  String tableName,
                                                  int limit) throws Exception {
        return previewRows(draft, schemaName, tableName, limit);
    }
}
