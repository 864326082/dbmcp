# dbmcp

`dbmcp` 是一个面向中文团队的数据库脱敏与 MCP 配置桌面工具。

当前产品形态：

- Windows 优先的 JavaFX 桌面端
- Navicat 式三栏对象浏览
- SQL Server 按 `连接 -> 数据库 -> Schema -> 对象` 浏览，默认隐藏系统库/系统对象，可手动切换显示
- 按连接配置脱敏规则与自动敏感列识别
- 受控的 AI 只读 SQL 查询，查询结果沿用列级脱敏
- 导出可直接用于 AI IDE 的本地 MCP 配置
- 本地 stdio MCP server，供 IDE 按需拉起

## 当前支持的数据库

### 已完成代码接入

- SQL Server
- Oracle
- MySQL
- 达梦
- PostgreSQL
- KingbaseES
- MongoDB
- Redis

### 当前联调状态

- 已完成真实联调并可用于手工测试：
  - MySQL
  - SQL Server 兼容入口（Babelfish）
  - Oracle
  - 达梦
  - MongoDB
  - PostgreSQL
  - Redis
- 已完成代码接入和驱动集成，但本轮不以 live 验证作为阻塞项：
  - KingbaseES

说明：

- 产品在 UI 中仍只保留一个 `SQL Server` 类型，主支持目标是微软官方 SQL Server。
- 当前 `192.168.141.128:1433` 只是 Babelfish 兼容入口，用于联调和回归，不单独拆成新数据库类型。
- SQL Server 连接如果留空“数据库名”，左侧会先枚举当前账号可访问的数据库；如果填写数据库名，则固定只浏览该数据库。
- SQL Server 默认隐藏 `master / model / msdb / tempdb`、`sys / INFORMATION_SCHEMA / guest / db_*` 这类系统对象，可通过左侧“显示系统对象”开关临时查看。
- MongoDB 和 Redis 已按非关系型方式接入桌面端，但 MCP 工具层仍兼容现有 `load_schemas / load_tables / load_columns / preview_data` 合同。

## 非关系型映射约定

### MongoDB

- 桌面端：`数据库 -> 集合 -> 字段`
- MCP 兼容映射：
  - `schema = database`
  - `table = collection`
  - `column = flattened field path`
- 嵌套字段会拍平成点路径，例如 `contact.phone`
- 数组和嵌套对象统一转为紧凑 JSON 字符串进入预览和 MCP

### Redis

- 桌面端：`逻辑库 -> 键类型 -> 键`
- MCP 兼容映射：
  - `schema = db0 / db1 / ...`
  - `table = key`
  - `column = 键类型对应字段或合成列`
- 当前重点支持：
  - `STRING`
  - `HASH`
  - `LIST`
  - `SET`
  - `ZSET`

## 脱敏行为

当前脱敏策略已经切换为：

- 未命中任何规则时：默认可见
- 自动命中敏感列时：使用内置部分脱敏模板
- 手工规则始终优先

优先级：

- `手工规则 > 自动敏感模板 > 默认可见`

内置模板示例：

- 手机号：`13912346124 -> 139****6124`
- 邮箱：`8573217@example.com -> 85****7@e******.com`
- 文本里嵌入的多个邮箱也会逐个部分脱敏，并尽量保留域名首字和常见后缀层级
- 身份证、QQ、微信、地址也都有对应模板

## MCP 导出

当前导出目标：

- Kiro
- Cursor
- Trae
- Claude Code
- Codex

导出策略已按目标分别适配：

- Kiro：`mcpServers` JSON
- Cursor：`mcpServers` JSON，并显式带 `type: "stdio"`
- Trae：JSON 形态，并附带 `DBMCP_STDIO_OUTPUT_MODE=jsonl`
- Claude Code：`.mcp.json` 兼容形态，并显式带 `type: "stdio"`
- Codex：`config.toml` 片段

## MCP 只读 SQL 查询

dbmcp 支持让 AI 自己生成并执行受控的关系型数据库查询 SQL。首期支持 SQL Server、Oracle、MySQL、达梦、PostgreSQL 和 KingbaseES；MongoDB / Redis 继续使用现有元数据和预览工具。

新增工具：

- `validate_query_sql`：校验单条只读 `SELECT` / `WITH` 查询，并返回权限与限制状态。
- `execute_query_sql`：重新校验 SQL 和权限，绑定可选的 `?` 参数并返回脱敏结果。

查询默认关闭，需要同时打开：

- 桌面端全局开关 `允许 MCP 查询（全局）`
- 当前连接开关 `允许当前连接被 MCP 查询`

查询安全策略：

- 拒绝 DML、DDL、事务/权限命令、锁定语句、`SELECT INTO` 和多语句脚本。
- 默认最多返回 200 行、执行 10 秒、结果 1 MiB；硬上限分别为 1,000 行、30 秒、5 MiB。
- 可在“工具 -> MCP 查询安全设置”中调整全局上限，单次工具请求只能进一步缩小限制。
- JDBC 会启用只读连接和预编译参数；生产环境仍建议为连接配置数据库原生只读账号。
- JDBC 能追溯到源表/源列的结果会按“手工规则 > 自动敏感模板 > 默认可见”脱敏；无法追溯来源的表达式和派生列会返回安全遮罩。
- 查询审计只保存 SQL 摘要 hash、连接、耗时、行数、截断状态和脱敏错误信息，不保存原始 SQL、参数或结果。

## MCP 写入与 DDL

当前 MCP server 已支持受控的变更 SQL 能力，但默认关闭：

- 写入权限需要同时满足：
  - 桌面端全局开关 `允许 MCP 写入（全局）`
  - 当前连接开关 `允许当前连接被 MCP 写入`
- 一期仅开放关系型数据库写入：
  - SQL Server
  - Oracle
  - MySQL
  - 达梦
  - PostgreSQL
  - KingbaseES
- MongoDB / Redis 当前仍保持只读 MCP

当前新增 MCP 工具：

- `validate_change_sql`
- `execute_change_sql`

推荐工作流：

1. 先调用 `validate_change_sql`
2. 用返回的风险说明向用户解释影响
3. 如果是 DDL，必须先得到用户明确确认
4. 再调用 `execute_change_sql`

注意：

- DDL 必须传入 `confirmed=true` 才能执行
- 当前只放开保守白名单内的 DDL：
  - `CREATE TABLE / CREATE INDEX`
  - `ALTER TABLE ... ADD`
  - `ALTER TABLE ... DROP`
  - `DROP TABLE / DROP VIEW / DROP INDEX`
  - `TRUNCATE TABLE`
  - `RENAME TABLE / RENAME VIEW / RENAME INDEX`
- `CREATE VIEW ... AS SELECT`、`CREATE TABLE ... AS SELECT` 这类带查询体的 DDL 会被拒绝，避免通过新对象绕过现有脱敏规则
- 导出的 MCP 配置不会绕过桌面端写入开关
- 本地会记录写入审计，但只保存规范化 SQL 的摘要 hash，不保存原始 SQL 文本

## 2026-03-21 手工复测样本

当前保留的 release-style 样本对象如下：

- MySQL：`appdb.DBMCP_UI_PREVIEW_SAMPLE`
- SQL Server 兼容入口（Babelfish）：`master.dbo.DBMCP_UI_PREVIEW_SAMPLE`
- Oracle：`DBMCP.DBMCP_UI_PREVIEW_SAMPLE`
- 达梦：`SYSDBA.DBMCP_UI_PREVIEW_SAMPLE`
- MongoDB：`appdb.dbmcp_ui_preview_sample`
- Redis：
  - `db0:dbmcp_ui_preview_string`
  - `db0:dbmcp_ui_preview_hash`
  - `db0:dbmcp_ui_preview_list`
  - `db0:dbmcp_ui_preview_set`
  - `db0:dbmcp_ui_preview_zset`
- PostgreSQL 计划样本表：`public.dbmcp_ui_preview_sample`

统一敏感字段语义：

- `PHONE_NO`
- `EMAIL`
- `ID_CARD_NO`
- `QQ_NO`
- `WECHAT_ID`
- `CONTACT_ADDRESS`

## 运行环境

- JDK 21
- Maven 3.9.14
- JavaFX

JDK 路径：

```powershell
$env:JAVA_HOME='D:\Program Files\Eclipse Adoptium\jdk-21.0.10.7-hotspot'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
```

Maven 路径：

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -version
```

## 启动

启动桌面端：

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -f D:\CodexsProjects\dbmcp\pom.xml javafx:run
```

构建后的无控制台桌面启动器：

```powershell
D:\CodexsProjects\dbmcp\target\dbmcp.cmd
```

启动 MCP server：

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -q -f D:\CodexsProjects\dbmcp\pom.xml exec:java -Dexec.mainClass=cn.dbmcp.Main -Dexec.args="mcp"
```

## 维护与验证命令

编译：

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile
```

生成/刷新本地启动器：

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -q -DskipTests compile
```

完整测试：

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile resources:testResources compiler:testCompile surefire:test
```

刷新本地 launcher 运行时依赖：

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -q dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=target/lib
```

桌面快烟测：

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -q "-Dtest=cn.dbmcp.ui.MainWindowSmokeTest" test
```

可选 live UI 测试：

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -q "-Dtest=cn.dbmcp.ui.MainWindowLiveDbClickFlowTest" "-Ddbmcp.liveUiTest=true" test
```

MongoDB 冒烟：

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -q -Dexec.mainClass=cn.dbmcp.tools.ConnectionSmokeMain -Dexec.args="--dbType MONGODB --host 192.168.141.128 --port 27017 --database appdb --table dbmcp_ui_preview_sample" exec:java
```

全量样本播种：

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -q -Dexec.mainClass=cn.dbmcp.tools.SeedSupportedDbSamplesMain exec:java
```

发版前手工验收清单：

- [ReleaseChecklist.md](D:/CodexsProjects/dbmcp/ReleaseChecklist.md)

## 已知注意点

- 如果桌面程序或 IDE 正在占用 `target/lib` 中的 jar，Windows 下 Maven 可能在运行时依赖复制阶段报文件锁错误；先关闭桌面程序和相关 MCP 进程再重试。
- `javafx:run` 和直接 `java.exe -cp ... cn.dbmcp.Main` 都属于开发态启动方式，会带控制台窗口；发版或日常手工启动桌面端时，优先使用 `target\dbmcp.cmd`，它会走 `javaw.exe`。
- `target\dbmcp.cmd` 和 `target\dbmcp-mcp.cmd` 是在 Maven `compile` 生命周期里生成的；如果你只跑 `compiler:compile`，代码会编译，但启动脚本不一定会刷新。
- 当前 VM 只有 2.6 GiB 内存，同时保留 MySQL / Babelfish / Oracle / PostgreSQL / Redis 容器容易把内存和 swap 吃满。需要验证 PostgreSQL / Redis 时，先停掉 `dbmcp-mysql`、`dbmcp-babelfish`、`dbmcp-oracle`，再启动 `dbmcp-postgres` 和 `dbmcp-redis`。
- KingbaseES 这轮已经完成代码接入和驱动集成，但没有把 license 相关的 live 部署作为发版阻塞项。
- Trae CN 需要 `DBMCP_STDIO_OUTPUT_MODE=jsonl`，导出配置已经自动附带该环境变量。

## Windows Installer Release

The primary employee-facing release artifact is now a Windows `.msi`, not the raw `target\` launchers.

Build the app-image first when you want to validate the packaging path without WiX:

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -q -Pwindows-installer -DskipTests -Ddbmcp.skip.msi=true package
```

Build the final installer on a WiX-enabled machine:

```powershell
D:\apache-maven-3.9.14\bin\mvn.cmd -q -Pwindows-installer -DskipTests package
```

Expected release output:
- `D:\CodexProjects\dbmcp\target\installer\dbmcp-0.1.5.msi`

Notes:
- the installer embeds Java 21 and does not rely on an employee-managed JRE
- the installer now defaults to a per-user Windows install, so it does not require administrator elevation
- installed desktop builds should start from the Start menu entry for `dbmcp`
- installed MCP exports should prefer the packaged `dbmcp-mcp.exe`
- `target\dbmcp.cmd` and `target\dbmcp-mcp.cmd` remain development-time launchers
- the current release artifact on this machine is `D:\CodexProjects\dbmcp\target\installer\dbmcp-0.1.5.msi`
- the current verified per-user install target is `C:\Users\LeeTo\AppData\Local\dbmcp`

Automatic masking additions in the current build:
- name-like columns only auto-match within configured scope rules; the default `NAME` scope is `BIZ_*`.`name` and `SYS_USER`.`name`
- password-like columns such as `password`, `pwd`, `登录密码` now default to fixed `******`
- account identifier columns such as `account`, `employee_no`, `zgh`, `职工号` now use a dedicated partial-mask template


## 0.1.3 名称类自动脱敏范围化

`NAME` 类在 `0.1.3` 的默认策略会进一步收紧为“仅在范围规则命中时自动识别”。当前默认范围规则是：

- `table=BIZ_*;column=name`
- `table=SYS_USER;column=name`

范围规则使用大小写不敏感的 `*` 通配符，空值表示不限。业务如果还有其他命名约定，仍然可以通过全局敏感关键词和范围规则继续扩展。

这意味着名称类不再默认全局命中 `project_name`、`paper_title` 这类列；如果你希望它们脱敏，需要显式补充对应的范围规则。

## License

本项目采用 [MIT License](LICENSE) 开源。
