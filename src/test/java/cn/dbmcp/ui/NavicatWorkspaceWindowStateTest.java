package cn.dbmcp.ui;

import cn.dbmcp.core.model.ConnectionProfile;
import cn.dbmcp.core.model.DbType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NavicatWorkspaceWindowStateTest {

    @Test
    void failurePlaceholderDiffersFromLoadingAndEmptyPlaceholdersAreTyped() {
        assertNotEquals(NavicatWorkspaceWindow.loadingPlaceholderText(), NavicatWorkspaceWindow.failurePlaceholderText());
        assertEquals("暂无表", NavicatWorkspaceWindow.emptyObjectPlaceholderText("TABLE"));
        assertEquals("暂无视图", NavicatWorkspaceWindow.emptyObjectPlaceholderText("VIEW"));
        assertEquals("暂无集合", NavicatWorkspaceWindow.emptyObjectPlaceholderText(DbType.MONGODB, "COLLECTION"));
        assertEquals("暂无哈希键", NavicatWorkspaceWindow.emptyObjectPlaceholderText(DbType.REDIS, "HASH"));
    }

    @Test
    void refreshSelectionClearsStaleSchemaContextWhenConnectionIsSelected() {
        NavigationEntry connection = NavigationEntry.connection(new ConnectionProfile(
                2L,
                "postgres",
                DbType.POSTGRESQL,
                "127.0.0.1",
                5432,
                "appdb",
                "public",
                "dbmcp",
                "cipher",
                null,
                true
        ));

        assertTrue(NavicatWorkspaceWindow.refreshSelectionRequestsSchemaReload(connection));
        assertEquals(null, NavicatWorkspaceWindow.refreshSchemaName(connection, "dbo"));
        assertEquals(null, NavicatWorkspaceWindow.refreshObjectTypeFilter(connection, "TABLE"));
    }

    @Test
    void refreshSelectionUsesSelectedSchemaAndCategoryInsteadOfStaleWorkspaceState() {
        NavigationEntry category = NavigationEntry.category(5L, "public", "VIEW", "视图");
        NavigationEntry object = NavigationEntry.object(5L, "public", "TABLE", "users", null);

        assertFalse(NavicatWorkspaceWindow.refreshSelectionRequestsSchemaReload(category));
        assertEquals("public", NavicatWorkspaceWindow.refreshSchemaName(category, "dbo"));
        assertEquals("VIEW", NavicatWorkspaceWindow.refreshObjectTypeFilter(category, "TABLE"));

        assertEquals("public", NavicatWorkspaceWindow.refreshSchemaName(object, "dbo"));
        assertEquals("TABLE", NavicatWorkspaceWindow.refreshObjectTypeFilter(object, null));
    }

    @Test
    void catalogEntriesClearSchemaContextAndSchemaIdsIncludeCatalog() {
        NavigationEntry catalog = NavigationEntry.catalog(5L, "appdb");
        NavigationEntry schemaInAppDb = NavigationEntry.schema(5L, "appdb", "dbo");
        NavigationEntry schemaInReportDb = NavigationEntry.schema(5L, "reportdb", "dbo");

        assertFalse(NavicatWorkspaceWindow.refreshSelectionRequestsSchemaReload(catalog));
        assertEquals(null, NavicatWorkspaceWindow.refreshSchemaName(catalog, "dbo"));
        assertEquals(null, NavicatWorkspaceWindow.refreshObjectTypeFilter(catalog, "TABLE"));

        assertEquals("nav-node-catalog-appdb", catalog.cellId());
        assertEquals("nav-node-schema-appdb-dbo", schemaInAppDb.cellId());
        assertNotEquals(schemaInAppDb.cellId(), schemaInReportDb.cellId());
    }

    @Test
    void sqlServerSystemCatalogsAndSchemasAreHiddenByDefault() {
        assertTrue(NavicatWorkspaceWindow.isSystemCatalog(DbType.SQL_SERVER, "master"));
        assertTrue(NavicatWorkspaceWindow.isSystemCatalog(DbType.SQL_SERVER, "msdb"));
        assertFalse(NavicatWorkspaceWindow.isSystemCatalog(DbType.SQL_SERVER, "appdb"));

        assertTrue(NavicatWorkspaceWindow.isSystemSchema(DbType.SQL_SERVER, "sys"));
        assertTrue(NavicatWorkspaceWindow.isSystemSchema(DbType.SQL_SERVER, "INFORMATION_SCHEMA"));
        assertTrue(NavicatWorkspaceWindow.isSystemSchema(DbType.SQL_SERVER, "guest"));
        assertTrue(NavicatWorkspaceWindow.isSystemSchema(DbType.SQL_SERVER, "db_owner"));
        assertFalse(NavicatWorkspaceWindow.isSystemSchema(DbType.SQL_SERVER, "dbo"));
        assertFalse(NavicatWorkspaceWindow.isSystemSchema(DbType.SQL_SERVER, "biz"));
    }

    @Test
    void redisTruncationHintOnlyAppearsForRedisAtConfiguredLimit() {
        assertTrue(NavicatWorkspaceWindow.isRedisObjectListPossiblyTruncated(DbType.REDIS, 5_000));
        assertTrue(NavicatWorkspaceWindow.isRedisObjectListPossiblyTruncated(DbType.REDIS, 5_100));
        assertFalse(NavicatWorkspaceWindow.isRedisObjectListPossiblyTruncated(DbType.REDIS, 4_999));
        assertFalse(NavicatWorkspaceWindow.isRedisObjectListPossiblyTruncated(DbType.POSTGRESQL, 5_000));
    }
}
