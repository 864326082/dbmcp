package cn.dbmcp.ui;

import cn.dbmcp.core.model.MaskTemplate;
import cn.dbmcp.core.model.PreviewData;
import cn.dbmcp.core.model.RuleOrigin;
import cn.dbmcp.core.model.SensitiveType;
import cn.dbmcp.core.model.TableMaskColumnState;
import cn.dbmcp.core.model.TableMaskOverview;
import cn.dbmcp.core.model.DbType;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

final class TableDetailView {
    private final BorderPane root = new BorderPane();
    private final Label breadcrumbLabel = new Label("未打开对象");
    private final Label summaryLabel = new Label("尚未加载列状态");
    private final TableView<TableMaskColumnState> columnTable = new TableView<>();
    private final TableView<Map<String, Object>> previewTable = new TableView<>();
    private final Label previewSummaryLabel = new Label("尚未加载脱敏样例数据");
    private final Button refreshButton = new Button("刷新");

    private final DbType dbType;
    private final Consumer<TableMaskColumnState> selectionConsumer;
    private final Runnable refreshAction;
    private TableMaskOverview overview;

    TableDetailView(DbType dbType, Consumer<TableMaskColumnState> selectionConsumer, Runnable refreshAction) {
        this.dbType = Objects.requireNonNull(dbType, "dbType");
        this.selectionConsumer = Objects.requireNonNull(selectionConsumer, "selectionConsumer");
        this.refreshAction = Objects.requireNonNull(refreshAction, "refreshAction");
        buildUi();
    }

    Parent getRoot() {
        return root;
    }

    TableMaskOverview overview() {
        return overview;
    }

    TableMaskColumnState selectedColumn() {
        return columnTable.getSelectionModel().getSelectedItem();
    }

    void setOverview(TableMaskOverview overview) {
        this.overview = overview;
        String location = overview.catalogName() == null || overview.catalogName().isBlank()
                ? overview.schemaName()
                : overview.catalogName() + " / " + overview.schemaName();
        breadcrumbLabel.setText(location + " / " + overview.tableName());
        summaryLabel.setText("共 " + overview.columns().size() + " " + dbType.fieldTerm());
        columnTable.setItems(FXCollections.observableArrayList(overview.columns()));
        if (!overview.columns().isEmpty()) {
            columnTable.getSelectionModel().selectFirst();
        }
        renderPreview(overview.previewData());
    }

    void selectColumn(String columnName) {
        if (columnName == null || columnTable.getItems().isEmpty()) {
            return;
        }
        for (TableMaskColumnState state : columnTable.getItems()) {
            if (columnName.equalsIgnoreCase(state.column().columnName())) {
                columnTable.getSelectionModel().select(state);
                columnTable.scrollTo(state);
                return;
            }
        }
    }

    private void buildUi() {
        root.getStyleClass().add("table-detail-view");

        breadcrumbLabel.getStyleClass().add("workspace-title");
        summaryLabel.getStyleClass().add("workspace-subtitle");
        refreshButton.setId("refresh-table-overview-button");
        refreshButton.setOnAction(event -> refreshAction.run());

        VBox titleBox = new VBox(4, breadcrumbLabel, summaryLabel);
        HBox header = new HBox(12, titleBox, refreshButton);
        HBox.setHgrow(titleBox, Priority.ALWAYS);
        header.setPadding(new Insets(12, 16, 12, 16));
        header.getStyleClass().add("workspace-toolbar");
        root.setTop(header);

        columnTable.setId("table-detail-columns-table");
        columnTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        columnTable.getColumns().setAll(
                textColumn("列名", state -> state.column().columnName()),
                textColumn("类型", state -> blank(state.column().dataType())),
                textColumn("可空", state -> state.column().nullable() ? "是" : "否"),
                textColumn("备注", state -> blank(state.column().remarks())),
                textColumn("敏感类型", state -> state.sensitiveType() == null ? "" : sensitiveTypeText(state.sensitiveType())),
                textColumn("命中关键词", state -> blank(state.matchedKeyword())),
                textColumn("规则来源", state -> ruleOriginText(state.ruleOrigin())),
                textColumn("脱敏方式", state -> state.maskMode().name()),
                textColumn("脱敏模板", state -> state.maskTemplate() == null ? "" : maskTemplateText(state.maskTemplate())),
                textColumn("替换值", state -> state.effectiveRule() == null ? "" : blank(state.effectiveRule().replacement())),
                textColumn("样例结果", state -> state.sampleMaskedValue() == null ? "" : String.valueOf(state.sampleMaskedValue()))
        );
        columnTable.getColumns().getFirst().setText(dbType.fieldTerm() + "名");
        columnTable.getColumns().add(6, textColumn("命中范围", state -> blank(state.matchedScopeRule())));
        columnTable.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, newValue) -> {
            if (newValue != null) {
                selectionConsumer.accept(newValue);
            }
        });

        previewTable.setId("table-detail-preview-table");
        previewTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);

        VBox previewBox = new VBox(8, previewSummaryLabel, previewTable);
        previewBox.setPadding(new Insets(12));
        VBox.setVgrow(previewTable, Priority.ALWAYS);

        SplitPane splitPane = new SplitPane(columnTable, previewBox);
        splitPane.setOrientation(Orientation.VERTICAL);
        splitPane.setDividerPositions(0.62);
        root.setCenter(splitPane);
    }

    private void renderPreview(PreviewData previewData) {
        previewTable.getColumns().clear();
        List<Map<String, Object>> rows = previewData.rows();
        for (String columnName : previewData.columns()) {
            previewTable.getColumns().add(previewColumn(columnName, rows));
        }
        previewTable.getItems().setAll(rows);
        previewSummaryLabel.setText("脱敏样例数据 " + rows.size() + " 行，自动敏感列命中 " + previewData.autoSensitiveColumnCount() + " 列");
    }

    private TableColumn<Map<String, Object>, String> previewColumn(String columnName, List<Map<String, Object>> rows) {
        TableColumn<Map<String, Object>, String> column = new TableColumn<>(columnName);
        column.setCellValueFactory(cell -> {
            Object value = previewValue(cell.getValue(), columnName);
            return new ReadOnlyStringWrapper(value == null ? "" : String.valueOf(value));
        });
        column.setMinWidth(96);
        column.setPrefWidth(estimatePreviewColumnWidth(columnName, rows));
        column.setMaxWidth(260);
        return column;
    }

    private double estimatePreviewColumnWidth(String columnName, List<Map<String, Object>> rows) {
        int longest = displayWidth(columnName);
        int inspected = 0;
        for (Map<String, Object> row : rows) {
            Object value = previewValue(row, columnName);
            if (value != null) {
                longest = Math.max(longest, displayWidth(String.valueOf(value)));
            }
            inspected++;
            if (inspected >= 8) {
                break;
            }
        }
        double estimated = 36 + (longest * 8.0);
        return Math.max(96, Math.min(estimated, 220));
    }

    private Object previewValue(Map<String, Object> row, String columnName) {
        if (row == null || columnName == null) {
            return null;
        }
        if (row.containsKey(columnName)) {
            return row.get(columnName);
        }
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            String key = entry.getKey();
            if (key != null && key.equalsIgnoreCase(columnName)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private int displayWidth(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int width = 0;
        for (int index = 0; index < text.length(); index++) {
            width += text.charAt(index) <= 0x7F ? 1 : 2;
        }
        return width;
    }

    private TableColumn<TableMaskColumnState, String> textColumn(String title,
                                                                 Function<TableMaskColumnState, String> mapper) {
        TableColumn<TableMaskColumnState, String> column = new TableColumn<>(title);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(blank(mapper.apply(cell.getValue()))));
        return column;
    }

    private String ruleOriginText(RuleOrigin ruleOrigin) {
        return switch (ruleOrigin) {
            case MANUAL -> "手工规则";
            case AUTO -> "自动匹配";
            case DEFAULT_ALLOW -> "默认可见";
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

    private String blank(String value) {
        return value == null ? "" : value;
    }
}
