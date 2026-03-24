package cn.dbmcp.core.service;

import cn.dbmcp.config.SensitiveColumnSettings;
import cn.dbmcp.core.model.ColumnMetadata;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.MaskRule;
import cn.dbmcp.core.model.PreviewData;
import cn.dbmcp.core.model.SchemaMetadata;
import cn.dbmcp.core.model.TableMaskOverview;
import cn.dbmcp.core.model.TableMetadata;
import cn.dbmcp.core.store.ProfileRepository;

import java.util.List;

public final class MetadataService {
    private final ProfileRepository repository;
    private final ConnectionService connectionService;
    private final MaskingService maskingService = new MaskingService();

    public MetadataService(ProfileRepository repository, ConnectionService connectionService) {
        this.repository = repository;
        this.connectionService = connectionService;
    }

    public List<SchemaMetadata> loadSchemas(ConnectionDraft draft) throws Exception {
        ConnectionDraft normalized = connectionService.normalizeDraft(draft);
        return connectionService.adapterFor(normalized.dbType()).loadSchemas(normalized);
    }

    public List<SchemaMetadata> loadSchemas(ConnectionDraft draft, String catalogName) throws Exception {
        ConnectionDraft normalized = withCatalog(connectionService.normalizeDraft(draft), catalogName);
        return connectionService.adapterFor(normalized.dbType()).loadSchemas(normalized);
    }

    public List<String> loadCatalogs(ConnectionDraft draft) throws Exception {
        ConnectionDraft normalized = connectionService.normalizeDraft(draft);
        return connectionService.adapterFor(normalized.dbType()).loadCatalogs(normalized);
    }

    public List<TableMetadata> loadTables(ConnectionDraft draft, String schemaName) throws Exception {
        return loadTables(draft, null, schemaName);
    }

    public List<TableMetadata> loadTables(ConnectionDraft draft, String catalogName, String schemaName) throws Exception {
        ConnectionDraft normalized = connectionService.normalizeDraft(draft);
        ConnectionDraft scoped = withCatalog(normalized, catalogName);
        return connectionService.adapterFor(scoped.dbType()).loadTables(scoped, catalogName, resolveSchemaName(scoped, schemaName));
    }

    public List<ColumnMetadata> loadColumns(ConnectionDraft draft, String schemaName, String tableName) throws Exception {
        return loadColumns(draft, null, schemaName, tableName);
    }

    public List<ColumnMetadata> loadColumns(ConnectionDraft draft, String catalogName, String schemaName, String tableName) throws Exception {
        ConnectionDraft normalized = connectionService.normalizeDraft(draft);
        ConnectionDraft scoped = withCatalog(normalized, catalogName);
        return connectionService.adapterFor(scoped.dbType()).loadColumns(scoped, catalogName, resolveSchemaName(scoped, schemaName), tableName);
    }

    public PreviewData preview(ConnectionDraft draft, String schemaName, String tableName, int limit) throws Exception {
        return preview(draft, schemaName, tableName, limit, SensitiveColumnSettings.defaults(), false);
    }

    public PreviewData preview(ConnectionDraft draft,
                               String catalogName,
                               String schemaName,
                               String tableName,
                               int limit) throws Exception {
        return preview(draft, catalogName, schemaName, tableName, limit, SensitiveColumnSettings.defaults(), false);
    }

    public PreviewData preview(ConnectionDraft draft,
                               String schemaName,
                               String tableName,
                               int limit,
                               SensitiveColumnSettings sensitiveColumnSettings,
                               boolean autoSensitiveMaskEnabled) throws Exception {
        return preview(draft, null, schemaName, tableName, limit, sensitiveColumnSettings, autoSensitiveMaskEnabled);
    }

    public PreviewData preview(ConnectionDraft draft,
                               String catalogName,
                               String schemaName,
                               String tableName,
                               int limit,
                               SensitiveColumnSettings sensitiveColumnSettings,
                               boolean autoSensitiveMaskEnabled) throws Exception {
        return loadTableMaskOverview(draft, catalogName, schemaName, tableName, limit, sensitiveColumnSettings, autoSensitiveMaskEnabled).previewData();
    }

    public TableMaskOverview loadTableMaskOverview(ConnectionDraft draft,
                                                   String schemaName,
                                                   String tableName,
                                                   int limit,
                                                   SensitiveColumnSettings sensitiveColumnSettings,
                                                   boolean autoSensitiveMaskEnabled) throws Exception {
        return loadTableMaskOverview(draft, null, schemaName, tableName, limit, sensitiveColumnSettings, autoSensitiveMaskEnabled);
    }

    public TableMaskOverview loadTableMaskOverview(ConnectionDraft draft,
                                                   String catalogName,
                                                   String schemaName,
                                                   String tableName,
                                                   int limit,
                                                   SensitiveColumnSettings sensitiveColumnSettings,
                                                   boolean autoSensitiveMaskEnabled) throws Exception {
        ConnectionDraft normalized = connectionService.normalizeDraft(draft);
        ConnectionDraft scoped = withCatalog(normalized, catalogName);
        String resolvedSchemaName = resolveSchemaName(scoped, schemaName);
        String effectiveDatabaseName = effectiveDatabaseName(scoped, catalogName);
        List<ColumnMetadata> columns = loadColumns(scoped, catalogName, resolvedSchemaName, tableName);
        long profileId = normalized.id() == null ? -1L : normalized.id();
        List<MaskRule> rules = repository.findRules(profileId);
        List<java.util.Map<String, Object>> rows = connectionService.adapterFor(scoped.dbType())
                .previewRows(scoped, catalogName, resolvedSchemaName, tableName, limit);
        return maskingService.buildTableMaskOverview(
                columns,
                rows,
                rules,
                effectiveDatabaseName,
                resolvedSchemaName,
                tableName,
                sensitiveColumnSettings,
                autoSensitiveMaskEnabled
        );
    }

    private String resolveSchemaName(ConnectionDraft draft, String schemaName) {
        if (schemaName != null && !schemaName.isBlank()) {
            return schemaName.trim();
        }
        return connectionService.defaultSchemaName(draft);
    }

    private ConnectionDraft withCatalog(ConnectionDraft draft, String catalogName) {
        if (draft == null || catalogName == null || catalogName.isBlank()) {
            return draft;
        }
        if (catalogName.trim().equalsIgnoreCase(draft.databaseName())) {
            return draft;
        }
        return new ConnectionDraft(
                draft.id(),
                draft.name(),
                draft.dbType(),
                draft.host(),
                draft.port(),
                catalogName.trim(),
                draft.schemaName(),
                draft.username(),
                draft.password(),
                draft.extraOptions(),
                draft.active()
        );
    }

    private String effectiveDatabaseName(ConnectionDraft draft, String catalogName) {
        if (catalogName != null && !catalogName.isBlank()) {
            return catalogName.trim();
        }
        return draft == null ? null : draft.databaseName();
    }
}
