# Release Checklist

最后更新：2026-03-25

这份清单用于 `dbmcp` 发版前的最短人工验收。

## 1. 构建与测试

先设置 JDK：

```powershell
$env:JAVA_HOME='D:\Program Files\Eclipse Adoptium\jdk-21.0.10.7-hotspot'
$env:Path="$env:JAVA_HOME\bin;C:\Users\LeeTo\AppData\Local\dbmcp-tools\wix314-bin;$env:Path"
```

编译：

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -q -DskipTests compile
```

完整测试：

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -q test
```

可选：真实数据库 JavaFX 点击流回归：

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -q "-Dtest=cn.dbmcp.ui.MainWindowLiveDbClickFlowTest" "-Ddbmcp.liveUiTest=true" test
```

补充 `dbmcp.liveUi*` 参数时，优先参考 `vm上面安装的数据库.md`。

打安装包：

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -q -Pwindows-installer -DskipTests package
```

安装包产物：
- `D:\CodexsProjects\dbmcp\target\installer\dbmcp-0.1.4.msi`

## 2. 安装版验收

建议使用当前用户安装，并保留目录选择。

推荐安装到：
- `D:\dbmcp`

安装后确认：
- 开始菜单可以启动 `dbmcp`
- 如果安装时选择了创建桌面快捷方式，桌面会出现 `dbmcp`，且不会出现 `dbmcp-mcp`
- 桌面启动没有黑色控制台窗口
- 安装目录同时包含 `dbmcp.exe` 和 `dbmcp-mcp.exe`
- 导出的 MCP 配置优先引用安装目录里的 `dbmcp-mcp.exe`

## 3. 数据库手工验收对象

关系型：
- MySQL：`appdb.DBMCP_UI_PREVIEW_SAMPLE`
- SQL Server 兼容入口：`master.dbo.DBMCP_UI_PREVIEW_SAMPLE`
- Oracle：`DBMCP.DBMCP_UI_PREVIEW_SAMPLE`
- 达梦：`SYSDBA.DBMCP_UI_PREVIEW_SAMPLE`
- PostgreSQL：`public.dbmcp_ui_preview_sample`

非关系型：
- MongoDB：`appdb.dbmcp_ui_preview_sample`
- Redis：
  - `db0:dbmcp_ui_preview_hash`
  - `db0:dbmcp_ui_preview_string`
  - `db0:dbmcp_ui_preview_list`
  - `db0:dbmcp_ui_preview_set`
  - `db0:dbmcp_ui_preview_zset`

## 4. 桌面端手工检查

每个数据库至少走一遍：
1. 新建连接
2. 确认数据库类型切换后，端口和提示文案会联动
3. 测试连接成功且弹窗不关闭
4. 保存连接
5. 左侧导航树展开到对象
6. 双击打开对象详情
7. 查看右侧规则编辑区
8. 查看底部预览数据

额外检查点：
- 自动敏感列回显正常
- `BIZ_*`.`name` 和 `SYS_USER`.`name` 默认自动脱敏，而未命中范围规则的名称类列保持默认可见
- SQL Server 留空“数据库名”时，左侧先出现业务数据库节点，而不是直接刷出 `master/sys/db_*`
- SQL Server 默认不显示 `master / model / msdb / tempdb` 和 `sys / INFORMATION_SCHEMA / guest / db_*`；勾选“显示系统对象”后才出现
- SQL Server 如果连接里已填写数据库名，左侧只显示该数据库一个节点，不再扫描整机数据库
- Oracle / 达梦 的 `CLOB` 预览列显示真实文本内容，而不是 `oracle.sql.CLOB@...` 或驱动对象引用
- 邮箱类字段显示新的部分脱敏形态，例如 `8573217@example.com -> 85****7@e******.com`
- 文本中如果嵌有多个邮箱片段，会逐个部分脱敏，而不是只处理整段值里的第一个标准邮箱
- 密码类字段固定显示 `******`
- 账号标识类字段按“保留首尾”脱敏
- 手工规则保存后预览立即刷新
- Redis 对象列表达到扫描上限时，摘要区出现截断提示

## 5. MCP 验收

重点检查这些目标：
- Trae
- Cursor
- Claude Code
- Codex

检查点：
- Trae 导出包含 `DBMCP_STDIO_OUTPUT_MODE=jsonl`
- Codex 导出是 TOML，不是 JSON
- 安装版导出命令指向安装目录内的 `dbmcp-mcp.exe`
- 不依赖 Maven 路径
- 桌面端默认关闭 MCP 写入；只有同时开启“允许 MCP 写入（全局）”和“允许当前连接被 MCP 写入”后，变更 SQL 才允许执行
- 先调用 `validate_change_sql`，确认会返回风险说明、权限状态、`requiresConfirmation`
- DDL 在未传 `confirmed=true` 时会被 `execute_change_sql` 拒绝
- `CREATE VIEW ... AS SELECT`、`CREATE TABLE ... AS SELECT` 这类带查询体的 DDL 会被拒绝
- 保守白名单外的 DDL（例如 `CREATE FUNCTION`、`DROP SCHEMA`）会被 `validate_change_sql` 拒绝
- 至少用一个临时表走通一次 `CREATE -> INSERT -> UPDATE/DELETE -> DROP`
- `mcp_write_audit` 中只记录 SQL hash 和元数据，不保存原始 SQL 文本
- 可选：运行 opt-in 的 `MainWindowLiveDbClickFlowTest`，它已经覆盖 PostgreSQL 连接信息区里的两个 MCP 写入开关、`validate_change_sql` / `confirmed=true` 提示、导出弹窗提示文案，以及对象预览和手工规则刷新

## 6. 当前发版结果

当前已重新构建的安装包：
- `D:\CodexsProjects\dbmcp\target\installer\dbmcp-0.1.4.msi`
- SHA256: `1775BA77F6781889B4EFDC9C5B28A7E3453277B994779A57DD199BD4DC99F0A8`

当前应优先验收的版本：
- `0.1.4`

当前安装验证目录：
- `D:\dbmcp`
