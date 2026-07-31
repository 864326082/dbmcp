package cn.dbmcp.ui;

import cn.dbmcp.app.AppContext;
import cn.dbmcp.config.SensitiveColumnSettings;
import cn.dbmcp.core.adapter.RedisAdapter;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.ConnectionProfile;
import cn.dbmcp.core.model.DbType;
import cn.dbmcp.core.model.ExportedMcpConfig;
import cn.dbmcp.core.model.IdeTarget;
import cn.dbmcp.core.model.MaskMode;
import cn.dbmcp.core.model.MaskRule;
import cn.dbmcp.core.model.MaskScopeType;
import cn.dbmcp.core.model.MaskTemplate;
import cn.dbmcp.core.model.QueryLimits;
import cn.dbmcp.core.model.RuleOrigin;
import cn.dbmcp.core.model.SchemaMetadata;
import cn.dbmcp.core.model.SensitiveType;
import cn.dbmcp.core.model.TableMaskColumnState;
import cn.dbmcp.core.model.TableMetadata;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

final class NavicatWorkspaceWindow {
    private static final String OBJECT_TYPE_TABLE = "TABLE";
    private static final String OBJECT_TYPE_VIEW = "VIEW";
    private static final String OBJECT_TYPE_COLLECTION = "COLLECTION";
    private static final String OBJECT_TYPE_STRING = "STRING";
    private static final String OBJECT_TYPE_HASH = "HASH";
    private static final String OBJECT_TYPE_LIST = "LIST";
    private static final String OBJECT_TYPE_SET = "SET";
    private static final String OBJECT_TYPE_ZSET = "ZSET";
    private static final String OBJECT_TYPE_OTHER = "OTHER";
    private static final String AUTO_MASK_REPLACEMENT = "******";
    private static final String LOADING_PLACEHOLDER = "加载中...";
    private static final String LOAD_FAILURE_PLACEHOLDER = "加载失败，点击刷新";

    private final AppContext context;
    private final Stage stage;

    private final BorderPane root = new BorderPane();
    private final TreeView<NavigationEntry> navigationTree = new TreeView<>();
    private final TabPane workspaceTabs = new TabPane();
    private final Tab objectBrowserTab = new Tab("对象");
    private final Label objectPaneTitle = new Label("对象浏览");
    private final Label objectPaneSummary = new Label("双击左侧 Schema 后在这里加载对象列表");
    private final TextField objectSearchField = new TextField();
    private final FlowPane objectCardPane = new FlowPane();
    private final VBox infoContent = new VBox(12);
    private final Label statusLabel = new Label("就绪");

    private final Map<Long, List<String>> catalogCache = new HashMap<>();
    private final Map<String, List<SchemaMetadata>> schemaCache = new HashMap<>();
    private final Map<String, List<TableMetadata>> objectCache = new HashMap<>();
    private final Map<String, Boolean> objectLoadInFlight = new HashMap<>();
    private final Map<String, List<Consumer<Boolean>>> objectLoadCallbacks = new HashMap<>();
    private final Map<String, TableWorkspaceContext> tableWorkspaces = new LinkedHashMap<>();
    private final CheckBox showSystemObjectsCheckBox = new CheckBox("显示系统对象");

    private List<ConnectionProfile> profiles = List.of();
    private ConnectionProfile selectedProfile;
    private NavigationEntry selectedNavigationEntry;
    private String currentCatalogName;
    private String currentSchemaName;
    private String currentObjectTypeFilter;
    private List<TableMetadata> currentObjectItems = List.of();
    private IdeTarget selectedExportTarget = IdeTarget.CODEX;

    NavicatWorkspaceWindow(AppContext context, Stage stage) {
        this.context = Objects.requireNonNull(context, "context");
        this.stage = Objects.requireNonNull(stage, "stage");
        buildUi();
        reloadProfiles();
    }

    Parent getRoot() {
        return root;
    }

    private void buildUi() {
        root.getStyleClass().add("app-root");
        root.setTop(new VBox(buildMenuBar(), buildToolStrip()));
        root.setCenter(buildMainSplitPane());
        root.setBottom(buildStatusBar());
    }

    private MenuBar buildMenuBar() {
        MenuItem newConnection = new MenuItem("新建连接");
        newConnection.setOnAction(event -> openConnectionEditor(null));

        MenuItem editConnection = new MenuItem("编辑当前连接");
        editConnection.setOnAction(event -> {
            if (selectedProfile != null) {
                openConnectionEditor(selectedProfile);
            }
        });

        MenuItem refresh = new MenuItem("刷新");
        refresh.setOnAction(event -> refreshCurrentContext());

        MenuItem exit = new MenuItem("退出");
        exit.setOnAction(event -> stage.close());

        MenuItem sensitiveKeywords = new MenuItem("编辑敏感列关键词");
        sensitiveKeywords.setOnAction(event -> openSensitiveKeywordDialog());

        MenuItem mcpHelp = new MenuItem("MCP 使用说明");
        mcpHelp.setOnAction(event -> showMcpHelp());

        MenuItem mcpQuerySettings = new MenuItem("MCP 查询安全设置");
        mcpQuerySettings.setId("mcp-query-settings-menu-item");
        mcpQuerySettings.setOnAction(event -> openMcpQuerySettingsDialog());

        MenuBar menuBar = new MenuBar(
                new Menu("文件", null, newConnection, editConnection, refresh, exit),
                new Menu("工具", null, sensitiveKeywords, mcpQuerySettings, mcpHelp)
        );
        menuBar.getStyleClass().add("main-menu-bar");
        return menuBar;
    }

    private HBox buildToolStrip() {
        Button newConnectionButton = createToolButton("new-connection-button", "新建连接", event -> openConnectionEditor(null));
        Button editConnectionButton = createToolButton("edit-connection-button", "编辑连接", event -> {
            if (selectedProfile != null) {
                openConnectionEditor(selectedProfile);
            } else {
                showWarning("未选择连接", "请先在左侧导航中选择一个连接。");
            }
        });
        Button refreshButton = createToolButton("refresh-navigation-button", "刷新", event -> refreshCurrentContext());
        Button helpButton = createToolButton("show-mcp-help-button", "MCP 使用说明", event -> showMcpHelp());

        Label title = new Label("dbmcp");
        title.getStyleClass().add("tool-title");
        Label subtitle = new Label("Navicat 式对象浏览 + 脱敏规则配置 + MCP 导出");
        subtitle.getStyleClass().add("tool-subtitle");
        VBox titleBox = new VBox(2, title, subtitle);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox toolStrip = new HBox(10, newConnectionButton, editConnectionButton, refreshButton, helpButton, spacer, titleBox);
        toolStrip.setAlignment(Pos.CENTER_LEFT);
        toolStrip.setPadding(new Insets(10, 14, 10, 14));
        toolStrip.getStyleClass().add("tool-strip");
        return toolStrip;
    }

    private SplitPane buildMainSplitPane() {
        SplitPane splitPane = new SplitPane(buildNavigationPane(), buildWorkspacePane(), buildInfoPane());
        splitPane.setOrientation(Orientation.HORIZONTAL);
        splitPane.setDividerPositions(0.21, 0.78);
        return splitPane;
    }

    private Parent buildNavigationPane() {
        Label title = new Label("我的连接");
        title.getStyleClass().add("pane-title");
        Label subtitle = new Label("连接 / Schema / 对象分类");
        subtitle.getStyleClass().add("pane-subtitle");

        navigationTree.setId("navigation-tree");
        navigationTree.setShowRoot(false);
        navigationTree.setRoot(new TreeItem<>(NavigationEntry.root()));
        navigationTree.setCellFactory(tree -> new TreeCell<>() {
            @Override
            protected void updateItem(NavigationEntry item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    setId(null);
                    return;
                }
                setText(item.kind() == NavigationKind.PLACEHOLDER
                        ? ("LOADING".equals(item.label()) ? "加载中..." : item.label())
                        : item.displayText());
                setId(item.cellId());
            }
        });
        navigationTree.getSelectionModel().selectedItemProperty().addListener((obs, oldItem, newItem) -> handleNavigationSelection(newItem));
        navigationTree.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2) {
                TreeItem<NavigationEntry> item = navigationTree.getSelectionModel().getSelectedItem();
                if (item != null) {
                    handleNavigationDoubleClick(item);
                }
            }
        });
        navigationTree.addEventHandler(TreeItem.<NavigationEntry>branchExpandedEvent(), event -> {
            TreeItem<NavigationEntry> item = event.getTreeItem();
            if (item != null) {
                handleBranchExpanded(item);
            }
        });

        showSystemObjectsCheckBox.setId("show-system-objects-checkbox");
        showSystemObjectsCheckBox.setSelected(context.settings().showSystemObjects());
        showSystemObjectsCheckBox.setOnAction(event -> toggleShowSystemObjects(showSystemObjectsCheckBox.isSelected()));

        VBox pane = new VBox(10, title, subtitle, showSystemObjectsCheckBox, navigationTree);
        pane.getStyleClass().add("navigation-pane");
        VBox.setVgrow(navigationTree, Priority.ALWAYS);
        return pane;
    }

    private Parent buildWorkspacePane() {
        objectPaneTitle.getStyleClass().add("workspace-title");
        objectPaneSummary.getStyleClass().add("workspace-subtitle");

        objectSearchField.setId("object-pane-search-field");
        objectSearchField.setPromptText("搜索当前 Schema 下的对象");
        objectSearchField.textProperty().addListener((obs, oldValue, newValue) -> renderObjectCards());

        Button refreshObjectsButton = new Button("刷新对象");
        refreshObjectsButton.setId("refresh-object-pane-button");
        refreshObjectsButton.setOnAction(event -> refreshObjectPane());

        VBox titleBox = new VBox(4, objectPaneTitle, objectPaneSummary);
        HBox browserHeader = new HBox(12, titleBox, objectSearchField, refreshObjectsButton);
        HBox.setHgrow(titleBox, Priority.ALWAYS);
        HBox.setHgrow(objectSearchField, Priority.SOMETIMES);
        browserHeader.getStyleClass().add("workspace-toolbar");
        browserHeader.setPadding(new Insets(12, 14, 12, 14));

        objectCardPane.setId("object-card-pane");
        objectCardPane.setHgap(12);
        objectCardPane.setVgap(12);
        objectCardPane.setPrefWrapLength(900);
        objectCardPane.getStyleClass().add("object-card-pane");

        ScrollPane scrollPane = new ScrollPane(objectCardPane);
        scrollPane.setFitToWidth(true);
        scrollPane.setFitToHeight(true);

        BorderPane browserRoot = new BorderPane();
        browserRoot.getStyleClass().add("workspace-pane");
        browserRoot.setTop(browserHeader);
        browserRoot.setCenter(scrollPane);

        objectBrowserTab.setClosable(false);
        objectBrowserTab.setContent(browserRoot);

        workspaceTabs.setId("workspace-tabs");
        workspaceTabs.getTabs().add(objectBrowserTab);
        workspaceTabs.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> handleWorkspaceTabSelection(newTab));

        BorderPane pane = new BorderPane(workspaceTabs);
        pane.getStyleClass().add("workspace-pane-shell");
        return pane;
    }

    private Parent buildInfoPane() {
        Label title = new Label("信息窗格");
        title.getStyleClass().add("pane-title");
        Label subtitle = new Label("连接摘要、MCP 配置、列级规则编辑");
        subtitle.getStyleClass().add("pane-subtitle");

        infoContent.getStyleClass().add("info-content");
        ScrollPane scrollPane = new ScrollPane(infoContent);
        scrollPane.setFitToWidth(true);
        scrollPane.setFitToHeight(true);

        VBox pane = new VBox(10, title, subtitle, scrollPane);
        pane.getStyleClass().add("info-pane");
        VBox.setVgrow(scrollPane, Priority.ALWAYS);
        renderEmptyInfo("欢迎使用", "在左侧选择连接后，可以像 Navicat 一样逐步展开 Schema，并在中间打开对象详情。");
        return pane;
    }

    private Parent buildStatusBar() {
        HBox bar = new HBox(statusLabel);
        bar.getStyleClass().add("status-bar");
        bar.setPadding(new Insets(8, 14, 8, 14));
        return bar;
    }

    private void toggleShowSystemObjects(boolean showSystemObjects) {
        try {
            context.updateSettings(context.settings().withShowSystemObjects(showSystemObjects));
            clearNavigationCaches();
            reloadProfiles();
            statusLabel.setText(showSystemObjects ? "已显示系统对象" : "已隐藏系统对象");
        } catch (Exception ex) {
            showSystemObjectsCheckBox.setSelected(!showSystemObjects);
            showError("保存导航设置失败", ex);
        }
    }

    private Button createToolButton(String id, String text, javafx.event.EventHandler<javafx.event.ActionEvent> handler) {
        Button button = new Button(text);
        button.setId(id);
        button.getStyleClass().add("tool-button");
        button.setOnAction(handler);
        return button;
    }

    private void reloadProfiles() {
        try {
            profiles = context.repository().findProfiles();
            TreeItem<NavigationEntry> rootItem = new TreeItem<>(NavigationEntry.root());
            rootItem.setExpanded(true);
            for (ConnectionProfile profile : profiles) {
                rootItem.getChildren().add(buildConnectionTreeItem(profile));
            }
            navigationTree.setRoot(rootItem);
            statusLabel.setText("已加载 " + profiles.size() + " 个连接。");

            ConnectionProfile initial = resolveInitialSelection();
            if (initial != null) {
                TreeItem<NavigationEntry> item = findConnectionTreeItem(initial.id());
                if (item != null) {
                    navigationTree.getSelectionModel().select(item);
                }
            } else {
                selectedProfile = null;
                selectedNavigationEntry = null;
                renderEmptyInfo("暂无连接", "点击顶部“新建连接”，先添加一个数据库连接。");
            }
        } catch (Exception ex) {
            showError("加载连接失败", ex);
        }
    }

    private void handleNavigationSelection(TreeItem<NavigationEntry> item) {
        selectedNavigationEntry = item == null ? null : item.getValue();
        if (selectedNavigationEntry == null) {
            return;
        }
        selectedProfile = selectedNavigationEntry.profileId() == null
                ? selectedProfile
                : findProfileById(selectedNavigationEntry.profileId()).orElse(selectedProfile);

        switch (selectedNavigationEntry.kind()) {
            case CONNECTION -> {
                currentCatalogName = null;
                currentSchemaName = null;
                currentObjectTypeFilter = null;
                currentObjectItems = List.of();
                if (selectedProfile != null) {
                    persistActiveProfile(selectedProfile.id());
                    renderConnectionInfo(selectedProfile);
                }
            }
            case CATALOG -> {
                currentCatalogName = selectedNavigationEntry.catalogName();
                currentSchemaName = null;
                currentObjectTypeFilter = null;
                currentObjectItems = List.of();
                renderCatalogInfo(selectedProfile, currentCatalogName);
            }
            case SCHEMA -> {
                currentCatalogName = selectedNavigationEntry.catalogName();
                currentSchemaName = selectedNavigationEntry.schemaName();
                currentObjectTypeFilter = null;
                renderSchemaInfo(selectedProfile, selectedNavigationEntry.catalogName(), selectedNavigationEntry.schemaName());
            }
            case CATEGORY -> {
                currentCatalogName = selectedNavigationEntry.catalogName();
                currentSchemaName = selectedNavigationEntry.schemaName();
                currentObjectTypeFilter = selectedNavigationEntry.objectType();
                renderCategoryInfo(
                        selectedProfile,
                        selectedNavigationEntry.catalogName(),
                        selectedNavigationEntry.schemaName(),
                        selectedNavigationEntry.objectType()
                );
            }
            case OBJECT -> {
                currentCatalogName = selectedNavigationEntry.catalogName();
                currentSchemaName = selectedNavigationEntry.schemaName();
                currentObjectTypeFilter = selectedNavigationEntry.objectType();
                renderObjectInfo(selectedProfile, findObject(
                        selectedNavigationEntry.profileId(),
                        selectedNavigationEntry.catalogName(),
                        selectedNavigationEntry.schemaName(),
                        selectedNavigationEntry.objectName()
                ).orElse(null));
            }
            case PLACEHOLDER, ROOT -> {
            }
        }
    }

    private void handleNavigationDoubleClick(TreeItem<NavigationEntry> item) {
        NavigationEntry entry = item.getValue();
        if (entry == null) {
            return;
        }
        switch (entry.kind()) {
            case CONNECTION -> {
                ConnectionProfile profile = findProfileById(entry.profileId()).orElse(null);
                if (profile != null) {
                    ensureConnectionChildrenLoaded(profile, item, () -> item.setExpanded(true));
                }
            }
            case CATALOG -> {
                ConnectionProfile profile = findProfileById(entry.profileId()).orElse(null);
                if (profile != null) {
                    ensureSchemasLoaded(profile, entry.catalogName(), item, () -> item.setExpanded(true));
                }
            }
            case SCHEMA -> {
                ConnectionProfile profile = findProfileById(entry.profileId()).orElse(null);
                if (profile != null) {
                    showSchemaObjects(profile, entry.catalogName(), entry.schemaName(), null);
                }
            }
            case CATEGORY -> {
                ConnectionProfile profile = findProfileById(entry.profileId()).orElse(null);
                if (profile != null) {
                    showSchemaObjects(profile, entry.catalogName(), entry.schemaName(), entry.objectType());
                }
            }
            case OBJECT -> {
                ConnectionProfile profile = findProfileById(entry.profileId()).orElse(null);
                TableMetadata metadata = findObject(entry.profileId(), entry.catalogName(), entry.schemaName(), entry.objectName()).orElse(null);
                if (profile != null && metadata != null) {
                    openObjectDetail(profile, metadata);
                }
            }
            case PLACEHOLDER, ROOT -> {
            }
        }
    }

    private void handleBranchExpanded(TreeItem<NavigationEntry> item) {
        NavigationEntry entry = item.getValue();
        if (entry == null) {
            return;
        }
        if (entry.kind() == NavigationKind.CONNECTION) {
            ConnectionProfile profile = findProfileById(entry.profileId()).orElse(null);
            if (profile != null) {
                ensureConnectionChildrenLoaded(profile, item, () -> {
                });
            }
        }
        if (entry.kind() == NavigationKind.CATALOG) {
            ConnectionProfile profile = findProfileById(entry.profileId()).orElse(null);
            if (profile != null) {
                ensureSchemasLoaded(profile, entry.catalogName(), item, () -> {
                });
            }
        }
        if (entry.kind() == NavigationKind.CATEGORY) {
            ConnectionProfile profile = findProfileById(entry.profileId()).orElse(null);
            if (profile != null) {
                ensureSchemaObjectsLoaded(profile, entry.catalogName(), entry.schemaName(), ignored -> {
                });
            }
        }
        if (entry.kind() == NavigationKind.SCHEMA) {
            ConnectionProfile profile = findProfileById(entry.profileId()).orElse(null);
            if (profile != null) {
                ensureSchemaObjectsLoaded(profile, entry.catalogName(), entry.schemaName(), ignored -> {
                });
            }
        }
    }

    private void refreshCurrentContext() {
        Tab selectedTab = workspaceTabs.getSelectionModel().getSelectedItem();
        if (selectedTab != null && selectedTab != objectBrowserTab) {
            TableWorkspaceContext workspace = findWorkspaceByTab(selectedTab);
            if (workspace != null) {
                String selectedColumn = workspace.view.selectedColumn() == null ? null : workspace.view.selectedColumn().column().columnName();
                refreshTableWorkspace(workspace, selectedColumn);
                return;
            }
        }
        if (selectedProfile == null) {
            reloadProfiles();
            return;
        }
        if (currentSchemaName != null) {
            objectCache.remove(objectCacheKey(selectedProfile.id(), currentCatalogName, currentSchemaName));
            showSchemaObjects(selectedProfile, currentCatalogName, currentSchemaName, refreshObjectTypeFilter(selectedNavigationEntry, currentObjectTypeFilter));
            return;
        }
        clearNavigationCaches();
        reloadProfiles();
    }

    private void refreshObjectPane() {
        if (selectedProfile == null || currentSchemaName == null) {
            reloadProfiles();
            return;
        }
        objectCache.remove(objectCacheKey(selectedProfile.id(), currentCatalogName, currentSchemaName));
        showSchemaObjects(selectedProfile, currentCatalogName, currentSchemaName, currentObjectTypeFilter);
    }

    private void openConnectionEditor(ConnectionProfile profile) {
        ConnectionDraft existingDraft = null;
        try {
            if (profile != null) {
                existingDraft = context.repository().loadDraft(profile.id());
            }
        } catch (Exception ex) {
            showError("读取连接配置失败", ex);
            return;
        }

        ConnectionEditorDialog dialog = new ConnectionEditorDialog(stage, existingDraft, profile);
        dialog.bindTestAction(
                context.connectionService()::validateConnectionDraft,
                draft -> testConnectionDraft(dialog, draft),
                (header, message) -> showWarning(dialog.ownerWindow(), header, message)
        );
        dialog.bindSaveAction(
                context.connectionService()::validateConnectionDraft,
                draft -> saveConnectionDraft(dialog, draft),
                (header, message) -> showWarning(dialog.ownerWindow(), header, message)
        );
        dialog.show();
    }

    private void openMcpQuerySettingsDialog() {
        javafx.scene.control.Dialog<ButtonType> dialog = new javafx.scene.control.Dialog<>();
        dialog.initOwner(stage);
        dialog.setTitle("MCP 查询安全设置");
        dialog.setHeaderText("为 AI 只读 SQL 查询设置全局资源上限。每次 MCP 调用仍可请求更小的限制。");

        ButtonType saveButtonType = new ButtonType("保存", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelButtonType = new ButtonType("取消", ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().setAll(saveButtonType, cancelButtonType);
        dialog.getDialogPane().setId("mcp-query-settings-dialog");

        QueryLimits currentLimits = context.settings().mcpQueryLimits();
        TextField maxRowsField = new TextField(String.valueOf(currentLimits.maxRows()));
        maxRowsField.setId("mcp-query-max-rows-field");
        TextField timeoutField = new TextField(String.valueOf(currentLimits.timeoutSeconds()));
        timeoutField.setId("mcp-query-timeout-field");
        TextField maxResultMiBField = new TextField(String.valueOf(Math.max(1L, currentLimits.maxResultBytes() / (1024L * 1024L))));
        maxResultMiBField.setId("mcp-query-max-result-mib-field");

        GridPane form = new GridPane();
        form.setHgap(10);
        form.setVgap(10);
        form.setPadding(new Insets(8));
        form.add(new Label("最大返回行数（1-" + QueryLimits.HARD_MAX_ROWS + "）"), 0, 0);
        form.add(maxRowsField, 1, 0);
        form.add(new Label("单次超时秒数（1-" + QueryLimits.HARD_MAX_TIMEOUT_SECONDS + "）"), 0, 1);
        form.add(timeoutField, 1, 1);
        form.add(new Label("最大结果大小 MiB（1-" + (QueryLimits.HARD_MAX_RESULT_BYTES / (1024L * 1024L)) + "）"), 0, 2);
        form.add(maxResultMiBField, 1, 2);
        form.add(wrapLabel("只读查询仍要求数据库账号具备最小只读权限；应用开关不是数据库权限替代品。"), 0, 3, 2, 1);
        dialog.getDialogPane().setContent(form);

        Button saveButton = (Button) dialog.getDialogPane().lookupButton(saveButtonType);
        saveButton.setId("save-mcp-query-settings-button");
        Button cancelButton = (Button) dialog.getDialogPane().lookupButton(cancelButtonType);
        cancelButton.setId("cancel-mcp-query-settings-button");
        saveButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            try {
                int maxRows = Integer.parseInt(maxRowsField.getText().trim());
                int timeoutSeconds = Integer.parseInt(timeoutField.getText().trim());
                long maxResultMiB = Long.parseLong(maxResultMiBField.getText().trim());
                if (maxRows < 1 || maxRows > QueryLimits.HARD_MAX_ROWS) {
                    throw new IllegalArgumentException("最大返回行数必须在 1 到 " + QueryLimits.HARD_MAX_ROWS + " 之间。");
                }
                if (timeoutSeconds < 1 || timeoutSeconds > QueryLimits.HARD_MAX_TIMEOUT_SECONDS) {
                    throw new IllegalArgumentException("超时秒数必须在 1 到 " + QueryLimits.HARD_MAX_TIMEOUT_SECONDS + " 之间。");
                }
                long hardResultMiB = QueryLimits.HARD_MAX_RESULT_BYTES / (1024L * 1024L);
                if (maxResultMiB < 1 || maxResultMiB > hardResultMiB) {
                    throw new IllegalArgumentException("最大结果大小必须在 1 到 " + hardResultMiB + " MiB 之间。");
                }
                QueryLimits limits = new QueryLimits(maxRows, timeoutSeconds, maxResultMiB * 1024L * 1024L);
                runAsync("正在保存 MCP 查询安全设置...", () -> {
                    context.updateSettings(context.settings().withMcpQueryLimits(limits));
                    return limits;
                }, ignored -> {
                    dialog.close();
                    if (selectedProfile != null) {
                        renderConnectionInfo(selectedProfile);
                    }
                    statusLabel.setText("已更新 MCP 查询安全限制。");
                }, error -> showError(dialog.getOwner(), "保存 MCP 查询安全设置失败", error));
            } catch (Exception ex) {
                showWarning(dialog.getOwner(), "保存失败", ex.getMessage());
            }
        });
        dialog.showAndWait();
    }

    private void openSensitiveKeywordDialog() {
        javafx.scene.control.Dialog<ButtonType> dialog = new javafx.scene.control.Dialog<>();
        dialog.initOwner(stage);
        dialog.setTitle("编辑敏感列关键词");
        dialog.setHeaderText("按类别维护关键词；如果有待归类关键词，请先手工分配到具体类别。");

        ButtonType restoreButtonType = new ButtonType("恢复默认", ButtonBar.ButtonData.LEFT);
        ButtonType saveButtonType = new ButtonType("保存", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelButtonType = new ButtonType("取消", ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().setAll(restoreButtonType, saveButtonType, cancelButtonType);

        EnumMap<SensitiveType, TextArea> keywordAreas = new EnumMap<>(SensitiveType.class);
        EnumMap<SensitiveType, CheckBox> scopeOnlyBoxes = new EnumMap<>(SensitiveType.class);
        EnumMap<SensitiveType, TextArea> scopeRuleAreas = new EnumMap<>(SensitiveType.class);
        VBox content = new VBox(10);
        content.setPadding(new Insets(4));
        for (SensitiveType type : SensitiveType.values()) {
            Label sectionLabel = new Label(sensitiveTypeText(type));
            sectionLabel.getStyleClass().add("info-key");
            TextArea area = new TextArea(context.sensitiveColumnSettings().keywordsText(type));
            area.setPrefRowCount(3);
            area.setId("sensitive-keywords-area-" + type.name().toLowerCase(Locale.ROOT));
            keywordAreas.put(type, area);
            CheckBox scopeOnlyBox = new CheckBox("仅在范围规则命中时自动识别此类");
            scopeOnlyBox.setId("sensitive-scope-only-checkbox-" + type.name().toLowerCase(Locale.ROOT));
            scopeOnlyBox.setSelected(context.sensitiveColumnSettings().isScopedOnly(type));
            scopeOnlyBoxes.put(type, scopeOnlyBox);

            Label scopeRuleLabel = new Label("范围规则（每行一条）");
            scopeRuleLabel.getStyleClass().add("info-key");
            TextArea scopeRuleArea = new TextArea(context.sensitiveColumnSettings().scopeRulesText(type));
            scopeRuleArea.setPrefRowCount(2);
            scopeRuleArea.setPromptText("例如：table=BIZ_*;column=name");
            scopeRuleArea.setId("sensitive-scope-rules-area-" + type.name().toLowerCase(Locale.ROOT));
            scopeRuleAreas.put(type, scopeRuleArea);
            content.getChildren().addAll(sectionLabel, area, scopeOnlyBox, scopeRuleLabel, scopeRuleArea);
        }
        Label uncategorizedLabel = new Label("待归类关键词");
        uncategorizedLabel.getStyleClass().add("info-key");
        TextArea uncategorizedArea = new TextArea(context.sensitiveColumnSettings().uncategorizedKeywordsText());
        uncategorizedArea.setPrefRowCount(4);
        uncategorizedArea.setId("sensitive-keywords-area-uncategorized");
        uncategorizedArea.setPromptText("旧配置里识别不了的关键词会留在这里，分配完后再保存");
        content.getChildren().addAll(uncategorizedLabel, uncategorizedArea);

        ScrollPane scrollPane = new ScrollPane(content);
        scrollPane.setFitToWidth(true);
        scrollPane.setPrefViewportWidth(520);
        scrollPane.setPrefViewportHeight(620);
        dialog.getDialogPane().setContent(scrollPane);

        Button restoreButton = (Button) dialog.getDialogPane().lookupButton(restoreButtonType);
        restoreButton.setId("restore-sensitive-keywords-button");
        restoreButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            SensitiveColumnSettings defaults = SensitiveColumnSettings.defaults();
            for (SensitiveType type : SensitiveType.values()) {
                keywordAreas.get(type).setText(defaults.keywordsText(type));
                scopeOnlyBoxes.get(type).setSelected(defaults.isScopedOnly(type));
                scopeRuleAreas.get(type).setText(defaults.scopeRulesText(type));
            }
            uncategorizedArea.clear();
            event.consume();
        });
        Button saveButton = (Button) dialog.getDialogPane().lookupButton(saveButtonType);
        saveButton.setId("save-sensitive-keywords-button");
        Button cancelButton = (Button) dialog.getDialogPane().lookupButton(cancelButtonType);
        cancelButton.setId("cancel-sensitive-keywords-button");

        saveButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            try {
            Map<SensitiveType, String> groupedText = new EnumMap<>(SensitiveType.class);
            Map<SensitiveType, Boolean> scopedOnlySelection = new EnumMap<>(SensitiveType.class);
            Map<SensitiveType, String> scopeRulesText = new EnumMap<>(SensitiveType.class);
            for (SensitiveType type : SensitiveType.values()) {
                groupedText.put(type, keywordAreas.get(type).getText());
                scopedOnlySelection.put(type, scopeOnlyBoxes.get(type).isSelected());
                scopeRulesText.put(type, scopeRuleAreas.get(type).getText());
            }
            SensitiveColumnSettings settings = SensitiveColumnSettings.fromGroupedText(
                    groupedText,
                    uncategorizedArea.getText(),
                    scopedOnlySelection,
                    scopeRulesText
            );
            settings.validateForSave();
            runAsync("正在保存敏感列关键词...", () -> {
                context.updateSensitiveColumnSettings(settings);
                return settings;
            }, ignored -> {
                refreshOpenTableWorkspaces(null);
                if (selectedProfile != null && selectedNavigationEntry != null && selectedNavigationEntry.kind() == NavigationKind.CONNECTION) {
                    renderConnectionInfo(selectedProfile);
                }
                dialog.close();
                statusLabel.setText("已更新全局敏感列关键词。");
            });
        } catch (Exception ex) {
            showWarning("保存失败", ex.getMessage());
        }
        });
        dialog.showAndWait();
    }

    private void showMcpHelp() {
        showInfo("MCP 使用说明", """
                1. 先在左侧选择一个连接，在右侧 “MCP 查询授权” 和 “MCP 写入授权” 中分别管理只读查询与变更权限。
                2. 只读查询使用 validate_query_sql -> execute_query_sql；仅允许 SELECT / WITH，结果会受行数、超时、大小和脱敏限制。
                3. 在右侧 “MCP 导出” 区域选择目标 IDE，生成并复制导出配置；导出配置本身不会授予查询或写入权限。
                4. 涉及变更 SQL 时，先调用 validate_change_sql，向用户解释风险；DDL 只有在用户明确确认后，才能以 confirmed=true 调用 execute_change_sql。

                这个产品不做常驻后台 daemon 管理，MCP server 由 IDE 按需启动，查询和写入权限默认关闭。""");
    }

    private void renderObjectCards() {
        objectCardPane.getChildren().clear();
        if (selectedProfile == null || currentSchemaName == null) {
            addObjectPlaceholder("双击左侧 Schema 后，在这里展示对象。");
            return;
        }

        String search = objectSearchField.getText() == null ? "" : objectSearchField.getText().trim().toLowerCase(Locale.ROOT);
        List<TableMetadata> filtered = currentObjectItems.stream()
                .filter(this::matchesCurrentObjectTypeFilter)
                .filter(object -> search.isBlank()
                        || object.tableName().toLowerCase(Locale.ROOT).contains(search)
                        || (object.remarks() != null && object.remarks().toLowerCase(Locale.ROOT).contains(search)))
                .sorted(Comparator.comparing(TableMetadata::tableName, String.CASE_INSENSITIVE_ORDER))
                .toList();

        if (filtered.isEmpty()) {
            addObjectPlaceholder("当前过滤条件下没有对象。");
        } else {
            for (TableMetadata object : filtered) {
                objectCardPane.getChildren().add(buildObjectCard(object));
            }
        }

        objectPaneSummary.setText(buildObjectPaneSummaryText(
                selectedProfile.dbType(),
                currentCatalogName,
                currentSchemaName,
                currentObjectTypeFilter,
                filtered.size(),
                currentObjectItems.size()
        ));
    }

    private void handleWorkspaceTabSelection(Tab tab) {
        if (tab == null) {
            return;
        }
        if (tab == objectBrowserTab) {
            TreeItem<NavigationEntry> selectedItem = navigationTree.getSelectionModel().getSelectedItem();
            if (selectedItem != null) {
                handleNavigationSelection(selectedItem);
            }
            return;
        }
        TableWorkspaceContext workspace = findWorkspaceByTab(tab);
        if (workspace != null) {
            TableMaskColumnState selectedColumn = workspace.view.selectedColumn();
            if (selectedColumn != null) {
                renderColumnInfo(workspace, selectedColumn);
            }
        }
    }

    private void renderConnectionInfo(ConnectionProfile profile) {
        infoContent.getChildren().clear();

        Label title = new Label(profile.name());
        title.getStyleClass().add("info-section-title");
        Label subtitle = new Label(profile.dbType().displayName() + " · " + profile.host() + ":" + profile.port());
        subtitle.getStyleClass().add("workspace-subtitle");

        Button editButton = new Button("编辑连接");
        editButton.setOnAction(event -> openConnectionEditor(profile));
        Button testButton = new Button("测试连接");
        testButton.setOnAction(event -> testConnection(profile));
        Button deleteButton = new Button("删除连接");
        deleteButton.setOnAction(event -> deleteConnection(profile));

        boolean autoSensitiveMaskEnabled = false;
        boolean profileMcpWriteEnabled = false;
        boolean profileMcpQueryEnabled = false;
        try {
            autoSensitiveMaskEnabled = context.repository().loadAutoSensitiveMaskEnabled(profile.id());
            profileMcpWriteEnabled = context.repository().loadMcpWriteEnabled(profile.id());
            profileMcpQueryEnabled = context.repository().loadMcpQueryEnabled(profile.id());
        } catch (Exception ex) {
            showError("读取连接设置失败", ex);
        }

        VBox summarySection = new VBox(8,
                title,
                subtitle,
                new HBox(8, editButton, testButton, deleteButton),
                keyValueRow("Schema", blank(profile.schemaName())),
                keyValueRow("数据库 / 服务名", blank(profile.databaseName())),
                keyValueRow("用户名", blank(profile.username())),
                keyValueRow("附加参数", blank(profile.extraOptions()))
        );

        CheckBox autoMaskBox = new CheckBox("自动识别敏感列并脱敏");
        autoMaskBox.setId("auto-sensitive-mask-checkbox");
        autoMaskBox.setSelected(autoSensitiveMaskEnabled);
        autoMaskBox.setOnAction(event -> updateAutoSensitiveMask(profile, autoMaskBox.isSelected()));

        Button editKeywordsButton = new Button("编辑敏感列关键词");
        editKeywordsButton.setId("edit-sensitive-keywords-button");
        editKeywordsButton.setOnAction(event -> openSensitiveKeywordDialog());
        Label autoMaskHint = wrapLabel("按列名关键词识别敏感词；名称类默认仅在范围规则命中时自动识别；手工规则优先。");

        VBox autoMaskSection = new VBox(8,
                sectionTitle("敏感列快速配置"),
                autoMaskBox,
                editKeywordsButton,
                wrapLabel("按列名识别中英文敏感词；手工规则优先；默认替换为 ******。")
        );

        autoMaskSection.getChildren().set(autoMaskSection.getChildren().size() - 1, autoMaskHint);

        boolean globalMcpWriteEnabled = context.settings().mcpWriteEnabled();
        boolean globalMcpQueryEnabled = context.settings().mcpQueryEnabled();
        boolean relationalProfile = profile.dbType().isRelational();
        QueryLimits queryLimits = context.settings().mcpQueryLimits();

        CheckBox globalMcpQueryBox = new CheckBox("允许 MCP 查询（全局）");
        globalMcpQueryBox.setId("global-mcp-query-checkbox");
        globalMcpQueryBox.setSelected(globalMcpQueryEnabled);
        globalMcpQueryBox.setOnAction(event -> updateGlobalMcpQueryEnabled(globalMcpQueryBox.isSelected()));

        CheckBox profileMcpQueryBox = new CheckBox("允许当前连接被 MCP 查询");
        profileMcpQueryBox.setId("profile-mcp-query-checkbox");
        profileMcpQueryBox.setSelected(profileMcpQueryEnabled);
        profileMcpQueryBox.setDisable(!relationalProfile);
        profileMcpQueryBox.setOnAction(event -> updateProfileMcpQueryEnabled(profile, profileMcpQueryBox.isSelected()));

        VBox mcpQuerySection = new VBox(8,
                sectionTitle("MCP 查询授权"),
                globalMcpQueryBox,
                profileMcpQueryBox,
                wrapLabel(buildMcpQueryStatusText(profile.dbType(), globalMcpQueryEnabled, profileMcpQueryEnabled, queryLimits)),
                wrapLabel("默认关闭。只允许单条 SELECT / WITH；结果会按最大行数、超时、大小和现有脱敏规则处理。可在“工具 -> MCP 查询安全设置”中调整全局限制。")
        );
        mcpQuerySection.getStyleClass().add("info-compact-section");
        if (!relationalProfile) {
            mcpQuerySection.getChildren().add(wrapLabel("当前连接是 " + profile.dbType().displayName() + "，一期 MCP 查询仍保持不可用。"));
        }

        CheckBox globalMcpWriteBox = new CheckBox("允许 MCP 写入（全局）");
        globalMcpWriteBox.setId("global-mcp-write-checkbox");
        globalMcpWriteBox.setSelected(globalMcpWriteEnabled);
        globalMcpWriteBox.setOnAction(event -> updateGlobalMcpWriteEnabled(globalMcpWriteBox.isSelected()));

        CheckBox profileMcpWriteBox = new CheckBox("允许当前连接被 MCP 写入");
        profileMcpWriteBox.setId("profile-mcp-write-checkbox");
        profileMcpWriteBox.setSelected(profileMcpWriteEnabled);
        profileMcpWriteBox.setDisable(!relationalProfile);
        profileMcpWriteBox.setOnAction(event -> updateProfileMcpWriteEnabled(profile, profileMcpWriteBox.isSelected()));

        VBox mcpWriteSection = new VBox(8,
                sectionTitle("MCP 写入授权"),
                globalMcpWriteBox,
                profileMcpWriteBox,
                wrapLabel(buildMcpWriteStatusText(profile.dbType(), globalMcpWriteEnabled, profileMcpWriteEnabled)),
                wrapLabel("默认关闭。导出的 MCP 配置本身不授予写权限。DDL 必须先调用 validate_change_sql，向用户说明后，再以 confirmed=true 调用 execute_change_sql。")
        );
        mcpWriteSection.getStyleClass().add("info-compact-section");
        if (!relationalProfile) {
            mcpWriteSection.getChildren().add(wrapLabel("当前连接是 " + profile.dbType().displayName() + "，一期 MCP 写入仍保持只读。"));
        }

        ComboBox<IdeTarget> exportTargetBox = new ComboBox<>();
        exportTargetBox.setId("export-target-box");
        exportTargetBox.getItems().setAll(IdeTarget.values());
        exportTargetBox.setValue(selectedExportTarget);

        Label exportFileLabel = new Label("-");
        exportFileLabel.setId("export-file-label");
        updateExportSummary(profile, exportTargetBox, exportFileLabel);

        Button generateButton = new Button("生成导出预览");
        generateButton.setId("generate-export-preview-button");
        generateButton.setOnAction(event -> {
            selectedExportTarget = exportTargetBox.getValue() == null ? IdeTarget.CODEX : exportTargetBox.getValue();
            updateExportSummary(profile, exportTargetBox, exportFileLabel);
            openExportPreviewDialog(profile, selectedExportTarget);
        });

        Button copyButton = new Button("复制");
        copyButton.setId("copy-export-preview-button");
        copyButton.setOnAction(event -> {
            selectedExportTarget = exportTargetBox.getValue() == null ? IdeTarget.CODEX : exportTargetBox.getValue();
            copyExportPreview(profile, selectedExportTarget);
        });

        exportTargetBox.setOnAction(event -> {
            selectedExportTarget = exportTargetBox.getValue() == null ? IdeTarget.CODEX : exportTargetBox.getValue();
            updateExportSummary(profile, exportTargetBox, exportFileLabel);
        });

        VBox exportSection = new VBox(8,
                sectionTitle("MCP 导出"),
                keyValueRow("导出目标", exportTargetBox),
                keyValueRow("建议文件名", exportFileLabel),
                new HBox(8, generateButton, copyButton),
                wrapLabel("右侧只保留摘要。点击“生成导出预览”会在单独窗口中显示完整 JSON；复制会直接按当前目标生成最新配置。导出配置只负责拉起 MCP，不会绕过桌面端写入开关。")
        );
        exportSection.getStyleClass().add("info-compact-section");

        VBox launchSection = new VBox(8,
                sectionTitle("本地启动提示"),
                wrapLabel("已安装版本会优先使用安装目录下的 dbmcp-mcp.exe；开发态如未构建安装包，则回退到 target\\\\dbmcp-mcp.cmd 或 Maven exec 路径。")
        );
        launchSection.getStyleClass().add("info-compact-section");
        String connectionModeHint = connectionModeHint(profile);
        if (connectionModeHint != null) {
            summarySection.getChildren().add(wrapLabel(connectionModeHint));
        }

        infoContent.getChildren().addAll(
                summarySection,
                new Separator(),
                autoMaskSection,
                new Separator(),
                mcpQuerySection,
                new Separator(),
                mcpWriteSection,
                new Separator(),
                exportSection,
                new Separator(),
                launchSection
        );
    }

    private void renderCatalogInfo(ConnectionProfile profile, String catalogName) {
        if (profile == null) {
            renderEmptyInfo("未选择连接", "请先在左侧选择一个连接。");
            return;
        }
        Button openButton = new Button("展开数据库");
        openButton.setOnAction(event -> {
            TreeItem<NavigationEntry> catalogItem = findTreeItem(entry ->
                    entry.kind() == NavigationKind.CATALOG
                            && Objects.equals(entry.profileId(), profile.id())
                            && Objects.equals(entry.catalogName(), catalogName));
            if (catalogItem != null) {
                catalogItem.setExpanded(true);
            }
        });
        infoContent.getChildren().setAll(
                sectionTitle("数据库"),
                keyValueRow("连接", profile.name()),
                keyValueRow("数据库", blank(catalogName)),
                wrapLabel("展开后可继续查看该数据库下的 Schema 与对象。"),
                openButton
        );
    }

    private void renderSchemaInfo(ConnectionProfile profile, String catalogName, String schemaName) {
        if (profile == null) {
            renderEmptyInfo("未选择连接", "请先在左侧选择一个连接。");
            return;
        }
        Button openButton = new Button("打开对象列表");
        openButton.setOnAction(event -> showSchemaObjects(profile, catalogName, schemaName, null));
        infoContent.getChildren().setAll(
                sectionTitle("Schema"),
                keyValueRow("连接", profile.name()),
                keyValueRow("Schema", schemaName),
                keyValueRow("\u6570\u636e\u5e93", blank(catalogName)),
                wrapLabel("双击左侧 Schema 后，中间对象窗格会自动加载该 Schema 下的表和视图。"),
                openButton
        );
    }

    private void renderCategoryInfo(ConnectionProfile profile, String catalogName, String schemaName, String objectType) {
        if (profile == null) {
            renderEmptyInfo("未选择连接", "请先在左侧选择一个连接。");
            return;
        }
        Button openButton = new Button("查看 " + objectTypeLabel(objectType));
        openButton.setText("查看 " + objectTypeLabel(profile.dbType(), objectType));
        openButton.setOnAction(event -> showSchemaObjects(profile, catalogName, schemaName, objectType));
        infoContent.getChildren().setAll(
                sectionTitle("对象分类"),
                keyValueRow("连接", profile.name()),
                keyValueRow("Schema", schemaName),
                keyValueRow("分类", objectTypeLabel(profile.dbType(), objectType)),
                openButton
        );
    }

    private void renderObjectInfo(ConnectionProfile profile, TableMetadata object) {
        if (profile == null || object == null) {
            renderEmptyInfo("未选择对象", "请在左侧树或中间对象窗格中选择对象。");
            return;
        }
        String catalogName = resolvedCatalogName();
        String schemaName = resolvedSchemaName(object);
        Button openButton = new Button("打开对象详情");
        openButton.setOnAction(event -> openObjectDetail(profile, object));
        infoContent.getChildren().setAll(
                sectionTitle("对象摘要"),
                keyValueRow("连接", profile.name()),
                keyValueRow("Schema", schemaName),
                keyValueRow("对象名", object.tableName()),
                keyValueRow("对象类型", objectTypeLabel(profile.dbType(), normalizeObjectType(profile.dbType(), object.tableType()))),
                keyValueRow("备注", blank(object.remarks())),
                wrapLabel("双击对象后，会打开以“列与规则”为主的详情标签页。"),
                openButton
        );
    }

    private void openObjectDetail(ConnectionProfile profile, TableMetadata metadata) {
        String catalogName = resolvedCatalogName();
        String schemaName = resolvedSchemaName(metadata);
        String key = tableWorkspaceKey(profile.id(), catalogName, schemaName, metadata.tableName());
        TableWorkspaceContext existing = tableWorkspaces.get(key);
        if (existing != null) {
            workspaceTabs.getSelectionModel().select(existing.tab);
            if (existing.view.selectedColumn() != null) {
                renderColumnInfo(existing, existing.view.selectedColumn());
            }
            return;
        }

        AtomicReference<TableWorkspaceContext> reference = new AtomicReference<>();
        TableDetailView view = new TableDetailView(
                profile.dbType(),
                state -> {
                    TableWorkspaceContext workspace = reference.get();
                    if (workspace != null) {
                        renderColumnInfo(workspace, state);
                    }
                },
                () -> {
                    TableWorkspaceContext workspace = reference.get();
                    if (workspace != null) {
                        String columnName = workspace.view.selectedColumn() == null ? null : workspace.view.selectedColumn().column().columnName();
                        refreshTableWorkspace(workspace, columnName);
                    }
                }
        );

        Tab tab = new Tab(metadata.tableName());
        tab.setClosable(true);
        tab.setContent(view.getRoot());

        TableWorkspaceContext workspace = new TableWorkspaceContext(
                profile,
                catalogName,
                schemaName,
                metadata.tableName(),
                normalizeObjectType(profile.dbType(), metadata.tableType()),
                tab,
                view
        );
        reference.set(workspace);
        tableWorkspaces.put(key, workspace);
        workspaceTabs.getTabs().add(tab);
        workspaceTabs.getSelectionModel().select(tab);
        tab.setOnClosed(event -> tableWorkspaces.remove(key));

        refreshTableWorkspace(workspace, null);
    }

    private void renderColumnInfo(TableWorkspaceContext workspace, TableMaskColumnState state) {
        Label title = new Label(state.column().columnName());
        title.getStyleClass().add("info-section-title");

        Label originValue = new Label(ruleOriginText(state.ruleOrigin()));
        originValue.setId("column-rule-origin-label");
        Label keywordValue = new Label(blank(state.matchedKeyword()));
        keywordValue.setId("column-rule-keyword-label");
        Label scopeValue = wrapLabel(blank(state.matchedScopeRule()));
        scopeValue.setId("column-rule-scope-label");
        Label sensitiveTypeValue = new Label(state.sensitiveType() == null ? "" : sensitiveTypeText(state.sensitiveType()));
        sensitiveTypeValue.setId("column-rule-sensitive-type-label");
        Label templateValue = new Label(state.maskTemplate() == null ? "" : maskTemplateText(state.maskTemplate()));
        templateValue.setId("column-rule-template-label");
        Label sampleValue = wrapLabel(state.sampleMaskedValue() == null ? "" : String.valueOf(state.sampleMaskedValue()));
        sampleValue.setId("column-rule-sample-label");

        MaskRule editableRule = editableRule(workspace, state);

        CheckBox visibleBox = new CheckBox("在预览中可见");
        visibleBox.setId("column-rule-visible-checkbox");
        visibleBox.setSelected(editableRule.visible());

        ComboBox<MaskMode> modeBox = new ComboBox<>();
        modeBox.setId("column-rule-mode-box");
        modeBox.getItems().setAll(MaskMode.values());
        modeBox.setValue(editableRule.maskMode());

        ComboBox<MaskTemplate> templateBox = new ComboBox<>();
        templateBox.setId("column-rule-template-box");
        templateBox.getItems().setAll(MaskTemplate.values());
        templateBox.setValue(editableRule.maskTemplate());

        TextField replacementField = new TextField(blank(editableRule.replacement()));
        replacementField.setId("column-rule-replacement-field");
        replacementField.setPromptText("MASK_FIXED 时填写替换值");
        replacementField.setPromptText("MASK_FIXED 时填写替换值");

        TextArea notesArea = new TextArea(blank(editableRule.notes()));
        notesArea.setId("column-rule-notes-area");
        notesArea.setPrefRowCount(4);

        modeBox.setOnAction(event -> syncRuleEditorFields(modeBox, visibleBox, replacementField, templateBox));
        syncRuleEditorFields(modeBox, visibleBox, replacementField, templateBox);

        Button saveButton = new Button("保存规则");
        saveButton.setId("column-rule-save-button");
        saveButton.setOnAction(event -> saveColumnRule(
                workspace,
                state,
                modeBox.getValue(),
                visibleBox.isSelected(),
                templateBox.getValue(),
                replacementField.getText(),
                notesArea.getText(),
                state.manualRule() == null ? null : state.manualRule().id()
        ));

        Button deleteButton = new Button("删除手工规则");
        deleteButton.setId("column-rule-delete-button");
        deleteButton.setDisable(state.manualRule() == null);
        deleteButton.setOnAction(event -> deleteColumnRule(workspace, state));

        Button solidifyButton = new Button("固化为手工规则");
        solidifyButton.setId("solidify-auto-rule-button");
        boolean showSolidify = state.ruleOrigin() == RuleOrigin.AUTO && state.manualRule() == null;
        solidifyButton.setVisible(showSolidify);
        solidifyButton.setManaged(showSolidify);
        solidifyButton.setOnAction(event -> solidifyAutoRule(workspace, state, notesArea.getText()));

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.add(new Label("数据类型"), 0, 0);
        grid.add(new Label(blank(state.column().dataType())), 1, 0);
        grid.add(new Label("可空"), 0, 1);
        grid.add(new Label(state.column().nullable() ? "是" : "否"), 1, 1);
        grid.add(new Label("备注"), 0, 2);
        grid.add(wrapLabel(blank(state.column().remarks())), 1, 2);
        grid.add(new Label("规则来源"), 0, 3);
        grid.add(originValue, 1, 3);
        grid.add(new Label("命中关键词"), 0, 4);
        grid.add(keywordValue, 1, 4);
        grid.add(new Label("样例结果"), 0, 5);
        grid.add(sampleValue, 1, 5);
        grid.add(new Label("是否可见"), 0, 6);
        grid.add(visibleBox, 1, 6);
        grid.add(new Label("脱敏方式"), 0, 7);
        grid.add(modeBox, 1, 7);
        grid.add(new Label("替换值"), 0, 8);
        grid.add(replacementField, 1, 8);
        grid.add(new Label("备注"), 0, 9);
        grid.add(notesArea, 1, 9);
        GridPane.setHgrow(replacementField, Priority.ALWAYS);
        GridPane.setHgrow(notesArea, Priority.ALWAYS);

        grid.add(new Label("敏感类型"), 0, 10);
        grid.add(sensitiveTypeValue, 1, 10);
        grid.add(new Label("脱敏模板"), 0, 11);
        grid.add(templateValue, 1, 11);
        grid.add(new Label("模板选择"), 0, 12);
        grid.add(templateBox, 1, 12);
        GridPane.setHgrow(templateBox, Priority.ALWAYS);
        grid.add(new Label("命中范围"), 0, 13);
        grid.add(scopeValue, 1, 13);

        infoContent.getChildren().setAll(
                title,
                wrapLabel(schemaLocationText(workspace.catalogName, workspace.schemaName) + " / " + workspace.objectName),
                grid,
                new HBox(8, saveButton, deleteButton, solidifyButton)
        );
    }

    private MaskRule editableRule(TableWorkspaceContext workspace, TableMaskColumnState state) {
        if (state.manualRule() != null) {
            return state.manualRule();
        }
        if (state.effectiveRule() != null) {
            return new MaskRule(
                    null,
                    workspace.profile.id(),
                    MaskScopeType.COLUMN,
                    effectiveDatabaseName(workspace.catalogName, workspace.profile.databaseName()),
                    workspace.schemaName,
                    workspace.objectName,
                    state.column().columnName(),
                    state.effectiveRule().visible(),
                    state.effectiveRule().maskMode(),
                    state.effectiveRule().replacement(),
                    state.effectiveRule().maskTemplate(),
                    state.ruleOrigin() == RuleOrigin.AUTO ? "自动匹配：" + blank(state.matchedKeyword()) : ""
            );
        }
        return new MaskRule(
                null,
                workspace.profile.id(),
                MaskScopeType.COLUMN,
                    effectiveDatabaseName(workspace.catalogName, workspace.profile.databaseName()),
                workspace.schemaName,
                workspace.objectName,
                state.column().columnName(),
                true,
                MaskMode.ALLOW,
                null,
                null,
                ""
        );
    }

    private void syncRuleEditorFields(ComboBox<MaskMode> modeBox,
                                      CheckBox visibleBox,
                                      TextField replacementField,
                                      ComboBox<MaskTemplate> templateBox) {
        MaskMode mode = modeBox.getValue() == null ? MaskMode.DENY : modeBox.getValue();
        boolean needsReplacement = mode == MaskMode.MASK_FIXED;
        boolean needsTemplate = mode == MaskMode.MASK_TEMPLATE;
        replacementField.setDisable(!needsReplacement);
        templateBox.setDisable(!needsTemplate);
        templateBox.setVisible(needsTemplate);
        templateBox.setManaged(needsTemplate);
        if (!needsReplacement) {
            replacementField.clear();
        }
        if (!needsTemplate) {
            templateBox.setValue(null);
        }
        visibleBox.setSelected(mode != MaskMode.DENY);
    }

    private void saveColumnRule(TableWorkspaceContext workspace,
                                TableMaskColumnState state,
                                MaskMode maskMode,
                                boolean visible,
                                MaskTemplate maskTemplate,
                                String replacement,
                                String notes,
                                Long ruleId) {
        if (maskMode == null) {
            showWarning("缺少脱敏方式", "请先选择一个脱敏方式。");
            return;
        }
        String trimmedReplacement = trimToNull(replacement);
        if (maskMode == MaskMode.MASK_FIXED && trimmedReplacement == null) {
            trimmedReplacement = AUTO_MASK_REPLACEMENT;
        }
        if (maskMode == MaskMode.MASK_TEMPLATE && maskTemplate == null) {
            showWarning("缺少脱敏模板", "请选择一个部分脱敏模板。");
            return;
        }
        if (maskMode != MaskMode.MASK_FIXED) {
            trimmedReplacement = null;
        }
        if (maskMode != MaskMode.MASK_TEMPLATE) {
            maskTemplate = null;
        }

        MaskRule rule = new MaskRule(
                ruleId,
                workspace.profile.id(),
                MaskScopeType.COLUMN,
                effectiveDatabaseName(workspace.catalogName, workspace.profile.databaseName()),
                workspace.schemaName,
                workspace.objectName,
                state.column().columnName(),
                maskMode == MaskMode.DENY ? false : visible,
                maskMode,
                trimmedReplacement,
                maskTemplate,
                trimToNull(notes)
        );

        runAsync("正在保存列规则...", () -> {
            context.repository().saveRule(rule);
            return state.column().columnName();
        }, selectedColumn -> {
            refreshTableWorkspace(workspace, selectedColumn);
            statusLabel.setText("已保存列规则：" + selectedColumn);
        });
    }

    private void deleteColumnRule(TableWorkspaceContext workspace, TableMaskColumnState state) {
        if (state.manualRule() == null || state.manualRule().id() == null) {
            return;
        }
        runAsync("正在删除手工规则...", () -> {
            context.repository().deleteRule(state.manualRule().id());
            return state.column().columnName();
        }, selectedColumn -> {
            refreshTableWorkspace(workspace, selectedColumn);
            statusLabel.setText("已删除手工规则：" + selectedColumn);
        });
    }

    private void solidifyAutoRule(TableWorkspaceContext workspace, TableMaskColumnState state, String notes) {
        if (state.effectiveRule() == null) {
            return;
        }
        MaskRule rule = new MaskRule(
                null,
                workspace.profile.id(),
                MaskScopeType.COLUMN,
                effectiveDatabaseName(workspace.catalogName, workspace.profile.databaseName()),
                workspace.schemaName,
                workspace.objectName,
                state.column().columnName(),
                state.effectiveRule().visible(),
                state.effectiveRule().maskMode(),
                state.effectiveRule().replacement(),
                state.effectiveRule().maskTemplate(),
                trimToNull(notes) == null ? "固化自动匹配：" + blank(state.matchedKeyword()) : trimToNull(notes)
        );
        runAsync("正在固化自动规则...", () -> {
            context.repository().saveRule(rule);
            return state.column().columnName();
        }, selectedColumn -> {
            refreshTableWorkspace(workspace, selectedColumn);
            statusLabel.setText("已固化自动规则：" + selectedColumn);
        });
    }

    private void refreshTableWorkspace(TableWorkspaceContext workspace, String preferredColumnName) {
        runAsync("正在刷新表详情...", () -> {
            ConnectionDraft draft = context.repository().loadDraft(workspace.profile.id());
            boolean autoEnabled = context.repository().loadAutoSensitiveMaskEnabled(workspace.profile.id());
            return context.metadataService().loadTableMaskOverview(
                    draft,
                    workspace.catalogName,
                    workspace.schemaName,
                    workspace.objectName,
                    context.settings().previewLimit(),
                    context.sensitiveColumnSettings(),
                    autoEnabled
            );
        }, overview -> {
            workspace.overview = overview;
            workspace.view.setOverview(overview);
            if (preferredColumnName != null) {
                workspace.view.selectColumn(preferredColumnName);
            }
            if (workspaceTabs.getSelectionModel().getSelectedItem() == workspace.tab && workspace.view.selectedColumn() != null) {
                renderColumnInfo(workspace, workspace.view.selectedColumn());
            }
            statusLabel.setText("已刷新对象：" + workspace.objectName);
        });
    }

    private void testConnection(ConnectionProfile profile) {
        runAsync("正在测试连接...", () -> context.connectionService().testSavedConnection(profile.id()), result -> {
            if (result.success()) {
                showInfo("连接测试成功", result.message());
            } else {
                showWarning("连接测试失败", result.message());
            }
        });
    }

    private void deleteConnection(ConnectionProfile profile) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.initOwner(stage);
        alert.setTitle("删除连接");
        alert.setHeaderText("确认删除连接 “" + profile.name() + "”？");
        alert.setContentText("该连接下的手工规则也会一并删除。");
        Optional<ButtonType> choice = alert.showAndWait();
        if (choice.isEmpty() || choice.get() != ButtonType.OK) {
            return;
        }

        runAsync("正在删除连接...", () -> {
            context.repository().deleteConnection(profile.id());
            return profile.id();
        }, deletedId -> {
            closeProfileTabs(deletedId);
            catalogCache.remove(deletedId);
            schemaCache.keySet().removeIf(key -> key.startsWith(deletedId + "|"));
            objectCache.keySet().removeIf(key -> key.startsWith(deletedId + "|"));
            if (Objects.equals(context.settings().activeProfileId(), deletedId)) {
                persistActiveProfile(null);
            }
            reloadProfiles();
            statusLabel.setText("已删除连接。");
        });
    }

    private void testConnectionDraft(ConnectionEditorDialog dialog, ConnectionDraft draft) {
        dialog.setBusy(true);
        runAsync("正在测试新连接...", () -> context.connectionService().testConnection(draft), result -> {
            dialog.setBusy(false);
            if (result.success()) {
                showInfo(dialog.ownerWindow(), "连接测试成功", result.message());
            } else {
                showWarning(dialog.ownerWindow(), "连接测试失败", result.message());
            }
        }, error -> {
            dialog.setBusy(false);
            showError(dialog.ownerWindow(), "连接测试失败", error);
        });
    }

    private void saveConnectionDraft(ConnectionEditorDialog dialog, ConnectionDraft draft) {
        dialog.setBusy(true);
        runAsync("正在保存连接...", () -> context.repository().saveConnection(draft), savedId -> {
            dialog.setBusy(false);
            persistActiveProfile(savedId);
            reloadProfiles();
            TreeItem<NavigationEntry> item = findConnectionTreeItem(savedId);
            if (item != null) {
                navigationTree.getSelectionModel().select(item);
            }
            statusLabel.setText("已保存连接。");
            dialog.close();
        }, error -> {
            dialog.setBusy(false);
            showError(dialog.ownerWindow(), "保存连接失败", error);
        });
    }

    private void updateAutoSensitiveMask(ConnectionProfile profile, boolean enabled) {
        runAsync("正在更新自动敏感列开关...", () -> {
            context.repository().saveAutoSensitiveMaskEnabled(profile.id(), enabled);
            return enabled;
        }, ignored -> {
            refreshOpenTableWorkspaces(profile.id());
            renderConnectionInfo(profile);
            statusLabel.setText("已更新自动敏感列设置。");
        });
    }

    private void updateGlobalMcpWriteEnabled(boolean enabled) {
        runAsync("正在更新 MCP 全局写入开关...", () -> {
            context.updateSettings(context.settings().withMcpWriteEnabled(enabled));
            return enabled;
        }, ignored -> {
            if (selectedProfile != null) {
                renderConnectionInfo(selectedProfile);
            }
            statusLabel.setText(enabled ? "已开启 MCP 全局写入。" : "已关闭 MCP 全局写入。");
        }, error -> {
            if (selectedProfile != null) {
                renderConnectionInfo(selectedProfile);
            }
            showError("更新 MCP 全局写入开关失败", error);
        });
    }

    private void updateGlobalMcpQueryEnabled(boolean enabled) {
        runAsync("正在更新 MCP 全局查询开关...", () -> {
            context.updateSettings(context.settings().withMcpQueryEnabled(enabled));
            return enabled;
        }, ignored -> {
            if (selectedProfile != null) {
                renderConnectionInfo(selectedProfile);
            }
            statusLabel.setText(enabled ? "已开启 MCP 全局查询。" : "已关闭 MCP 全局查询。");
        }, error -> {
            if (selectedProfile != null) {
                renderConnectionInfo(selectedProfile);
            }
            showError("更新 MCP 全局查询开关失败", error);
        });
    }

    private void updateProfileMcpWriteEnabled(ConnectionProfile profile, boolean enabled) {
        runAsync("正在更新当前连接的 MCP 写入开关...", () -> {
            context.repository().saveMcpWriteEnabled(profile.id(), enabled);
            return enabled;
        }, ignored -> {
            renderConnectionInfo(profile);
            statusLabel.setText(enabled ? "已允许当前连接被 MCP 写入。" : "已关闭当前连接的 MCP 写入授权。");
        }, error -> {
            renderConnectionInfo(profile);
            showError("更新当前连接的 MCP 写入授权失败", error);
        });
    }

    private void updateProfileMcpQueryEnabled(ConnectionProfile profile, boolean enabled) {
        runAsync("正在更新当前连接的 MCP 查询开关...", () -> {
            context.repository().saveMcpQueryEnabled(profile.id(), enabled);
            return enabled;
        }, ignored -> {
            renderConnectionInfo(profile);
            statusLabel.setText(enabled ? "已允许当前连接被 MCP 查询。" : "已关闭当前连接的 MCP 查询授权。");
        }, error -> {
            renderConnectionInfo(profile);
            showError("更新当前连接的 MCP 查询授权失败", error);
        });
    }

    private String buildMcpWriteStatusText(DbType dbType, boolean globalEnabled, boolean profileEnabled) {
        if (!dbType.isRelational()) {
            return "当前连接类型为 " + dbType.displayName() + "，一期 MCP 写入仍仅支持关系型数据库。";
        }
        if (!globalEnabled && !profileEnabled) {
            return "当前未生效：全局写入和当前连接写入都处于关闭状态。";
        }
        if (!globalEnabled) {
            return "当前未生效：桌面端全局写入开关仍为关闭状态。";
        }
        if (!profileEnabled) {
            return "当前未生效：当前连接的 MCP 写入开关仍为关闭状态。";
        }
        return "当前生效：MCP 可执行变更 SQL；DDL 仍需先校验、向用户说明，再以 confirmed=true 执行。";
    }

    private String buildMcpQueryStatusText(DbType dbType,
                                           boolean globalEnabled,
                                           boolean profileEnabled,
                                           QueryLimits limits) {
        if (!dbType.isRelational()) {
            return "当前连接类型为 " + dbType.displayName() + "，一期 MCP 只读 SQL 仅支持关系型数据库。";
        }
        String limitText = "当前限制：" + limits.maxRows() + " 行、" + limits.timeoutSeconds() + " 秒、" + formatMiB(limits.maxResultBytes()) + " MiB。";
        if (!globalEnabled && !profileEnabled) {
            return "当前未生效：全局查询和当前连接查询都处于关闭状态。" + limitText;
        }
        if (!globalEnabled) {
            return "当前未生效：桌面端全局 MCP 查询开关仍为关闭状态。" + limitText;
        }
        if (!profileEnabled) {
            return "当前未生效：当前连接的 MCP 查询开关仍为关闭状态。" + limitText;
        }
        return "当前生效：AI 可调用只读 SQL 查询工具。" + limitText;
    }

    private long formatMiB(long bytes) {
        return Math.max(1L, bytes / (1024L * 1024L));
    }

    private void renderExportPreview(ConnectionProfile profile,
                                     ComboBox<IdeTarget> exportTargetBox,
                                     Label exportFileLabel,
                                     TextArea exportPreviewArea) {
        try {
            IdeTarget target = exportTargetBox.getValue() == null ? IdeTarget.CODEX : exportTargetBox.getValue();
            ConnectionDraft draft = context.repository().loadDraft(profile.id());
            ExportedMcpConfig exported = context.exportService().buildConfig(target, draft);
            exportFileLabel.setText(exported.suggestedFileName());
            exportPreviewArea.setText(exported.content());
        } catch (Exception ex) {
            exportFileLabel.setText("生成失败");
            exportPreviewArea.setText("无法生成导出预览：\n" + rootCauseMessage(ex));
        }
    }

    private void updateExportSummary(ConnectionProfile profile,
                                     ComboBox<IdeTarget> exportTargetBox,
                                     Label exportFileLabel) {
        try {
            IdeTarget target = exportTargetBox.getValue() == null ? IdeTarget.CODEX : exportTargetBox.getValue();
            exportFileLabel.setText(buildExportConfig(profile, target).suggestedFileName());
        } catch (Exception ex) {
            exportFileLabel.setText("生成失败");
        }
    }

    private ExportedMcpConfig buildExportConfig(ConnectionProfile profile, IdeTarget target) throws Exception {
        ConnectionDraft draft = context.repository().loadDraft(profile.id());
        return context.exportService().buildConfig(target, draft);
    }

    private void copyExportPreview(ConnectionProfile profile, IdeTarget target) {
        try {
            copyToClipboard(buildExportConfig(profile, target).content());
        } catch (Exception ex) {
            showError("生成 MCP 导出失败", ex);
        }
    }

    private void openExportPreviewDialog(ConnectionProfile profile, IdeTarget target) {
        try {
            ExportedMcpConfig exported = buildExportConfig(profile, target);

            javafx.scene.control.Dialog<ButtonType> dialog = new javafx.scene.control.Dialog<>();
            dialog.initOwner(stage);
            dialog.setTitle("MCP 导出预览");
            dialog.setHeaderText(target.displayName() + " 导出配置");

            ButtonType closeButtonType = new ButtonType("关闭", ButtonBar.ButtonData.CANCEL_CLOSE);
            dialog.getDialogPane().getButtonTypes().setAll(closeButtonType);

            Label fileNameLabel = wrapLabel("建议文件名：" + exported.suggestedFileName());
            fileNameLabel.setId("export-preview-dialog-file-label");

            TextArea exportPreviewArea = new TextArea(exported.content());
            exportPreviewArea.setId("export-preview-dialog-area");
            exportPreviewArea.setEditable(false);
            exportPreviewArea.setWrapText(false);
            exportPreviewArea.setPrefColumnCount(84);
            exportPreviewArea.setPrefRowCount(22);
            exportPreviewArea.getStyleClass().add("code-area");

            Button copyButton = new Button("复制");
            copyButton.setId("copy-export-preview-dialog-button");
            copyButton.setOnAction(event -> copyToClipboard(exported.content()));

            VBox content = new VBox(10,
                    fileNameLabel,
                    new HBox(8, copyButton),
                    wrapLabel(exported.usageHint()),
                    exportPreviewArea,
                    wrapLabel("MCP server 通过 stdio 方式运行，由 IDE 按需拉起。已安装版本优先引用安装目录下的 dbmcp-mcp.exe；开发态会回退到本地 target 运行时资产。DBMCP_PROFILE_ID 会在导出配置中预置，也可在环境变量中覆盖。导出配置不会绕过桌面端写入开关；涉及 DDL 时，请先 validate_change_sql，再在用户确认后传入 confirmed=true。"));
            dialog.getDialogPane().setContent(content);
            dialog.getDialogPane().setPrefSize(760, 620);

            Button closeButton = (Button) dialog.getDialogPane().lookupButton(closeButtonType);
            closeButton.setId("close-export-preview-dialog-button");

            dialog.showAndWait();
        } catch (Exception ex) {
            showError("生成 MCP 导出失败", ex);
        }
    }

    private void refreshOpenTableWorkspaces(Long profileId) {
        for (TableWorkspaceContext workspace : tableWorkspaces.values()) {
            if (profileId == null || Objects.equals(workspace.profile.id(), profileId)) {
                String selectedColumn = workspace.view.selectedColumn() == null ? null : workspace.view.selectedColumn().column().columnName();
                refreshTableWorkspace(workspace, selectedColumn);
            }
        }
    }

    private void closeProfileTabs(long profileId) {
        List<Tab> tabsToRemove = new ArrayList<>();
        for (TableWorkspaceContext workspace : tableWorkspaces.values()) {
            if (Objects.equals(workspace.profile.id(), profileId)) {
                tabsToRemove.add(workspace.tab);
            }
        }
        workspaceTabs.getTabs().removeAll(tabsToRemove);
        tableWorkspaces.entrySet().removeIf(entry -> Objects.equals(entry.getValue().profile.id(), profileId));
    }

    private ConnectionProfile resolveInitialSelection() {
        Long activeProfileId = context.settings().activeProfileId();
        if (activeProfileId != null) {
            for (ConnectionProfile profile : profiles) {
                if (Objects.equals(profile.id(), activeProfileId)) {
                    return profile;
                }
            }
        }
        return profiles.isEmpty() ? null : profiles.getFirst();
    }

    private TreeItem<NavigationEntry> buildConnectionTreeItem(ConnectionProfile profile) {
        TreeItem<NavigationEntry> item = new TreeItem<>(NavigationEntry.connection(profile));
        item.getChildren().setAll(new TreeItem<>(NavigationEntry.placeholder()));
        item.expandedProperty().addListener((obs, wasExpanded, isExpanded) -> {
            if (isExpanded) {
                ensureConnectionChildrenLoaded(profile, item, () -> {
                });
            }
        });
        return item;
    }

    private void ensureConnectionChildrenLoaded(ConnectionProfile profile, TreeItem<NavigationEntry> connectionItem, Runnable afterLoad) {
        if (usesCatalogNavigation(profile.dbType())) {
            ensureCatalogsLoaded(profile, connectionItem, afterLoad);
            return;
        }
        ensureSchemasLoaded(profile, connectionItem, afterLoad);
    }

    private void ensureCatalogsLoaded(ConnectionProfile profile, TreeItem<NavigationEntry> connectionItem, Runnable afterLoad) {
        List<String> cached = catalogCache.get(profile.id());
        if (cached != null) {
            applyCatalogTreeChildren(profile, connectionItem, cached);
            afterLoad.run();
            return;
        }
        connectionItem.getChildren().setAll(new TreeItem<>(NavigationEntry.placeholder()));
        runAsync("正在加载数据库列表...", () -> {
            ConnectionDraft draft = context.repository().loadDraft(profile.id());
            if (draft.databaseName() != null && !draft.databaseName().isBlank()) {
                return List.of(draft.databaseName().trim());
            }
            return context.metadataService().loadCatalogs(draft);
        }, catalogs -> {
            catalogCache.put(profile.id(), catalogs);
            applyCatalogTreeChildren(profile, connectionItem, catalogs);
            afterLoad.run();
            statusLabel.setText("已加载连接 " + profile.name() + " 的数据库列表");
        }, error -> {
            connectionItem.getChildren().setAll(new TreeItem<>(NavigationEntry.placeholder("未能获取可访问数据库，请填写数据库名或使用可枚举数据库的账号")));
            statusLabel.setText("数据库列表加载失败");
        });
    }

    private void ensureSchemasLoaded(ConnectionProfile profile,
                                     String catalogName,
                                     TreeItem<NavigationEntry> parentItem,
                                     Runnable afterLoad) {
        String cacheKey = schemaCacheKey(profile.id(), catalogName);
        List<SchemaMetadata> cached = schemaCache.get(cacheKey);
        if (cached != null) {
            applySchemaTreeChildren(profile, catalogName, parentItem, cached);
            afterLoad.run();
            return;
        }
        parentItem.getChildren().setAll(new TreeItem<>(NavigationEntry.placeholder()));
        runAsync("正在加载 Schema...", () -> {
            ConnectionDraft draft = context.repository().loadDraft(profile.id());
            return context.metadataService().loadSchemas(draft, catalogName);
        }, schemas -> {
            schemaCache.put(cacheKey, schemas);
            applySchemaTreeChildren(profile, catalogName, parentItem, schemas);
            afterLoad.run();
            statusLabel.setText("已加载 " + schemaLocationText(catalogName, null) + " 的 Schema 列表");
        }, error -> {
            applySchemaTreeFailureState(parentItem);
            statusLabel.setText("Schema 加载失败");
            showError("加载 Schema 失败", error);
        });
    }

    private void ensureSchemasLoaded(ConnectionProfile profile, TreeItem<NavigationEntry> connectionItem, Runnable afterLoad) {
        String cacheKey = schemaCacheKey(profile.id(), null);
        List<SchemaMetadata> cached = schemaCache.get(cacheKey);
        if (cached != null) {
            applySchemaTreeChildren(profile, null, connectionItem, cached);
            afterLoad.run();
            return;
        }
        connectionItem.getChildren().setAll(new TreeItem<>(NavigationEntry.placeholder()));
        runAsync("正在加载 Schema...", () -> {
            ConnectionDraft draft = context.repository().loadDraft(profile.id());
            return context.metadataService().loadSchemas(draft);
        }, schemas -> {
            schemaCache.put(cacheKey, schemas);
            applySchemaTreeChildren(profile, null, connectionItem, schemas);
            afterLoad.run();
            statusLabel.setText("已加载连接 " + profile.name() + " 的 Schema 列表。");
        }, error -> {
            applySchemaTreeFailureState(connectionItem);
            statusLabel.setText("Schema 加载失败。");
            showError("加载 Schema 失败", error);
        });
    }

    private void applySchemaTreeChildren(ConnectionProfile profile, TreeItem<NavigationEntry> connectionItem, List<SchemaMetadata> schemas) {
        List<TreeItem<NavigationEntry>> schemaItems = new ArrayList<>();
        for (SchemaMetadata schema : schemas) {
            TreeItem<NavigationEntry> schemaItem = new TreeItem<>(NavigationEntry.schema(profile.id(), schema.name()));
            List<TreeItem<NavigationEntry>> categoryItems = new ArrayList<>();
            for (String objectType : supportedObjectTypes(profile.dbType())) {
                categoryItems.add(buildCategoryTreeItem(
                        profile.id(),
                        schema.name(),
                        objectType,
                        objectTypeLabel(profile.dbType(), objectType)
                ));
            }
            schemaItem.getChildren().setAll(categoryItems);
            schemaItem.expandedProperty().addListener((obs, wasExpanded, isExpanded) -> {
                if (isExpanded) {
                    ensureSchemaObjectsLoaded(profile, schema.name(), ignored -> {
                    });
                }
            });
            schemaItems.add(schemaItem);
        }
        if (schemaItems.isEmpty()) {
            schemaItems.add(new TreeItem<>(NavigationEntry.placeholder("没有可用 Schema")));
        }
        connectionItem.getChildren().setAll(schemaItems);
    }

    private void applyCatalogTreeChildren(ConnectionProfile profile, TreeItem<NavigationEntry> connectionItem, List<String> catalogs) {
        List<TreeItem<NavigationEntry>> catalogItems = new ArrayList<>();
        for (String catalogName : filterCatalogs(profile, catalogs)) {
            TreeItem<NavigationEntry> catalogItem = new TreeItem<>(NavigationEntry.catalog(profile.id(), catalogName));
            catalogItem.getChildren().setAll(new TreeItem<>(NavigationEntry.placeholder()));
            catalogItem.expandedProperty().addListener((obs, wasExpanded, isExpanded) -> {
                if (isExpanded) {
                    ensureSchemasLoaded(profile, catalogName, catalogItem, () -> {
                    });
                }
            });
            catalogItems.add(catalogItem);
        }
        if (catalogItems.isEmpty()) {
            catalogItems.add(new TreeItem<>(NavigationEntry.placeholder(emptyCatalogPlaceholderText(profile))));
        }
        connectionItem.getChildren().setAll(catalogItems);
    }

    private void applySchemaTreeChildren(ConnectionProfile profile,
                                         String catalogName,
                                         TreeItem<NavigationEntry> parentItem,
                                         List<SchemaMetadata> schemas) {
        List<TreeItem<NavigationEntry>> schemaItems = new ArrayList<>();
        for (SchemaMetadata schema : filterSchemas(profile, catalogName, schemas)) {
            TreeItem<NavigationEntry> schemaItem = new TreeItem<>(NavigationEntry.schema(profile.id(), catalogName, schema.name()));
            List<TreeItem<NavigationEntry>> categoryItems = new ArrayList<>();
            for (String objectType : supportedObjectTypes(profile.dbType())) {
                categoryItems.add(buildCategoryTreeItem(
                        profile.id(),
                        catalogName,
                        schema.name(),
                        objectType,
                        objectTypeLabel(profile.dbType(), objectType)
                ));
            }
            schemaItem.getChildren().setAll(categoryItems);
            schemaItem.expandedProperty().addListener((obs, wasExpanded, isExpanded) -> {
                if (isExpanded) {
                    ensureSchemaObjectsLoaded(profile, catalogName, schema.name(), ignored -> {
                    });
                }
            });
            schemaItems.add(schemaItem);
        }
        if (schemaItems.isEmpty()) {
            schemaItems.add(new TreeItem<>(NavigationEntry.placeholder("没有可用 Schema")));
        }
        parentItem.getChildren().setAll(schemaItems);
    }

    private void applySchemaTreeFailureState(TreeItem<NavigationEntry> connectionItem) {
        connectionItem.getChildren().setAll(new TreeItem<>(NavigationEntry.placeholder(LOAD_FAILURE_PLACEHOLDER)));
    }

    private TreeItem<NavigationEntry> buildCategoryTreeItem(long profileId, String schemaName, String objectType, String label) {
        return buildCategoryTreeItem(profileId, null, schemaName, objectType, label);
    }

    private TreeItem<NavigationEntry> buildCategoryTreeItem(long profileId,
                                                            String catalogName,
                                                            String schemaName,
                                                            String objectType,
                                                            String label) {
        TreeItem<NavigationEntry> item = new TreeItem<>(NavigationEntry.category(profileId, catalogName, schemaName, objectType, label));
        item.getChildren().setAll(new TreeItem<>(NavigationEntry.placeholder()));
        item.expandedProperty().addListener((obs, wasExpanded, isExpanded) -> {
            if (isExpanded) {
                ConnectionProfile profile = findProfileById(profileId).orElse(null);
                if (profile != null) {
                    ensureSchemaObjectsLoaded(profile, catalogName, schemaName, ignored -> {
                    });
                }
            }
        });
        return item;
    }

    private void showSchemaObjects(ConnectionProfile profile, String schemaName, String objectTypeFilter) {
        showSchemaObjects(profile, null, schemaName, objectTypeFilter);
    }

    private void showSchemaObjects(ConnectionProfile profile, String catalogName, String schemaName, String objectTypeFilter) {
        workspaceTabs.getSelectionModel().select(objectBrowserTab);
        selectedProfile = profile;
        currentCatalogName = catalogName;
        currentSchemaName = schemaName;
        currentObjectTypeFilter = objectTypeFilter;
        objectPaneTitle.setText(schemaName + " / 对象");
        objectPaneSummary.setText("正在准备对象列表...");
        objectPaneTitle.setText(schemaLocationText(catalogName, schemaName) + " / 对象");
        ensureSchemaObjectsLoaded(profile, catalogName, schemaName, success -> {
            if (success) {
                expandNavigationPath(profile.id(), catalogName, schemaName, objectTypeFilter == null ? defaultObjectType(profile.dbType()) : objectTypeFilter);
                currentObjectItems = objectCache.getOrDefault(objectCacheKey(profile.id(), catalogName, schemaName), List.of());
                renderObjectCards();
                renderSchemaInfo(profile, catalogName, schemaName);
            } else {
                currentObjectItems = List.of();
                objectCardPane.getChildren().clear();
                addObjectPlaceholder("对象加载失败，请点击“刷新对象”重试。");
                objectPaneSummary.setText(schemaName + " 的对象列表加载失败。");
            }
        });
    }

    private void expandNavigationPath(long profileId, String schemaName, String objectType) {
        expandNavigationPath(profileId, currentCatalogName, schemaName, objectType);
    }

    private void expandNavigationPath(long profileId, String catalogName, String schemaName, String objectType) {
        TreeItem<NavigationEntry> connectionItem = findConnectionTreeItem(profileId);
        if (connectionItem != null) {
            connectionItem.setExpanded(true);
        }

        if (catalogName != null) {
            TreeItem<NavigationEntry> catalogItem = findTreeItem(entry ->
                    entry.kind() == NavigationKind.CATALOG
                            && Objects.equals(entry.profileId(), profileId)
                            && Objects.equals(entry.catalogName(), catalogName));
            if (catalogItem != null) {
                catalogItem.setExpanded(true);
            }
        }

        TreeItem<NavigationEntry> schemaItem = findTreeItem(entry ->
                entry.kind() == NavigationKind.SCHEMA
                        && Objects.equals(entry.profileId(), profileId)
                        && Objects.equals(entry.catalogName(), catalogName)
                        && Objects.equals(entry.schemaName(), schemaName));
        if (schemaItem != null) {
            schemaItem.setExpanded(true);
        }

        if (objectType == null) {
            return;
        }
        TreeItem<NavigationEntry> categoryItem = findTreeItem(entry ->
                entry.kind() == NavigationKind.CATEGORY
                        && Objects.equals(entry.profileId(), profileId)
                        && Objects.equals(entry.catalogName(), catalogName)
                        && Objects.equals(entry.schemaName(), schemaName)
                        && Objects.equals(entry.objectType(), objectType));
        if (categoryItem != null) {
            categoryItem.setExpanded(true);
        }
    }

    private void ensureSchemaObjectsLoaded(ConnectionProfile profile, String schemaName, Consumer<Boolean> completion) {
        ensureSchemaObjectsLoaded(profile, currentCatalogName, schemaName, completion);
    }

    private void ensureSchemaObjectsLoaded(ConnectionProfile profile,
                                           String catalogName,
                                           String schemaName,
                                           Consumer<Boolean> completion) {
        String cacheKey = objectCacheKey(profile.id(), catalogName, schemaName);
        if (objectCache.containsKey(cacheKey)) {
            applyObjectTreeChildren(profile.id(), catalogName, schemaName);
            completion.accept(true);
            return;
        }

        objectLoadCallbacks.computeIfAbsent(cacheKey, ignored -> new ArrayList<>()).add(completion);
        if (Boolean.TRUE.equals(objectLoadInFlight.get(cacheKey))) {
            applyObjectTreeLoadingState(profile.id(), catalogName, schemaName);
            return;
        }

        objectLoadInFlight.put(cacheKey, true);
        applyObjectTreeLoadingState(profile.id(), catalogName, schemaName);
        runAsync("正在加载对象列表...", () -> {
            ConnectionDraft draft = context.repository().loadDraft(profile.id());
            return context.metadataService().loadTables(draft, catalogName, schemaName);
        }, objects -> {
            objectLoadInFlight.remove(cacheKey);
            objectCache.put(cacheKey, objects);
            applyObjectTreeChildren(profile.id(), catalogName, schemaName);
            notifyObjectLoadCallbacks(cacheKey, true);
            statusLabel.setText("已加载 Schema " + schemaName + " 的对象列表。");
        }, error -> {
            objectLoadInFlight.remove(cacheKey);
            applyObjectTreeFailureState(profile.id(), catalogName, schemaName);
            notifyObjectLoadCallbacks(cacheKey, false);
            showError("加载对象列表失败", error);
        });
    }

    private void applyObjectTreeChildren(long profileId, String schemaName) {
        applyObjectTreeChildren(profileId, currentCatalogName, schemaName);
    }

    private void applyObjectTreeChildren(long profileId, String catalogName, String schemaName) {
        ConnectionProfile profile = findProfileById(profileId).orElse(null);
        if (profile == null) {
            return;
        }
        TreeItem<NavigationEntry> schemaItem = findTreeItem(entry ->
                entry.kind() == NavigationKind.SCHEMA
                        && Objects.equals(entry.profileId(), profileId)
                        && Objects.equals(entry.catalogName(), catalogName)
                        && Objects.equals(entry.schemaName(), schemaName));
        if (schemaItem == null) {
            return;
        }

        List<TableMetadata> objects = objectCache.getOrDefault(objectCacheKey(profileId, catalogName, schemaName), List.of());
        Map<String, List<TableMetadata>> grouped = new LinkedHashMap<>();
        for (String objectType : supportedObjectTypes(profile.dbType())) {
            grouped.put(objectType, new ArrayList<>());
        }
        for (TableMetadata object : objects) {
            grouped.computeIfAbsent(normalizeObjectType(profile.dbType(), object.tableType()), ignored -> new ArrayList<>()).add(object);
        }

        for (TreeItem<NavigationEntry> categoryItem : schemaItem.getChildren()) {
            NavigationEntry entry = categoryItem.getValue();
            if (entry == null || entry.kind() != NavigationKind.CATEGORY) {
                continue;
            }
            List<TreeItem<NavigationEntry>> children = new ArrayList<>();
            for (TableMetadata object : grouped.getOrDefault(entry.objectType(), List.of())) {
                children.add(new TreeItem<>(NavigationEntry.object(profileId, catalogName, schemaName, normalizeObjectType(profile.dbType(), object.tableType()), object.tableName(), object.remarks())));
            }
            if (children.isEmpty()) {
                children.add(new TreeItem<>(NavigationEntry.placeholder(emptyObjectPlaceholderText(profile.dbType(), entry.objectType()))));
            }
            categoryItem.getChildren().setAll(children);
        }
    }

    private void applyObjectTreeLoadingState(long profileId, String schemaName) {
        applyObjectTreeLoadingState(profileId, currentCatalogName, schemaName);
    }

    private void applyObjectTreeLoadingState(long profileId, String catalogName, String schemaName) {
        TreeItem<NavigationEntry> schemaItem = findTreeItem(entry ->
                entry.kind() == NavigationKind.SCHEMA
                        && Objects.equals(entry.profileId(), profileId)
                        && Objects.equals(entry.catalogName(), catalogName)
                        && Objects.equals(entry.schemaName(), schemaName));
        if (schemaItem == null) {
            return;
        }
        for (TreeItem<NavigationEntry> categoryItem : schemaItem.getChildren()) {
            NavigationEntry entry = categoryItem.getValue();
            if (entry == null || entry.kind() != NavigationKind.CATEGORY) {
                continue;
            }
            categoryItem.getChildren().setAll(new TreeItem<>(NavigationEntry.placeholder(LOADING_PLACEHOLDER)));
        }
    }

    private void applyObjectTreeFailureState(long profileId, String schemaName) {
        applyObjectTreeFailureState(profileId, currentCatalogName, schemaName);
    }

    private void applyObjectTreeFailureState(long profileId, String catalogName, String schemaName) {
        TreeItem<NavigationEntry> schemaItem = findTreeItem(entry ->
                entry.kind() == NavigationKind.SCHEMA
                        && Objects.equals(entry.profileId(), profileId)
                        && Objects.equals(entry.catalogName(), catalogName)
                        && Objects.equals(entry.schemaName(), schemaName));
        if (schemaItem == null) {
            return;
        }
        for (TreeItem<NavigationEntry> categoryItem : schemaItem.getChildren()) {
            NavigationEntry entry = categoryItem.getValue();
            if (entry == null || entry.kind() != NavigationKind.CATEGORY) {
                continue;
            }
            categoryItem.getChildren().setAll(new TreeItem<>(NavigationEntry.placeholder(LOAD_FAILURE_PLACEHOLDER)));
        }
    }

    private void notifyObjectLoadCallbacks(String cacheKey, boolean success) {
        List<Consumer<Boolean>> callbacks = objectLoadCallbacks.remove(cacheKey);
        if (callbacks == null) {
            return;
        }
        for (Consumer<Boolean> callback : callbacks) {
            callback.accept(success);
        }
    }

    static String loadingPlaceholderText() {
        return LOADING_PLACEHOLDER;
    }

    static String failurePlaceholderText() {
        return LOAD_FAILURE_PLACEHOLDER;
    }

    static boolean refreshSelectionRequestsSchemaReload(NavigationEntry selectedEntry) {
        return selectedEntry != null && selectedEntry.kind() == NavigationKind.CONNECTION;
    }

    static String refreshSchemaName(NavigationEntry selectedEntry, String currentSchemaName) {
        if (selectedEntry == null) {
            return currentSchemaName;
        }
        return switch (selectedEntry.kind()) {
            case SCHEMA, CATEGORY, OBJECT -> selectedEntry.schemaName();
            case CONNECTION, CATALOG -> null;
            case PLACEHOLDER, ROOT -> currentSchemaName;
        };
    }

    static String refreshObjectTypeFilter(NavigationEntry selectedEntry, String currentObjectTypeFilter) {
        if (selectedEntry == null) {
            return currentObjectTypeFilter;
        }
        return switch (selectedEntry.kind()) {
            case CATEGORY, OBJECT -> selectedEntry.objectType();
            case CONNECTION, CATALOG, SCHEMA -> null;
            case PLACEHOLDER, ROOT -> currentObjectTypeFilter;
        };
    }

    static String emptyObjectPlaceholderText(String objectType) {
        return OBJECT_TYPE_VIEW.equalsIgnoreCase(objectType) ? "暂无视图" : "暂无表";
    }

    private String emptyObjectPlaceholder(String objectType) {
        return emptyObjectPlaceholderText(objectType);
    }

    private void addObjectPlaceholder(String message) {
        Label label = new Label(message);
        label.getStyleClass().add("workspace-empty");
        objectCardPane.getChildren().add(label);
    }

    private String buildObjectPaneSummaryText(DbType dbType,
                                              String catalogName,
                                              String schemaName,
                                              String objectTypeFilter,
                                              int visibleCount,
                                              int totalObjectCount) {
        String typeText = objectTypeFilter == null ? "全部对象" : objectTypeLabel(dbType, objectTypeFilter);
        String summary = schemaName + " 下共 " + visibleCount + " 个可见对象，当前视图：" + typeText + "。";
        if (isRedisObjectListPossiblyTruncated(dbType, totalObjectCount)) {
            summary += " Redis 键列表当前最多展示 " + RedisAdapter.maxKeyScanCount() + " 个，请用搜索进一步缩小范围。";
        }
        return summary;
    }

    static boolean isRedisObjectListPossiblyTruncated(DbType dbType, int totalObjectCount) {
        return dbType == DbType.REDIS && totalObjectCount >= RedisAdapter.maxKeyScanCount();
    }

    private Parent buildObjectCard(TableMetadata metadata) {
        DbType dbType = selectedProfile == null ? DbType.MYSQL : selectedProfile.dbType();
        Label icon = new Label(objectTypeIcon(dbType, metadata));
        icon.getStyleClass().add("object-card-icon");
        Label title = new Label(metadata.tableName());
        title.getStyleClass().add("object-card-title");
        Label subtitle = new Label(objectTypeLabel(normalizeObjectType(metadata.tableType())) + (blank(metadata.remarks()).isBlank() ? "" : " · " + blank(metadata.remarks())));
        subtitle.setText(objectTypeLabel(dbType, normalizeObjectType(dbType, metadata.tableType())) + (blank(metadata.remarks()).isBlank() ? "" : " · " + blank(metadata.remarks())));
        subtitle.setWrapText(true);
        subtitle.getStyleClass().add("object-card-subtitle");

        VBox card = new VBox(8, icon, title, subtitle);
        card.setPadding(new Insets(12));
        card.setId(objectCardId(dbType, metadata));
        card.getStyleClass().add("object-card");
        card.setOnMouseClicked(event -> {
            if (selectedProfile != null) {
                renderObjectInfo(selectedProfile, metadata);
                if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2) {
                    openObjectDetail(selectedProfile, metadata);
                }
            }
        });
        return card;
    }

    private void renderEmptyInfo(String title, String message) {
        infoContent.getChildren().setAll(sectionTitle(title), wrapLabel(message));
    }

    private Label sectionTitle(String value) {
        Label label = new Label(value);
        label.getStyleClass().add("info-section-title");
        return label;
    }

    private Label wrapLabel(String value) {
        Label label = new Label(value == null ? "" : value);
        label.getStyleClass().add("info-wrap-label");
        label.setWrapText(true);
        return label;
    }

    private VBox keyValueRow(String key, String value) {
        Label keyLabel = new Label(key);
        keyLabel.getStyleClass().add("info-key");
        Label valueLabel = wrapLabel(value == null || value.isBlank() ? "-" : value);
        valueLabel.getStyleClass().add("info-value");
        return new VBox(4, keyLabel, valueLabel);
    }

    private VBox keyValueRow(String key, Parent valueNode) {
        Label keyLabel = new Label(key);
        keyLabel.getStyleClass().add("info-key");
        return new VBox(4, keyLabel, valueNode);
    }

    private void clearNavigationCaches() {
        catalogCache.clear();
        schemaCache.clear();
        objectCache.clear();
        objectLoadInFlight.clear();
        objectLoadCallbacks.clear();
    }

    private boolean usesCatalogNavigation(DbType dbType) {
        return dbType == DbType.SQL_SERVER;
    }

    private List<String> filterCatalogs(ConnectionProfile profile, List<String> catalogs) {
        if (catalogs == null || catalogs.isEmpty()) {
            return List.of();
        }
        if (profile.databaseName() != null && !profile.databaseName().isBlank()) {
            return List.of(profile.databaseName().trim());
        }
        return catalogs.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .filter(value -> context.settings().showSystemObjects() || !isSystemCatalog(profile.dbType(), value))
                .distinct()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    private List<SchemaMetadata> filterSchemas(ConnectionProfile profile, String catalogName, List<SchemaMetadata> schemas) {
        if (schemas == null || schemas.isEmpty()) {
            return List.of();
        }
        return schemas.stream()
                .filter(schema -> schema != null && schema.name() != null && !schema.name().isBlank())
                .filter(schema -> context.settings().showSystemObjects() || !isSystemSchema(profile.dbType(), schema.name()))
                .sorted(Comparator.comparing(SchemaMetadata::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    static boolean isSystemCatalog(DbType dbType, String catalogName) {
        if (dbType != DbType.SQL_SERVER || catalogName == null) {
            return false;
        }
        return switch (catalogName.trim().toLowerCase(Locale.ROOT)) {
            case "master", "model", "msdb", "tempdb" -> true;
            default -> false;
        };
    }

    static boolean isSystemSchema(DbType dbType, String schemaName) {
        if (dbType != DbType.SQL_SERVER || schemaName == null) {
            return false;
        }
        String normalized = schemaName.trim().toLowerCase(Locale.ROOT);
        if ("sys".equals(normalized) || "information_schema".equals(normalized) || "guest".equals(normalized)) {
            return true;
        }
        return normalized.startsWith("db_");
    }

    private String emptyCatalogPlaceholderText(ConnectionProfile profile) {
        if (profile.dbType() == DbType.SQL_SERVER && !context.settings().showSystemObjects()) {
            return "没有可见业务数据库，可勾选“显示系统对象”查看系统库";
        }
        return "没有可用数据库";
    }

    private String schemaLocationText(String catalogName, String schemaName) {
        if (catalogName == null || catalogName.isBlank()) {
            return schemaName == null ? "" : schemaName;
        }
        if (schemaName == null || schemaName.isBlank()) {
            return catalogName;
        }
        return catalogName + " / " + schemaName;
    }

    private String effectiveDatabaseName(String catalogName, String profileDatabaseName) {
        if (catalogName != null && !catalogName.isBlank()) {
            return catalogName;
        }
        return profileDatabaseName;
    }

    private String connectionModeHint(ConnectionProfile profile) {
        if (profile == null || profile.dbType() != DbType.SQL_SERVER) {
            return null;
        }
        if (profile.databaseName() == null || profile.databaseName().isBlank()) {
            return "\u672a\u586b\u5199\u6570\u636e\u5e93\u540d\uff1a\u5c06\u5148\u6d4f\u89c8\u5f53\u524d\u8d26\u53f7\u53ef\u8bbf\u95ee\u7684\u6570\u636e\u5e93\u5217\u8868\uff0c\u518d\u6309\u201c\u6570\u636e\u5e93 -> Schema -> \u5bf9\u8c61\u201d\u5c55\u5f00\u3002";
        }
        return "\u5df2\u56fa\u5b9a\u6d4f\u89c8\u5355\u5e93\uff1a\u5de6\u4fa7\u4ec5\u663e\u793a " + profile.databaseName().trim() + "\u3002";
    }

    private void persistActiveProfile(Long profileId) {
        try {
            context.updateSettings(context.settings().withActiveProfileId(profileId));
        } catch (Exception ex) {
            showError("保存当前连接失败", ex);
        }
    }

    private Optional<ConnectionProfile> findProfileById(Long profileId) {
        if (profileId == null) {
            return Optional.empty();
        }
        return profiles.stream().filter(profile -> Objects.equals(profile.id(), profileId)).findFirst();
    }

    private Optional<TableMetadata> findObject(Long profileId, String schemaName, String objectName) {
        return findObject(profileId, currentCatalogName, schemaName, objectName);
    }

    private Optional<TableMetadata> findObject(Long profileId, String catalogName, String schemaName, String objectName) {
        if (profileId == null || schemaName == null || objectName == null) {
            return Optional.empty();
        }
        return objectCache.getOrDefault(objectCacheKey(profileId, catalogName, schemaName), List.of()).stream()
                .filter(object -> object.tableName().equalsIgnoreCase(objectName))
                .findFirst();
    }

    private TreeItem<NavigationEntry> findConnectionTreeItem(Long profileId) {
        return findTreeItem(entry -> entry.kind() == NavigationKind.CONNECTION && Objects.equals(entry.profileId(), profileId));
    }

    private TreeItem<NavigationEntry> findTreeItem(java.util.function.Predicate<NavigationEntry> predicate) {
        return findTreeItem(navigationTree.getRoot(), predicate);
    }

    private TreeItem<NavigationEntry> findTreeItem(TreeItem<NavigationEntry> item,
                                                   java.util.function.Predicate<NavigationEntry> predicate) {
        if (item == null) {
            return null;
        }
        NavigationEntry entry = item.getValue();
        if (entry != null && predicate.test(entry)) {
            return item;
        }
        for (TreeItem<NavigationEntry> child : item.getChildren()) {
            TreeItem<NavigationEntry> found = findTreeItem(child, predicate);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private TableWorkspaceContext findWorkspaceByTab(Tab tab) {
        for (TableWorkspaceContext workspace : tableWorkspaces.values()) {
            if (workspace.tab == tab) {
                return workspace;
            }
        }
        return null;
    }

    private boolean matchesCurrentObjectTypeFilter(TableMetadata object) {
        if (selectedProfile == null) {
            return true;
        }
        return currentObjectTypeFilter == null
                || normalizeObjectType(selectedProfile.dbType(), object.tableType()).equals(currentObjectTypeFilter);
    }

    private String objectCacheKey(long profileId, String schemaName) {
        return objectCacheKey(profileId, currentCatalogName, schemaName);
    }

    private String objectCacheKey(long profileId, String catalogName, String schemaName) {
        return profileId + "|" + blank(catalogName) + "|" + schemaName;
    }

    private String tableWorkspaceKey(long profileId, String schemaName, String tableName) {
        return tableWorkspaceKey(profileId, currentCatalogName, schemaName, tableName);
    }

    private String tableWorkspaceKey(long profileId, String catalogName, String schemaName, String tableName) {
        return profileId + "|" + blank(catalogName) + "|" + schemaName + "|" + tableName;
    }

    private String schemaCacheKey(long profileId, String catalogName) {
        return profileId + "|" + blank(catalogName);
    }

    private List<String> supportedObjectTypes(DbType dbType) {
        return switch (dbType) {
            case MONGODB -> List.of(OBJECT_TYPE_COLLECTION);
            case REDIS -> List.of(OBJECT_TYPE_STRING, OBJECT_TYPE_HASH, OBJECT_TYPE_LIST, OBJECT_TYPE_SET, OBJECT_TYPE_ZSET, OBJECT_TYPE_OTHER);
            default -> List.of(OBJECT_TYPE_TABLE, OBJECT_TYPE_VIEW);
        };
    }

    private String defaultObjectType(DbType dbType) {
        return supportedObjectTypes(dbType).getFirst();
    }

    private String normalizeObjectType(DbType dbType, String rawType) {
        if (dbType == DbType.MONGODB) {
            return OBJECT_TYPE_COLLECTION;
        }
        if (dbType == DbType.REDIS) {
            if (rawType == null || rawType.isBlank()) {
                return OBJECT_TYPE_OTHER;
            }
            String normalized = rawType.toUpperCase(Locale.ROOT);
            return switch (normalized) {
                case OBJECT_TYPE_STRING, OBJECT_TYPE_HASH, OBJECT_TYPE_LIST, OBJECT_TYPE_SET, OBJECT_TYPE_ZSET -> normalized;
                default -> OBJECT_TYPE_OTHER;
            };
        }
        return normalizeObjectType(rawType);
    }

    private String objectTypeLabel(DbType dbType, String objectType) {
        return switch (normalizeObjectType(dbType, objectType)) {
            case OBJECT_TYPE_VIEW -> "视图";
            case OBJECT_TYPE_COLLECTION -> "集合";
            case OBJECT_TYPE_STRING -> "字符串";
            case OBJECT_TYPE_HASH -> "哈希";
            case OBJECT_TYPE_LIST -> "列表";
            case OBJECT_TYPE_SET -> "集合键";
            case OBJECT_TYPE_ZSET -> "有序集合";
            case OBJECT_TYPE_OTHER -> "其他";
            default -> "表";
        };
    }

    private String objectTypeIcon(DbType dbType, TableMetadata metadata) {
        return switch (normalizeObjectType(dbType, metadata.tableType())) {
            case OBJECT_TYPE_VIEW -> "V";
            case OBJECT_TYPE_COLLECTION -> "C";
            case OBJECT_TYPE_STRING -> "St";
            case OBJECT_TYPE_HASH -> "H";
            case OBJECT_TYPE_LIST -> "L";
            case OBJECT_TYPE_SET -> "Se";
            case OBJECT_TYPE_ZSET -> "Z";
            case OBJECT_TYPE_OTHER -> "?";
            default -> "T";
        };
    }

    private String objectCardId(DbType dbType, TableMetadata metadata) {
        return "object-card-" + normalizeObjectType(dbType, metadata.tableType()).toLowerCase(Locale.ROOT)
                + "-" + NavigationEntry.sanitize(metadata.tableName());
    }

    static String emptyObjectPlaceholderText(DbType dbType, String objectType) {
        return switch (dbType) {
            case MONGODB -> "暂无集合";
            case REDIS -> "暂无" + switch (objectType == null ? "" : objectType.toUpperCase(Locale.ROOT)) {
                case OBJECT_TYPE_STRING -> "字符串键";
                case OBJECT_TYPE_HASH -> "哈希键";
                case OBJECT_TYPE_LIST -> "列表键";
                case OBJECT_TYPE_SET -> "集合键";
                case OBJECT_TYPE_ZSET -> "有序集合键";
                default -> "其他键";
            };
            default -> OBJECT_TYPE_VIEW.equalsIgnoreCase(objectType) ? "暂无视图" : "暂无表";
        };
    }

    private String normalizeObjectType(String rawType) {
        if (rawType == null) {
            return OBJECT_TYPE_TABLE;
        }
        String normalized = rawType.toUpperCase(Locale.ROOT);
        return normalized.contains("VIEW") ? OBJECT_TYPE_VIEW : OBJECT_TYPE_TABLE;
    }

    private String objectTypeLabel(String objectType) {
        return OBJECT_TYPE_VIEW.equalsIgnoreCase(objectType) ? "视图" : "表";
    }

    private String objectTypeIcon(TableMetadata metadata) {
        return OBJECT_TYPE_VIEW.equalsIgnoreCase(normalizeObjectType(metadata.tableType())) ? "V" : "T";
    }

    private String objectCardId(TableMetadata metadata) {
        return "object-card-" + normalizeObjectType(metadata.tableType()).toLowerCase(Locale.ROOT)
                + "-" + NavigationEntry.sanitize(metadata.tableName());
    }

    private String resolvedCatalogName() {
        if (currentCatalogName != null && !currentCatalogName.isBlank()) {
            return currentCatalogName;
        }
        if (selectedNavigationEntry != null && selectedNavigationEntry.catalogName() != null && !selectedNavigationEntry.catalogName().isBlank()) {
            return selectedNavigationEntry.catalogName();
        }
        return selectedProfile == null ? null : trimToNull(selectedProfile.databaseName());
    }

    private String resolvedSchemaName(TableMetadata metadata) {
        String schemaName = trimToNull(metadata.schemaName());
        if (schemaName != null) {
            return schemaName;
        }
        if (currentSchemaName != null) {
            return currentSchemaName;
        }
        if (selectedNavigationEntry != null && selectedNavigationEntry.schemaName() != null) {
            return selectedNavigationEntry.schemaName();
        }
        return "";
    }

    private String ruleOriginText(RuleOrigin origin) {
        return switch (origin) {
            case DEFAULT_ALLOW -> "默认可见";
            case MANUAL -> "手工规则";
            case AUTO -> "自动匹配";
            case DEFAULT_DENY -> "默认拒绝";
        };
    }

    private String sensitiveTypeText(SensitiveType sensitiveType) {
        return switch (sensitiveType) {
            case PHONE -> "手机号/电话";
            case EMAIL -> "邮箱";
            case ID_CARD -> "身份证";
            case QQ -> "QQ";
            case WECHAT -> "微信";
            case ADDRESS -> "地址";
            case NAME -> "名称类";
            case PASSWORD -> "密码类";
            case ACCOUNT_ID -> "账号标识类";
        };
    }

    private String maskTemplateText(MaskTemplate maskTemplate) {
        return switch (maskTemplate) {
            case PHONE_CN -> "部分脱敏: 手机号";
            case EMAIL_BASIC -> "部分脱敏: 邮箱";
            case ID_CARD_CN -> "部分脱敏: 身份证";
            case QQ_BASIC -> "部分脱敏: QQ";
            case WECHAT_BASIC -> "部分脱敏: 微信";
            case ADDRESS_BASIC -> "部分脱敏: 地址";
            case NAME_EDGE -> "部分脱敏: 名称";
            case ACCOUNT_EDGE -> "部分脱敏: 账号标识";
        };
    }

    private void showInfo(String header, String message) {
        showInfo(stage, header, message);
    }

    private void showInfo(Window owner, String header, String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        if (owner != null) {
            alert.initOwner(owner);
        }
        alert.setTitle("dbmcp");
        alert.setHeaderText(header);
        alert.setContentText(message);
        alert.showAndWait();
    }

    private void showWarning(String header, String message) {
        showWarning(stage, header, message);
    }

    private void showWarning(Window owner, String header, String message) {
        Alert alert = new Alert(Alert.AlertType.WARNING);
        if (owner != null) {
            alert.initOwner(owner);
        }
        alert.setTitle("dbmcp");
        alert.setHeaderText(header);
        alert.setContentText(message);
        alert.showAndWait();
    }

    private void showError(String header, Throwable throwable) {
        showError(stage, header, throwable);
    }

    private void showError(Window owner, String header, Throwable throwable) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        if (owner != null) {
            alert.initOwner(owner);
        }
        alert.setTitle("dbmcp");
        alert.setHeaderText(header);
        alert.setContentText(rootCauseMessage(throwable));
        alert.showAndWait();
    }

    private void copyToClipboard(String text) {
        ClipboardContent content = new ClipboardContent();
        content.putString(text == null ? "" : text);
        Clipboard.getSystemClipboard().setContent(content);
        statusLabel.setText("已复制到剪贴板。");
    }

    private String rootCauseMessage(Throwable throwable) {
        Throwable cursor = throwable;
        while (cursor.getCause() != null) {
            cursor = cursor.getCause();
        }
        return cursor.getMessage() == null || cursor.getMessage().isBlank()
                ? cursor.getClass().getSimpleName()
                : cursor.getMessage();
    }

    private String blank(String value) {
        return value == null ? "" : value;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private <T> void runAsync(String busyMessage,
                              ThrowingSupplier<T> supplier,
                              Consumer<T> successConsumer,
                              Consumer<Throwable> errorConsumer) {
        statusLabel.setText(busyMessage);
        context.executorService().submit(() -> {
            try {
                T result = supplier.get();
                Platform.runLater(() -> successConsumer.accept(result));
            } catch (Throwable throwable) {
                Platform.runLater(() -> errorConsumer.accept(throwable));
            }
        });
    }

    private <T> void runAsync(String busyMessage, ThrowingSupplier<T> supplier, Consumer<T> successConsumer) {
        statusLabel.setText(busyMessage);
        context.executorService().submit(() -> {
            try {
                T result = supplier.get();
                Platform.runLater(() -> successConsumer.accept(result));
            } catch (Throwable throwable) {
                Platform.runLater(() -> showError("操作失败", throwable));
            }
        });
    }

    @FunctionalInterface
    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }
}
