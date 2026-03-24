package cn.dbmcp.ui;

import cn.dbmcp.core.model.ConnectionProfile;
import cn.dbmcp.core.model.TableMaskOverview;
import javafx.scene.control.Tab;

final class TableWorkspaceContext {
    final ConnectionProfile profile;
    final String catalogName;
    final String schemaName;
    final String objectName;
    final String objectType;
    final Tab tab;
    final TableDetailView view;
    TableMaskOverview overview;

    TableWorkspaceContext(ConnectionProfile profile,
                          String catalogName,
                          String schemaName,
                          String objectName,
                          String objectType,
                          Tab tab,
                          TableDetailView view) {
        this.profile = profile;
        this.catalogName = catalogName;
        this.schemaName = schemaName;
        this.objectName = objectName;
        this.objectType = objectType;
        this.tab = tab;
        this.view = view;
    }
}
