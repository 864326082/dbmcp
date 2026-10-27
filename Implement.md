<!-- Managed by $project-memory-bootstrap -->
# Implement.md

### 2026-10-27 - publish 0.1.5 to GitHub

- Compared live GitHub master (`3d0007d`) and latest release (`0.1.4`) with local master (`f8c79c3`): two unpublished commits, 32 changed files, 2,285 insertions and 38 deletions.
- Re-ran `mvn -o -q test` with JDK `D:\Program Files\jdk-21.0.10+7` and Maven `D:\Program Files\apache-maven-3.8.4`: 125 tests, 3 JavaFX failures, 1 skipped. The maintainer explicitly requested publication despite the unresolved failures based on local usage.
- Used GitHub CLI device login and the existing local proxy to push master and tag `0.1.5`, upload the existing MSI, and publish a normal release. No source changes were made for publication.
- Verified public release status, uploaded asset size (101,765,704 bytes), and GitHub SHA256 `7CF64AE25E805AF9805737BF7F323FB2D5D77BAECBE33EC279BC321AC21D5AF9` against the local MSI.
- Release notes disclose the current GUI test failures and outstanding live query/manual settings verification. Nine unrelated untracked Codex files were left untouched.
- Release: https://github.com/864326082/dbmcp/releases/tag/0.1.5; release tag commit: `f8c79c3`.

Last updated: 2026-07-31

## Current Implementation Map

- `pom.xml`: Maven build, JavaFX plugin, test plugin, JDBC/non-JDBC client dependencies, and local MCP launcher generation
- `src/main/java/cn/dbmcp/app`: entrypoint wiring and shared `AppContext`
- `src/main/java/cn/dbmcp/config`: app paths and persisted app settings
- `0.1.3` scoped `NAME` auto-masking: scope-rule model, persisted settings, non-destructive keyword editor save flow, and regression coverage
- `src/main/java/cn/dbmcp/core/adapter`: draft-routed adapters for SQL Server, Oracle, MySQL, Dameng, PostgreSQL, KingbaseES, MongoDB, and Redis
- `src/main/java/cn/dbmcp/core/model`: domain records and enums
- `src/main/java/cn/dbmcp/core/service`: connection routing/validation, metadata loading, masked query execution, masking, crypto, export services
- `src/main/java/cn/dbmcp/core/store`: SQLite persistence
- `src/main/java/cn/dbmcp/ui`: JavaFX main window shell
- `src/main/java/cn/dbmcp/mcp`: stdio JSON-RPC MCP server
- `src/main/java/cn/dbmcp/tools`: CLI maintenance/smoke helpers
- `src/main/resources/cn/dbmcp/ui/app.css`: desktop styling
- `src/test/java/cn/dbmcp`: repository and masking tests

## 2026-07-31 AI SQL Query MCP

- Added `SqlQueryAnalyzer`, `QueryService`, `QueryLimits`, `SqlQueryAnalysis`, `QueryColumn`, `QueryResult`, and `McpQueryAudit` for bounded relational read queries.
- `DatabaseAdapter` now exposes optional read-query support; `AbstractJdbcAdapter` executes prepared read-only statements with `setReadOnly`, row limits, query timeout, source-column metadata, and result-size truncation.
- `MaskingService.applyQueryMasking` uses JDBC source provenance for direct/aliased columns and hides values from untraceable expressions with `[已隐藏：无法确认来源]`.
- `AppSettings` / `SQLiteProfileRepository` persist independent global query enablement and 200-row / 10-second / 1 MiB default limits; `profile_mcp_configs` stores the per-profile query gate and `mcp_query_audit` stores metadata-only query audit rows.
- `McpJsonRpcServer` exposes `validate_query_sql` and `execute_query_sql`; the server re-reads persisted query gates on every call and never stores raw query SQL or parameters.
- `NavicatWorkspaceWindow` exposes global/profile query checkboxes, a Tools-menu query safety settings dialog, current effective limits, and updated MCP help text.
- New regression coverage includes `SqlQueryAnalyzerTest`, `QueryServiceTest`, query masking tests, SQLite settings/audit tests, MCP permission/tool-schema tests, and JavaFX query-toggle coverage.

## Durable Notes

- The project is implemented as a Java 21 + JavaFX + Maven application.
- MCP transport uses a local stdio JSON-RPC server so IDEs can launch it as a process.
- This workstation uses Maven at `D:\Program Files\apache-maven-3.8.4\bin\mvn.cmd` and JDK 21 at `D:\Program Files\jdk-21.0.10+7`; the older bootstrap paths are not present here.
- `SQLiteProfileRepository` enables SQLite foreign keys per connection, preserves existing encrypted passwords on blank-password updates, and falls back safely when persisted app settings are malformed.
- `AppPaths` now supports a test-oriented `dbmcp.userDataDir` system property so UI smoke tests can isolate dbmcp state without redirecting the whole `user.home`.
- `MainWindow` is now a thin wrapper around `NavicatWorkspaceWindow`.
- `NavicatWorkspaceWindow` is the current desktop shell: a Navicat-style three-pane workflow with a left navigation tree, center object workspace, and right information pane.
- `ConnectionEditorDialog`, `NavigationEntry`, `TableDetailView`, and `TableWorkspaceContext` split key desktop responsibilities out of the shell so the UI is no longer one giant tabbed form.
- `ConnectionEditorDialog` now uses per-`DbType` form metadata for adaptive labels/prompts and smart default replacement: ports follow the selected engine unless the user already typed a custom value, and SQL Server can auto-suggest `dbo` without overwriting manually edited schema text.
- `NavicatWorkspaceWindow` now treats SQL Server as catalog-aware navigation: `CONNECTION -> CATALOG -> SCHEMA -> CATEGORY -> OBJECT`, while the other engines keep the existing single-database tree shape for this release.
- `NavigationEntry` ids now include `catalogName` for schema/category/object nodes, which avoids selector and cache collisions when multiple SQL Server databases each contain `dbo`.
- `AppSettings` / `SQLiteProfileRepository` now persist `navigation.show_system_objects`; the left navigation pane exposes a global “显示系统对象” checkbox that immediately reloads the tree.
- SQL Server catalog browsing defaults to business-first filtering: `master/model/msdb/tempdb` and `sys/INFORMATION_SCHEMA/guest/db_*` are hidden unless the user opts in to show system objects.
- `DbType` now carries connection-form metadata and backend semantics for eight engines, including whether `Schema` is visible, whether username/password are required, and the desktop terms for schema/object/field.
- `DatabaseAdapter` is now `ConnectionDraft`-centric instead of `java.sql.Connection`-centric, so JDBC engines, MongoDB, and Redis all sit behind one metadata/masking path.
- `ConnectionService` now owns database-type-aware validation and default schema resolution; MongoDB and Redis no longer need fake usernames to pass validation.
- `DatabaseAdapterFactory` now registers PostgreSQL, KingbaseES, MongoDB, and Redis beside the original relational adapters.
- The desktop workflow is now table-centric: double-clicking a Schema loads objects into the center workspace, and double-clicking a table opens a closable detail tab with column-state grid, right-side rule editor, and masked preview rows.
- `NavicatWorkspaceWindow` now builds category trees dynamically by `DbType`, so MongoDB exposes `集合`, Redis exposes key-type categories, and relational engines keep `表 / 视图`.
- `TableDetailView` is now backend-aware for field terminology while still reusing one detail surface for relational and non-relational previews.
- Automatic sensitive-column matches are now echoed per column inside the table detail, including matched keyword, rule origin, effective rule, and sample masked value.
- The right information pane now carries both connection-level MCP export/configuration and column-level rule editing, including “固化为手工规则” for automatic matches.
- `MainWindowSmokeTest` now preloads a profile, verifies the navigation tree plus connection information pane, toggles automatic sensitive masking, checks MCP export preview generation, and closes the window.
- `MainWindowLiveDbClickFlowTest` is an opt-in live-DB UI test that walks the new three-pane workflow, opens a real table tab, verifies automatic matches, saves a manual rule, and checks preview refresh against `SYSDBA.DBMCP_UI_PREVIEW_SAMPLE`.
- `JavaFxRobotTestSupport` centralizes toolkit startup, non-exiting JavaFX test behavior, Robot clicks, tab-header clicks, and FX-thread waiting for the desktop UI tests.
- `JavaFxRobotTestSupport` now looks up selectors across all showing JavaFX windows, which keeps tests usable when connection editing is shown in a dialog window.
- `JavaFxRobotTestSupport.clickAndType()` now clicks the target control and then writes directly into the looked-up `TextInputControl`, which is more stable on the current Windows input-method setup than relying on transient focus ownership.
- `NavicatWorkspaceWindow` now drives both the center object pane and the left-tree `表` / `视图` categories from the same schema-object cache, so the category nodes can switch cleanly between loading, empty, failure, and populated states.
- `NavicatWorkspaceWindow` now prefetches schema objects when a schema node expands and also syncs left-tree expansion when the center object pane opens a schema, which fixed the remaining manual left-tree `加载中...` stall that the earlier cache-based tests did not catch.
- The right information pane now keeps MCP export compact and pushes the full JSON into a popup preview dialog; the inline right-pane `TextArea` export preview is gone.
- The shell now uses the native Windows title-bar close button plus the menu `退出`; the temporary custom red in-app close button was removed.
- `JavaFxRobotTestSupport.closeWindowContaining()` closes popup dialog windows by selector, which is more stable than Robot-clicking modal dialog buttons shown via `showAndWait()`.
- `SensitiveColumnSettings` stores the global keyword list in `app_settings`, while `profile_sensitive_mask_configs` stores the per-connection enable flag; automatic matches remain in-memory only and do not write synthetic rows into `mask_rules`.
- `SensitiveScopeRule` now models case-insensitive `database/schema/table/column` wildcard rules, and `SensitiveColumnSettings` persists both scoped-only types and scope-rule lists alongside the grouped keyword JSON.
- `SensitiveColumnMatcher`, `MaskingService`, `TableMaskColumnState`, `TableDetailView`, and the right-side column inspector now surface the matched scope rule when a scoped automatic match succeeds.
- `NavicatWorkspaceWindow` now keeps the sensitive-keyword dialog open on invalid scope-rule input; the save action validates first and only closes the dialog after a successful asynchronous settings update.
- `SensitiveColumnMatcher` handles Chinese aliases, English aliases, snake_case, camelCase, and short-token matching (`qq` / `wx`) without broad substring false positives.
- `SensitiveColumnSettings` now persists grouped keyword JSON by `SensitiveType` under `sensitive.column.category_keywords`, keeps uncategorized leftovers visible during migration, and rejects saving until the leftovers are assigned or removed.
- `MaskTemplateEngine` now powers typed partial masking (`PHONE_CN`, `EMAIL_BASIC`, `ID_CARD_CN`, `QQ_BASIC`, `WECHAT_BASIC`, `ADDRESS_BASIC`) so automatic sensitive matches preserve recognizable shape instead of always collapsing to `******`.
- `EMAIL_BASIC` now uses fragment-aware masking: it can replace email snippets inside longer text, keeps local separators, fully masks `+tag` suffixes, and preserves a recognizable domain lead plus common suffix layers such as `com.cn` / `co.uk`.
- `MaskTemplateEngine` now also covers `NAME_EDGE` and `ACCOUNT_EDGE`, while password-like fields intentionally use `MASK_FIXED + ******` instead of a partial template.
- `SensitiveColumnMatcher` now treats `NAME`, `PASSWORD`, and `ACCOUNT_ID` as stricter ASCII categories: it matches exact names, trailing tokens, or token sequences, which keeps `project_name`, `login_password`, and `employee_no` working without falsely catching `filename`, `password_hint`, or `account_status`.
- The masking priority is now `manual rule > automatic sensitive template > default visible`; unmatched columns stay visible and flow through both the desktop preview and MCP `preview_data`.
- `AbstractJdbcAdapter` now materializes JDBC preview LOBs (`CLOB`, `BLOB`, `SQLXML`) while the `ResultSet` is still open, and `MaskingService` keeps a second normalization fallback so Oracle / 达梦 `CLOB` preview values do not degrade into driver object references after the connection closes.
- `MaskingService` now normalizes preview values into plain serializable scalars before they enter `PreviewData`, so driver-specific JDBC objects such as Oracle `oracle.sql.TIMESTAMP` or residual LOB wrappers do not leak into MCP JSON serialization.
- `MaskingService` also canonicalizes preview-row keys against loaded column metadata, which fixed SQL Server/Babelfish preview rows that came back with upper-case field names while the UI expected lower-case names.
- `SQLiteProfileRepository` now migrates `mask_rules.mask_template` additively and still reads the legacy flat sensitive-keyword setting during migration.
- `SQLiteProfileRepository` now persists blank usernames as empty strings for MongoDB and Redis without requiring a schema migration on `connection_profiles.username`.
- `TableDetailView` now sizes preview columns from the header plus sampled row content and uses horizontal scrolling instead of constrained full-width stretching, which prevents short leading columns such as `ID` from swallowing most of the preview pane.
- `McpJsonRpcServer` now supports a compatibility output mode via `DBMCP_STDIO_OUTPUT_MODE=jsonl` (or `-Ddbmcp.stdioOutputMode=jsonl` in tests); this exists because Trae CN in the current environment parses stdout as line-delimited JSON instead of MCP `Content-Length` frames.
- `ExportService` now emits target-specific MCP config shapes instead of reusing one generic JSON blob for every IDE: Kiro stays on plain `mcpServers` JSON, Cursor and Claude Code add `type: "stdio"`, Codex exports TOML for `config.toml`, and all exported stdio targets now inject `DBMCP_STDIO_OUTPUT_MODE=jsonl`.
- `McpJsonRpcServer` supports `initialize`, `shutdown`, `tools/list`, and `tools/call` over Content-Length framed JSON-RPC.
- Exported MCP configs set `DBMCP_PROFILE_ID`; the MCP server now treats that env var as the default profile id when tool calls omit `profileId`.
- `IdeTarget` and the desktop/MCP export flow now include `TRAE`, which reuses the existing `mcpServers` payload shape and suggests `trae-mcp.json`.
- Dameng JDBC is bundled through Maven as `com.dameng:DmJdbcDriver18:8.1.3.140`.
- In the current validated VM environment, Dameng metadata browsing works when the connection leaves the database/service field blank.
- `ConnectionSmokeMain` provides a maintainers-only CLI for validating JDBC connectivity and basic metadata traversal without going through the UI.
- `ConnectionSmokeMain` now also covers MongoDB and Redis through the same draft-routed adapter interface.
- `SeedLiveUiDataMain` provides a maintainers-only CLI for creating and retaining a Dameng sample table (`SYSDBA.DBMCP_UI_PREVIEW_SAMPLE`) with three rows used by both automated UI preview checks and later manual release testing.
- `SeedSupportedDbSamplesMain` now seeds relational sample tables, MongoDB sample documents, and Redis sample keys from one shared business-style sample payload.
- `McpJsonRpcServerTest` now covers framed JSON-RPC handling, tool schema shape, `list_profiles`, and `export_mcp_config`.
- `ExportService` now prefers a generated `target/dbmcp-mcp.cmd` launcher when `target/classes` and `target/lib/*.jar` exist, and falls back to the Maven exec command otherwise.
- `maven-dependency-plugin` copies runtime dependencies into `target/lib` during the compile phase so the local launcher can run without Maven.
- `maven-antrun-plugin` generates `target/dbmcp-mcp.cmd` during compile so the local launcher exists before the user opens the export flow.
- `maven-antrun-plugin` now also generates `target/dbmcp.cmd` during compile so the desktop app has a GUI launcher that uses `javaw.exe` instead of keeping an attached console window open.
- The `windows-installer` packaging flow now relies on both `--win-shortcut` and `--win-shortcut-prompt` for the main launcher; `--win-shortcut-prompt` alone did not emit a desktop shortcut in the generated MSI.
- The `dbmcp-mcp` add-launcher properties now explicitly set `win-shortcut=false` and `win-menu=false` so the auxiliary MCP executable does not create desktop or Start menu shortcuts.
- `LocalLauncherSmokeTest` verifies the generated launcher can perform an actual MCP handshake on Windows.
- The publishable Git history should remain source-only. Build output under `target/` belongs in local validation or GitHub Release assets, not in normal commits.
- Codex should decide whether to use subagents based on task complexity, coupling, and parallelizable slices, and should avoid splitting tightly coupled work just because subagents are available.

### 2026-03-23 - SQL Server Navicat-style browse correction

- Goal: make SQL Server browsing behave closer to Navicat so users see business databases first instead of system schemas/roles.
- Files touched: `src/main/java/cn/dbmcp/config/AppSettings.java`, `src/main/java/cn/dbmcp/core/adapter/DatabaseAdapter.java`, `src/main/java/cn/dbmcp/core/adapter/AbstractJdbcAdapter.java`, `src/main/java/cn/dbmcp/core/adapter/SqlServerAdapter.java`, `src/main/java/cn/dbmcp/core/model/TableMaskOverview.java`, `src/main/java/cn/dbmcp/core/service/MetadataService.java`, `src/main/java/cn/dbmcp/core/service/MaskingService.java`, `src/main/java/cn/dbmcp/core/store/SQLiteProfileRepository.java`, `src/main/java/cn/dbmcp/ui/ConnectionEditorDialog.java`, `src/main/java/cn/dbmcp/ui/NavicatWorkspaceWindow.java`, `src/main/java/cn/dbmcp/ui/NavigationEntry.java`, `src/main/java/cn/dbmcp/ui/TableDetailView.java`, `src/main/java/cn/dbmcp/ui/TableWorkspaceContext.java`, `src/test/java/cn/dbmcp/core/service/MetadataServiceTest.java`, `src/test/java/cn/dbmcp/core/store/SQLiteProfileRepositoryTest.java`, `src/test/java/cn/dbmcp/ui/ConnectionEditorDialogTest.java`, `src/test/java/cn/dbmcp/ui/MainWindowLiveDbClickFlowTest.java`, `src/test/java/cn/dbmcp/ui/MainWindowSmokeTest.java`, `src/test/java/cn/dbmcp/ui/NavicatWorkspaceWindowStateTest.java`, `README.md`, `ReleaseChecklist.md`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: add catalog-aware navigation only for SQL Server in this round; keep MCP contract unchanged; hide system catalogs/schemas by default behind a global persisted toggle; use blank SQL Server database names to browse accessible catalogs first, while fixed database names stay single-database.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q -DskipTests test-compile`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q "-Dtest=cn.dbmcp.core.store.SQLiteProfileRepositoryTest,cn.dbmcp.core.service.MetadataServiceTest,cn.dbmcp.ui.ConnectionEditorDialogTest,cn.dbmcp.ui.NavicatWorkspaceWindowStateTest,cn.dbmcp.ui.MainWindowSmokeTest,cn.dbmcp.ui.MainWindowLiveDbClickFlowTest" test`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q test`.
- Follow-up: manually smoke a real SQL Server connection on another machine to confirm business库列表、系统对象开关、以及 fixed-db 单库浏览体验和 Navicat 预期一致。

### 2026-03-23 - Oracle / Dameng CLOB preview materialization

- Goal: stop Oracle and 达梦 `CLOB` fields from showing driver object ids in the desktop preview.
- Files touched: `src/main/java/cn/dbmcp/core/adapter/AbstractJdbcAdapter.java`, `src/main/java/cn/dbmcp/core/service/MaskingService.java`, `src/test/java/cn/dbmcp/core/service/MaskingServiceTest.java`, `ReleaseChecklist.md`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: materialize JDBC LOB values early in `AbstractJdbcAdapter.previewRows()` while the result set is still open, and keep `MaskingService` as a second normalization guard for leftover `Clob` / `Blob` / `SQLXML` values.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q "-Dtest=cn.dbmcp.core.service.MaskingServiceTest,cn.dbmcp.core.adapter.AdapterBehaviorTest,cn.dbmcp.ui.MainWindowLiveDbClickFlowTest,cn.dbmcp.ui.MainWindowSmokeTest" test`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q test`.
- Follow-up: manually verify one Oracle table and one 达梦 table containing `CLOB` columns from the installed `0.1.3` build.

### 2026-03-21 - PostgreSQL / KingbaseES / MongoDB / Redis support expansion

- Goal: Expand `dbmcp` from the original four engines to eight engines while keeping one desktop shell and one MCP contract.
- Files touched: `pom.xml`, `src/main/java/cn/dbmcp/core/model/DbType.java`, `src/main/java/cn/dbmcp/core/adapter/DatabaseAdapter.java`, `src/main/java/cn/dbmcp/core/adapter/AbstractJdbcAdapter.java`, `src/main/java/cn/dbmcp/core/adapter/DatabaseAdapterFactory.java`, `src/main/java/cn/dbmcp/core/adapter/PostgresqlAdapter.java`, `src/main/java/cn/dbmcp/core/adapter/KingbaseEsAdapter.java`, `src/main/java/cn/dbmcp/core/adapter/MongoDbAdapter.java`, `src/main/java/cn/dbmcp/core/adapter/RedisAdapter.java`, `src/main/java/cn/dbmcp/core/service/ConnectionService.java`, `src/main/java/cn/dbmcp/core/service/MetadataService.java`, `src/main/java/cn/dbmcp/core/store/SQLiteProfileRepository.java`, `src/main/java/cn/dbmcp/ui/ConnectionEditorDialog.java`, `src/main/java/cn/dbmcp/ui/NavicatWorkspaceWindow.java`, `src/main/java/cn/dbmcp/ui/TableDetailView.java`, `src/main/java/cn/dbmcp/tools/ConnectionSmokeMain.java`, `src/main/java/cn/dbmcp/tools/SeedSupportedDbSamplesMain.java`, `src/test/java/cn/dbmcp/core/adapter/AdapterBehaviorTest.java`, `src/test/java/cn/dbmcp/core/adapter/MongoDbAdapterTest.java`, `src/test/java/cn/dbmcp/core/service/ConnectionServiceTest.java`, `src/test/java/cn/dbmcp/core/service/MetadataServiceTest.java`, `src/test/java/cn/dbmcp/ui/ConnectionEditorDialogTest.java`, `src/test/java/cn/dbmcp/ui/NavicatWorkspaceWindowStateTest.java`, `src/test/java/cn/dbmcp/ui/MainWindowSmokeTest.java`, `README.md`, `vm上面安装的数据库.md`, `Prompt.md`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: Keep one `DatabaseAdapter` contract and one MCP contract instead of building a second non-relational service stack; map MongoDB and Redis into the existing `load_schemas / load_tables / load_columns / preview_data` surface; keep KingbaseES code-complete without blocking on live deployment.
- Validation: `mvn -q resources:resources compiler:compile`, `mvn -q resources:resources compiler:compile resources:testResources compiler:testCompile surefire:test`, `mvn -q dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=target/lib`, `mvn -q -Dexec.mainClass=cn.dbmcp.tools.SeedSupportedDbSamplesMain exec:java`, `mvn -q -Dexec.mainClass=cn.dbmcp.tools.ConnectionSmokeMain -Dexec.args="--dbType MONGODB --host 192.168.141.128 --port 27017 --database appdb --table dbmcp_ui_preview_sample" exec:java`, `mvn -q -Dexec.mainClass=cn.dbmcp.tools.SeedSupportedDbSamplesMain -Dexec.args="--dbType POSTGRESQL" exec:java`, `mvn -q -Dexec.mainClass=cn.dbmcp.tools.SeedSupportedDbSamplesMain -Dexec.args="--dbType REDIS" exec:java`, `mvn -q -Dexec.mainClass=cn.dbmcp.tools.ConnectionSmokeMain -Dexec.args="--dbType POSTGRESQL --host 192.168.141.128 --port 5432 --database appdb --schema public --username dbmcp --password dbmcp123 --table dbmcp_ui_preview_sample" exec:java`, `mvn -q -Dexec.mainClass=cn.dbmcp.tools.ConnectionSmokeMain -Dexec.args="--dbType REDIS --host 192.168.141.128 --port 6379 --database 0 --password dbmcp123 --table dbmcp_ui_preview_hash" exec:java`, plus workstation `Test-NetConnection` checks confirming `5432` and `6379` became reachable after the container switch.
- Follow-up: Manual desktop verification is still needed for PostgreSQL and Redis. The VM cannot keep every database container running comfortably at once, so future manual smoke passes need to choose and switch the active engine set.

### 2026-03-21 - GUI launcher without attached console

- Goal: Remove the persistent black console window from normal desktop startup while preserving the console-based MCP launcher.
- Files touched: `pom.xml`, `src/test/java/cn/dbmcp/core/service/LocalLauncherSmokeTest.java`, `README.md`, `Documentation.md`, `Implement.md`, `ReleaseChecklist.md`.
- Key decisions: Keep MCP on `target/dbmcp-mcp.cmd` with `java.exe`; add a separate desktop launcher `target/dbmcp.cmd` that uses `javaw.exe` and `start ""` so closing a console window no longer tears down the JavaFX app.
- Validation: `mvn -q resources:resources compiler:compile`, `mvn -q resources:resources compiler:compile resources:testResources compiler:testCompile surefire:test`.
- Follow-up: For release packaging and manual startup, prefer `target/dbmcp.cmd` instead of `javafx:run` or direct `java.exe -cp ... cn.dbmcp.Main`.
- Note: the launcher files are generated by the Maven `compile` lifecycle (`mvn compile` / `mvn -DskipTests compile`), not by a bare `compiler:compile` invocation.

### 2026-03-22 - new automatic masking categories for names, passwords, and account identifiers

- Goal: extend automatic sensitive-column masking to common `name/title`, `password`, and `account/工号/职工号/zgh` fields without breaking the current default-visible model.
- Files touched: `src/main/java/cn/dbmcp/config/SensitiveColumnSettings.java`, `src/main/java/cn/dbmcp/core/model/SensitiveType.java`, `src/main/java/cn/dbmcp/core/model/MaskTemplate.java`, `src/main/java/cn/dbmcp/core/service/SensitiveColumnMatcher.java`, `src/main/java/cn/dbmcp/core/service/MaskTemplateEngine.java`, `src/main/java/cn/dbmcp/core/service/MaskingService.java`, `src/main/java/cn/dbmcp/ui/NavicatWorkspaceWindow.java`, `src/main/java/cn/dbmcp/ui/TableDetailView.java`, `src/test/java/cn/dbmcp/core/service/SensitiveColumnMatcherTest.java`, `src/test/java/cn/dbmcp/core/service/MaskingServiceTest.java`, `README.md`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: keep one unified `名称类` instead of splitting person names vs titles; use `MASK_FIXED + ******` for password-like fields; add `ACCOUNT_EDGE` for account/工号/职工号-style identifiers; use stricter ASCII matching for these three new categories to avoid broad substring false positives.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:testResources compiler:testCompile surefire:test "-Dtest=cn.dbmcp.core.service.SensitiveColumnMatcherTest,cn.dbmcp.core.service.MaskingServiceTest,cn.dbmcp.ui.TableDetailViewTest"`.
- Follow-up: manual desktop smoke should verify new auto matches and sample masked values in the table detail pane for representative `name`, `password`, and `account/zgh` columns.

## Session Log Template

### YYYY-MM-DD - task name

- Goal:
- Files touched:
- Key decisions:
- Validation:
- Follow-up:

### 2026-03-19 - dbmcp Java scaffold

- Goal: Start the Java implementation for the Chinese-first database MCP desktop tool.
- Files touched: `pom.xml`, `README.md`, `Prompt.md`, `Plan.md`, `Implement.md`.
- Key decisions: Use Java 21, Maven, JavaFX, SQLite, and a stdio MCP server path; keep the UI Chinese-first.
- Validation: Not run yet.
- Follow-up: Add the source tree, persistence layer, adapters, UI, and MCP server.

### 2026-03-19 - desktop and MCP foundation

- Goal: Turn the scaffold into a compileable, test-covered first vertical slice and reconcile project memory with the real repo state.
- Files touched: `src/main/java/cn/dbmcp/core/model/DbType.java`, `src/main/java/cn/dbmcp/core/store/SQLiteProfileRepository.java`, `src/main/java/cn/dbmcp/ui/MainWindow.java`, `src/main/java/cn/dbmcp/mcp/McpJsonRpcServer.java`, `src/main/resources/cn/dbmcp/ui/app.css`, `src/test/java/cn/dbmcp/core/store/SQLiteProfileRepositoryTest.java`, `src/test/java/cn/dbmcp/core/service/MaskingServiceTest.java`, `AGENTS.md`, `Prompt.md`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: Keep the UI as a single JavaFX shell for now; harden repository behavior before adding more features; make exported MCP config and server behavior line up through `DBMCP_PROFILE_ID`.
- Validation: `mvn -q -DskipTests compile`, `mvn -q test`, `mvn -q -Dexec.mainClass=cn.dbmcp.Main -Dexec.args="mcp" exec:java`, plus an MCP protocol handshake smoke test (`initialize` / `tools/list` / `shutdown`).
- Follow-up: Run manual `javafx:run`, verify live DB flows, and resolve Dameng runtime packaging.

### 2026-03-20 - preview flow and runtime validation helpers

- Goal: Reduce remaining product gaps by bundling Dameng, adding masked preview to the desktop shell, and improving runtime validation tooling.
- Files touched: `pom.xml`, `README.md`, `src/main/java/cn/dbmcp/ui/MainWindow.java`, `src/main/java/cn/dbmcp/mcp/McpJsonRpcServer.java`, `src/main/java/cn/dbmcp/tools/ConnectionSmokeMain.java`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: Bundle Dameng through Maven instead of treating it as an external unresolved dependency; add a maintainers-only CLI smoke entrypoint; keep metadata loading explicit to avoid expensive eager crawls on profile selection.
- Validation: `mvn -q -DskipTests compile`, `mvn -q test`, MCP handshake smoke re-run after schema changes, attempted live JDBC smoke against `192.168.141.128` for MySQL/Oracle/Dameng/SQL Server compatible endpoint, and an automated `javafx:run` startup attempt. Live DB smoke failed with connect timeouts because the host was unreachable from the current environment.
- Follow-up: Re-run live connection smoke once network reachability is restored and perform a full manual desktop smoke session.

### 2026-03-20 - close button and MCP regression coverage

- Goal: Fix the missing explicit close affordance in the custom desktop header and add automated MCP regression coverage around the most fragile server paths.
- Files touched: `src/main/java/cn/dbmcp/ui/MainWindow.java`, `src/main/resources/cn/dbmcp/ui/app.css`, `src/test/java/cn/dbmcp/mcp/McpJsonRpcServerTest.java`, `Implement.md`, `Documentation.md`.
- Key decisions: Keep the close control inside the existing header action area instead of changing native window decoration; keep MCP test coverage at the protocol/tool-contract layer instead of trying to mock live databases.
- Validation: `mvn -q -DskipTests compile`, `mvn -q test`.
- Follow-up: Run a manual UI smoke check to confirm the close button placement feels right on Windows.

### 2026-03-20 - live database smoke and adapter compatibility fixes

- Goal: Convert the remaining database support claims from compile-level confidence to real JDBC smoke validation where the environment allows it.
- Files touched: `src/main/java/cn/dbmcp/core/adapter/AbstractJdbcAdapter.java`, `src/main/java/cn/dbmcp/core/adapter/SqlServerAdapter.java`, `src/main/java/cn/dbmcp/core/adapter/DamengAdapter.java`, `src/main/java/cn/dbmcp/core/model/DbType.java`, `src/main/java/cn/dbmcp/tools/ConnectionSmokeMain.java`, `src/test/java/cn/dbmcp/core/adapter/AdapterBehaviorTest.java`, `README.md`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: Stop forcing encrypted SQL Server connections by default and let extra options override the defaults; ignore the database/service path segment in Dameng JDBC URLs for the validated VM setup; expose that Dameng's database field is optional in the UI wording.
- Validation: `mvn -q -DskipTests compile`, `mvn -q test`, live JDBC smoke passed for SQL Server compatible endpoint (`1433`), Oracle (`1521/FREEPDB1`), and Dameng (`5236`, database field omitted). MySQL (`3306`) remained unreachable from the current environment.
- Follow-up: Re-check MySQL, then validate at least one full flow through the JavaFX UI instead of only through the maintenance CLI.

### 2026-03-20 - local MCP launcher export

- Goal: Remove the exported MCP config's hard dependency on `mvn -f pom.xml exec:java` when the repo has already been built.
- Files touched: `pom.xml`, `src/main/java/cn/dbmcp/core/service/ExportService.java`, `src/test/java/cn/dbmcp/core/service/ExportServiceTest.java`.
- Key decisions: Generate and prefer a Windows `target/dbmcp-mcp.cmd` launcher when runtime assets are present, keep the Maven path as fallback, and copy runtime jars into `target/lib` during compile so the launcher can work without extra packaging.
- Validation: `mvn -q -DskipTests compile`, `mvn -q test`.
- Follow-up: If the team wants a distributable story later, wrap the same launcher into an installer or packaged runtime rather than reintroducing Maven as the default launch path.

### 2026-03-20 - launcher handshake and full DB smoke

- Goal: Close the remaining high-risk validation gaps after the export and adapter changes.
- Files touched: `pom.xml`, `src/main/java/cn/dbmcp/core/service/ExportService.java`, `src/test/java/cn/dbmcp/core/service/LocalLauncherSmokeTest.java`, `README.md`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: Bake the current JDK path into the generated launcher by default while still allowing `JAVA_HOME` override; treat CLI smoke across all four target databases as sufficient automated DB validation for this stage.
- Validation: `mvn -q -DskipTests compile`, `mvn -q test`, real launcher handshake through `target\dbmcp-mcp.cmd mcp`, live JDBC smoke passed for MySQL (`3306`), Oracle (`1521/FREEPDB1`), Dameng (`5236`, database field omitted), and SQL Server compatible endpoint (`1433`).
- Follow-up: Do one full manual desktop flow through the JavaFX UI.

### 2026-03-20 - JavaFX smoke stabilization

- Goal: Turn the remaining desktop-shell validation gap into a repeatable automated smoke test without widening product-surface risk.
- Files touched: `src/main/java/cn/dbmcp/config/AppPaths.java`, `src/main/java/cn/dbmcp/ui/MainWindow.java`, `src/test/java/cn/dbmcp/ui/MainWindowSmokeTest.java`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: Add a dedicated `dbmcp.userDataDir` override instead of repointing `user.home`; expose stable node ids for smoke-sensitive UI controls; keep the JavaFX smoke focused on startup-shell structure and a preloaded-profile export-preview path.
- Validation: `mvn -q -Dtest=cn.dbmcp.ui.MainWindowSmokeTest test`, `mvn -q test`, `mvn -q -DskipTests compile`.
- Follow-up: Manual desktop verification is still needed for a real click-through against one live database.

### 2026-03-20 - JavaFX click-flow automation

- Goal: Upgrade the desktop smoke from structural assertions to a real click-driven flow that exercises the UI like a user.
- Files touched: `src/main/java/cn/dbmcp/ui/MainWindow.java`, `src/test/java/cn/dbmcp/ui/MainWindowSmokeTest.java`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: Keep Robot usage focused on real clicks and button activation; write text into the focused `TextInputControl` after clicking instead of replaying raw keystrokes because IME interference on Windows was less reliable than click-plus-focused-control writes.
- Validation: `mvn -q -Dtest=cn.dbmcp.ui.MainWindowSmokeTest test`, `mvn -q test`.
- Follow-up: Add a second click-flow only if the team decides the real-database metadata path also needs automated coverage.

### 2026-03-20 - Live DB metadata and preview click-flow

- Goal: Add a second UI automation path that exercises real metadata loading and preview loading against a validated database VM.
- Files touched: `src/test/java/cn/dbmcp/ui/JavaFxRobotTestSupport.java`, `src/test/java/cn/dbmcp/ui/MainWindowSmokeTest.java`, `src/test/java/cn/dbmcp/ui/MainWindowLiveDbClickFlowTest.java`, `Plan.md`, `Implement.md`, `Documentation.md`, `README.md`.
- Key decisions: Keep the live DB UI test opt-in so default `mvn test` remains local-only; default it to Dameng because it is the only validated target with a visible schema/table/column path; pre-seed one allow rule so preview remains compatible with the product's default-deny masking behavior.
- Validation: `mvn -q -Dtest=cn.dbmcp.ui.MainWindowSmokeTest test`, `mvn -q test`, `mvn -q -Dtest=cn.dbmcp.ui.MainWindowLiveDbClickFlowTest -Ddbmcp.liveUiTest=true test`.
- Follow-up: Replace the system-table target with a retained business-style sample table so the preview path can assert real rows, not just column discovery.

### 2026-03-20 - seeded live preview data and row-level UI regression

- Goal: Replace the fragile system-table live UI target with a retained business-style sample table that supports both automated preview assertions and later manual release testing.
- Files touched: `src/main/java/cn/dbmcp/tools/SeedLiveUiDataMain.java`, `src/test/java/cn/dbmcp/ui/JavaFxRobotTestSupport.java`, `src/test/java/cn/dbmcp/ui/MainWindowLiveDbClickFlowTest.java`, `README.md`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: Seed Dameng `SYSDBA.DBMCP_UI_PREVIEW_SAMPLE` instead of relying on `##HISTOGRAMS_TABLE`; keep inserted rows in place for manual QA; allow only `PHONE_NO` in the live preview path so default-deny masking behavior remains unchanged while the preview still renders real rows.
- Validation: `mvn -q -DskipTests compile`, `mvn -q -Dexec.mainClass=cn.dbmcp.tools.SeedLiveUiDataMain exec:java`, `mvn -q -Dtest=cn.dbmcp.ui.MainWindowSmokeTest test`, `mvn -q test`, `mvn -q -Dtest=cn.dbmcp.ui.MainWindowLiveDbClickFlowTest -Ddbmcp.liveUiTest=true test`.
- Follow-up: Manual release smoke should use the same Dameng table and verify the full click path against real rows in the desktop UI.

### 2026-03-20 - automatic sensitive-column masking

- Goal: Add a one-click way to enable future-sensitive-column masking per connection while keeping the keyword vocabulary globally configurable.
- Files touched: `src/main/java/cn/dbmcp/config/SensitiveColumnSettings.java`, `src/main/java/cn/dbmcp/core/service/SensitiveColumnMatcher.java`, `src/main/java/cn/dbmcp/core/service/MaskingService.java`, `src/main/java/cn/dbmcp/core/service/MetadataService.java`, `src/main/java/cn/dbmcp/core/store/SQLiteProfileRepository.java`, `src/main/java/cn/dbmcp/ui/MainWindow.java`, `src/test/java/cn/dbmcp/core/service/SensitiveColumnMatcherTest.java`, `src/test/java/cn/dbmcp/core/service/MaskingServiceTest.java`, `src/test/java/cn/dbmcp/core/store/SQLiteProfileRepositoryTest.java`, `src/test/java/cn/dbmcp/ui/MainWindowSmokeTest.java`, `src/test/java/cn/dbmcp/ui/MainWindowLiveDbClickFlowTest.java`, `README.md`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: Keep automatic masking as an in-memory fallback beneath manual rules instead of generating persisted `mask_rules`; store the global keyword list separately from ordinary app settings; keep the per-connection enable flag in its own SQLite table with cascade delete.
- Validation: `mvn -q -DskipTests compile`, `mvn -q test`, `mvn -q -Dexec.mainClass=cn.dbmcp.tools.SeedLiveUiDataMain exec:java`, `mvn -q -Dtest=cn.dbmcp.ui.MainWindowLiveDbClickFlowTest -Ddbmcp.liveUiTest=true test`.
- Follow-up: Manual release smoke should explicitly toggle the feature once in the desktop UI and verify masked preview rows for `PHONE_NO` and `EMAIL`.

### 2026-03-20 - Trae MCP export target

- Goal: Add the missing Trae option to the IDE MCP export surface.
- Files touched: `src/main/java/cn/dbmcp/core/model/IdeTarget.java`, `src/main/java/cn/dbmcp/core/service/ExportService.java`, `src/main/java/cn/dbmcp/mcp/McpJsonRpcServer.java`, `src/test/java/cn/dbmcp/core/service/ExportServiceTest.java`, `src/test/java/cn/dbmcp/mcp/McpJsonRpcServerTest.java`, `README.md`, `Documentation.md`, `Implement.md`, `Plan.md`.
- Key decisions: Keep Trae on the same generic `mcpServers` JSON shape as the existing IDE exports; only add a first-class target enum and a dedicated suggested file name.
- Validation: `mvn -q -DskipTests compile`, `mvn -q test`.

### 2026-03-20 - adaptive startup window sizing

- Goal: Prevent the desktop window from opening at a near-fullscreen size that can hide the Windows taskbar on smaller or scaled displays.
- Files touched: `src/main/java/cn/dbmcp/app/DbmcpApplication.java`, `src/test/java/cn/dbmcp/app/DbmcpApplicationTest.java`, `README.md`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: Replace the fixed `1600 x 980` startup scene with a visual-bounds-based calculation using the primary screen, keep the design size as an upper cap, and explicitly launch the stage non-maximized/non-fullscreen without persisting window state.
- Validation: `mvn -q -DskipTests compile`, `mvn -q test`.

### 2026-03-20 - Navicat-style object browser and table-centric masking workflow

- Goal: Replace the old tab-heavy desktop shell with a Navicat-style three-pane workflow that makes schema browsing and per-table masking rules more direct.
- Files touched: `src/main/java/cn/dbmcp/ui/MainWindow.java`, `src/main/java/cn/dbmcp/ui/NavicatWorkspaceWindow.java`, `src/main/java/cn/dbmcp/ui/ConnectionEditorDialog.java`, `src/main/java/cn/dbmcp/ui/NavigationEntry.java`, `src/main/java/cn/dbmcp/ui/TableDetailView.java`, `src/main/resources/cn/dbmcp/ui/app.css`, `src/test/java/cn/dbmcp/ui/JavaFxRobotTestSupport.java`, `src/test/java/cn/dbmcp/ui/MainWindowSmokeTest.java`, `src/test/java/cn/dbmcp/ui/MainWindowLiveDbClickFlowTest.java`, `AGENTS.md`, `Prompt.md`, `Plan.md`, `Implement.md`, `Documentation.md`, `README.md`.
- Key decisions: Move the shell to a three-pane Navicat-like layout; keep MCP as a connection-level information pane instead of a table-level feature; show automatic sensitive-column matches as visible virtual rules in table detail; allow automatic rules to be solidified into persisted manual rules; fall back to the currently selected Schema when JDBC table metadata omits `schemaName`.
- Validation: `mvn -q -DskipTests compile`, `mvn -q -Dtest=cn.dbmcp.ui.MainWindowSmokeTest test`, `mvn -q -Dtest=cn.dbmcp.ui.MainWindowLiveDbClickFlowTest -Ddbmcp.liveUiTest=true test`, `mvn -q test`.
- Follow-up: Run one manual `javafx:run` smoke against the retained Dameng sample table before calling the UI redesign release-ready.

### 2026-03-20 - Navicat-style UI refactor in progress

- Goal: Reshape the desktop shell toward a Navicat-style three-pane workflow with a left navigation tree, center object workspace, and right information pane.
- Files touched: `src/main/java/cn/dbmcp/ui/NavicatWorkspaceWindow.java`, `src/main/java/cn/dbmcp/ui/MainWindow.java`, `src/main/java/cn/dbmcp/ui/TableDetailView.java`, `src/main/java/cn/dbmcp/ui/ConnectionEditorDialog.java`, `src/main/java/cn/dbmcp/ui/NavigationEntry.java`, `src/main/java/cn/dbmcp/ui/TableWorkspaceContext.java`.
- Key decisions: Keep the object browser and table detail panes as the central interaction model; preserve MCP export and masking rule editing as the product focus; make subagent usage a judgment call based on coupling and parallelism instead of a fixed rule.
- Validation: not run for this documentation update.
- Follow-up: Finish styling, UI regression updates, and the remaining table-rule interactions before the next manual desktop smoke pass.

### 2026-03-20 - UI shell cleanup for object loading and MCP export

- Goal: Fix the left-tree `表` category loading state, remove the duplicate close affordance, and slim the right-side MCP export area.
- Files touched: `src/main/java/cn/dbmcp/ui/NavicatWorkspaceWindow.java`, `src/main/resources/cn/dbmcp/ui/app.css`, `src/test/java/cn/dbmcp/ui/JavaFxRobotTestSupport.java`, `src/test/java/cn/dbmcp/ui/MainWindowSmokeTest.java`, `src/test/java/cn/dbmcp/ui/MainWindowLiveDbClickFlowTest.java`, `src/test/java/cn/dbmcp/ui/NavicatWorkspaceWindowStateTest.java`, `README.md`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: Keep the current three-pane shell, share the schema-object cache between the left tree and center object pane, move full MCP JSON into a popup preview dialog, and rely on the native title-bar close entry instead of duplicating a button inside the tool strip.
- Validation: `mvn -q -DskipTests compile`, `mvn -q "-Dtest=cn.dbmcp.ui.NavicatWorkspaceWindowStateTest" test`, `mvn -q "-Dtest=cn.dbmcp.ui.MainWindowSmokeTest" test`, `mvn -q "-Dtest=cn.dbmcp.ui.MainWindowLiveDbClickFlowTest" "-Ddbmcp.liveUiTest=true" test`, `mvn -q test`.
- Follow-up: Run one manual `javafx:run` pass against the retained Dameng sample table and confirm the compact right pane is comfortable on the target Windows display.

### 2026-03-21 - partial-mask templates and default-visible preview

- Goal: Replace the old fixed automatic masking behavior with typed partial-mask templates and switch unmatched preview columns from default-deny to default-visible.
- Files touched: `src/main/java/cn/dbmcp/config/SensitiveColumnSettings.java`, `src/main/java/cn/dbmcp/core/model/MaskMode.java`, `src/main/java/cn/dbmcp/core/model/MaskRule.java`, `src/main/java/cn/dbmcp/core/model/MaskTemplate.java`, `src/main/java/cn/dbmcp/core/model/RuleOrigin.java`, `src/main/java/cn/dbmcp/core/model/SensitiveMatch.java`, `src/main/java/cn/dbmcp/core/model/SensitiveType.java`, `src/main/java/cn/dbmcp/core/model/TableMaskColumnState.java`, `src/main/java/cn/dbmcp/core/service/MaskRuleResolver.java`, `src/main/java/cn/dbmcp/core/service/MaskTemplateEngine.java`, `src/main/java/cn/dbmcp/core/service/MaskingService.java`, `src/main/java/cn/dbmcp/core/service/SensitiveColumnMatcher.java`, `src/main/java/cn/dbmcp/core/store/SQLiteProfileRepository.java`, `src/main/java/cn/dbmcp/ui/NavicatWorkspaceWindow.java`, `src/main/java/cn/dbmcp/ui/TableDetailView.java`, `src/test/java/cn/dbmcp/core/service/MaskingServiceTest.java`, `src/test/java/cn/dbmcp/core/service/MetadataServiceTest.java`, `src/test/java/cn/dbmcp/core/service/SensitiveColumnMatcherTest.java`, `src/test/java/cn/dbmcp/core/store/SQLiteProfileRepositoryTest.java`, `src/test/java/cn/dbmcp/ui/MainWindowSmokeTest.java`, `AGENTS.md`, `Plan.md`, `Implement.md`, `Documentation.md`, `README.md`.
- Key decisions: Introduce `MASK_TEMPLATE` plus fixed built-in templates instead of free-form regex rules; keep automatic rules in-memory only; make unmatched columns visible by default across both desktop preview and MCP; migrate legacy flat keyword settings into grouped per-type JSON without silently dropping unknown terms.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q -DskipTests compile`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q clean "-Dtest=cn.dbmcp.core.service.MaskingServiceTest,cn.dbmcp.core.service.MetadataServiceTest,cn.dbmcp.core.service.SensitiveColumnMatcherTest,cn.dbmcp.core.store.SQLiteProfileRepositoryTest" test`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q test`.
- Follow-up: Run a manual `javafx:run` smoke against the Dameng sample table and verify template-shaped masking output such as `139****6124` and `85****7@e******.com` in the table-centric UI.

### 2026-03-23 - EMAIL_BASIC masking refinement

- Goal: tighten mailbox partial masking so short/long local parts, multi-level domains, and free-text values with embedded email fragments all mask more consistently.
- Files touched: `src/main/java/cn/dbmcp/core/service/MaskTemplateEngine.java`, `src/test/java/cn/dbmcp/core/service/MaskTemplateEngineTest.java`, `src/test/java/cn/dbmcp/core/service/MaskingServiceTest.java`, `src/test/java/cn/dbmcp/core/service/MetadataServiceTest.java`, `src/test/java/cn/dbmcp/ui/MainWindowLiveDbClickFlowTest.java`, `README.md`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: keep the external `MaskTemplate.EMAIL_BASIC` contract unchanged; make the engine replace detected ASCII email fragments in-place before falling back to generic string masking; preserve domain readability by keeping the first visible character plus the final suffix, including common two-label suffixes; fully mask `+tag` suffixes for stronger privacy.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q "-Dtest=cn.dbmcp.core.service.MaskTemplateEngineTest,cn.dbmcp.core.service.MaskingServiceTest,cn.dbmcp.core.service.MetadataServiceTest,cn.dbmcp.ui.MainWindowLiveDbClickFlowTest" test`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q test`.
- Follow-up: rebuild the installed artifact when needed, then manually verify one Oracle or 达梦 table containing email-like free-text values so the new fragment-aware `EMAIL_BASIC` behavior is visible in the real UI, not only in unit tests.

### 2026-03-21 - Trae CN stdio compatibility

- Goal: Fix Trae CN getting stuck in “准备中” because it tried to parse MCP `Content-Length` header lines as raw JSON.
- Files touched: `src/main/java/cn/dbmcp/mcp/McpJsonRpcServer.java`, `src/main/java/cn/dbmcp/core/service/ExportService.java`, `src/test/java/cn/dbmcp/mcp/McpJsonRpcServerTest.java`, `src/test/java/cn/dbmcp/core/service/ExportServiceTest.java`, `Implement.md`, `Documentation.md`.
- Key decisions: Keep standard `Content-Length` framed stdio output as the default for working MCP clients, and add a Trae-only compatibility mode that emits one JSON object per line when `DBMCP_STDIO_OUTPUT_MODE=jsonl` is configured.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile resources:testResources compiler:testCompile surefire:test "-Dtest=cn.dbmcp.mcp.McpJsonRpcServerTest,cn.dbmcp.core.service.ExportServiceTest"`.
- Follow-up: Re-export the Trae MCP config or manually add `DBMCP_STDIO_OUTPUT_MODE=jsonl` to the existing `env` block, then restart the Trae MCP server connection.

### 2026-03-21 - official-docs export target alignment

- Goal: Stop assuming all IDE targets accept the same MCP config shape and align each export target with its official docs where those docs are available.
- Files touched: `src/main/java/cn/dbmcp/core/model/ExportedMcpConfig.java`, `src/main/java/cn/dbmcp/core/service/ExportService.java`, `src/main/java/cn/dbmcp/mcp/McpJsonRpcServer.java`, `src/main/java/cn/dbmcp/ui/NavicatWorkspaceWindow.java`, `src/test/java/cn/dbmcp/core/service/ExportServiceTest.java`, `src/test/java/cn/dbmcp/ui/MainWindowSmokeTest.java`, `src/test/java/cn/dbmcp/ui/MainWindowLiveDbClickFlowTest.java`, `Implement.md`, `Documentation.md`, `README.md`.
- Key decisions: Keep Kiro on plain `mcpServers` JSON; add `type: "stdio"` for Cursor and Claude Code; keep Trae on the observed-compatible JSON shape but force JSONL stdout; export Codex as TOML for `config.toml`; expose `format`, `content`, and `usageHint` through the export model and MCP tool result while retaining the old `json` field as a compatibility alias.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile resources:testResources compiler:testCompile surefire:test "-Dtest=cn.dbmcp.core.service.ExportServiceTest,cn.dbmcp.mcp.McpJsonRpcServerTest,cn.dbmcp.ui.MainWindowSmokeTest"`.
- Follow-up: Re-export Trae / Cursor / Claude Code / Codex configs from the desktop UI before the next manual IDE connection test; the current live DB UI test remained environment-sensitive while a manual app window was open.

### 2026-03-21 - all-engine VM sample data seeding

- Goal: Seed release-style sample rows into every database engine the desktop app currently supports, not only the retained Dameng table.
- Files touched: `src/main/java/cn/dbmcp/core/adapter/SqlServerAdapter.java`, `src/main/java/cn/dbmcp/tools/SeedSupportedDbSamplesMain.java`, `src/test/java/cn/dbmcp/core/adapter/AdapterBehaviorTest.java`, `Plan.md`, `Implement.md`, `Documentation.md`, `README.md`.
- Key decisions: Reuse one cross-engine sample table name `DBMCP_UI_PREVIEW_SAMPLE`; keep Dameng's existing rows and add three new rows with ids `1001-1003`; start the stopped Podman containers on the VM instead of assuming all engines are already listening; treat Babelfish as a SQL Server-compatible target with metadata fallbacks through the underlying `master_dbo` namespace when standard JDBC metadata is incomplete.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile resources:testResources compiler:testCompile surefire:test "-Dtest=cn.dbmcp.core.adapter.AdapterBehaviorTest"`, `java -cp "target\classes;target\lib\*" cn.dbmcp.tools.ConnectionSmokeMain --dbType MYSQL --host 192.168.141.128 --port 3306 --database appdb --schema appdb --username dbmcp --password dbmcp123`, `java -cp "target\classes;target\lib\*" cn.dbmcp.tools.ConnectionSmokeMain --dbType SQL_SERVER --host 192.168.141.128 --port 1433 --database master --schema dbo --username babelfish_user --password 12345678 --table dbmcp_ui_preview_sample`, `java -cp "target\classes;target\lib\*" cn.dbmcp.tools.ConnectionSmokeMain --dbType ORACLE --host 192.168.141.128 --port 1521 --database FREEPDB1 --schema DBMCP --username dbmcp --password Dbmcp123!`, `java -cp "target\classes;target\lib\*" cn.dbmcp.tools.ConnectionSmokeMain --dbType DAMENG --host 192.168.141.128 --port 5236 --schema SYSDBA --username SYSDBA --password Dbmcp123`, `java -cp "target\classes;target\lib\*" cn.dbmcp.tools.SeedSupportedDbSamplesMain`.
- Follow-up: Manual release smoke should open each engine's sample table through the desktop UI and confirm automatic masking against `PHONE_NO`, `EMAIL`, `ID_CARD_NO`, `QQ_NO`, `WECHAT_ID`, and `CONTACT_ADDRESS`.

### 2026-03-21 - non-destructive connection editor test/save flow

- Goal: Keep the connection editor dialog open during connection testing and during validation/save failures so users do not lose the form they just filled out.
- Files touched: `src/main/java/cn/dbmcp/ui/ConnectionEditorDialog.java`, `src/main/java/cn/dbmcp/ui/NavicatWorkspaceWindow.java`, `src/test/java/cn/dbmcp/ui/ConnectionEditorDialogTest.java`, `Documentation.md`.
- Key decisions: Move the button behavior from the old `showAndWait()` return-value branch into dialog-bound actions; consume the default close action for `测试连接` and `保存`; only close the dialog after save success; bind feedback alerts to the dialog window so focus stays with the editor.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile resources:testResources compiler:testCompile surefire:test "-Dtest=cn.dbmcp.ui.ConnectionEditorDialogTest,cn.dbmcp.ui.MainWindowSmokeTest"`.
- Follow-up: Manual desktop smoke should explicitly verify `测试连接` success/failure both keep the editor open and preserve all current field values.
### 2026-03-21 - SQL Server preview normalization and support clarification

- Goal: Fix SQL Server-compatible preview rows rendering as blank cells in the desktop UI while clarifying that the product still targets official SQL Server and only treats Babelfish as a compatibility environment.
- Files touched: `src/main/java/cn/dbmcp/core/service/MaskingService.java`, `src/main/java/cn/dbmcp/ui/TableDetailView.java`, `src/test/java/cn/dbmcp/core/service/MetadataServiceTest.java`, `src/test/java/cn/dbmcp/ui/TableDetailViewTest.java`, `src/test/java/cn/dbmcp/ui/MainWindowLiveDbClickFlowTest.java`, `README.md`, `vm上面安装的数据库.md`, `Plan.md`, `Documentation.md`.
- Key decisions: Normalize preview-row lookups against `ColumnMetadata.columnName()` with an `equalsIgnoreCase` fallback; keep one `SQL Server` UI type backed by the official Microsoft JDBC driver; treat Babelfish-specific handling as an internal compatibility fallback instead of a separate database type.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile resources:testResources compiler:testCompile surefire:test "-Dtest=cn.dbmcp.core.service.MetadataServiceTest,cn.dbmcp.ui.TableDetailViewTest,cn.dbmcp.ui.MainWindowSmokeTest,cn.dbmcp.ui.MainWindowLiveDbClickFlowTest" "-Ddbmcp.liveUiTest=true" "-Ddbmcp.liveUiDbType=SQL_SERVER" "-Ddbmcp.liveUiHost=192.168.141.128" "-Ddbmcp.liveUiPort=1433" "-Ddbmcp.liveUiDatabase=master" "-Ddbmcp.liveUiSchema=dbo" "-Ddbmcp.liveUiUsername=babelfish_user" "-Ddbmcp.liveUiPassword=12345678" "-Ddbmcp.liveUiTable=dbmcp_ui_preview_sample" "-Ddbmcp.liveUiExpectedRows=3"`.
- Follow-up: Manual desktop smoke should reopen `dbo.dbmcp_ui_preview_sample` and confirm the first preview row now shows non-empty values plus template-shaped masking output.

### 2026-03-21 - adaptive connection-form defaults by database type

- Goal: Make the connection editor react to database-type changes so default ports, labels, and guidance no longer stay stuck on the previously selected engine.
- Files touched: `src/main/java/cn/dbmcp/core/model/DbType.java`, `src/main/java/cn/dbmcp/ui/ConnectionEditorDialog.java`, `src/test/java/cn/dbmcp/ui/ConnectionEditorDialogTest.java`, `src/test/java/cn/dbmcp/ui/MainWindowSmokeTest.java`, `README.md`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: Store connection-form metadata directly on `DbType`; use smart port replacement only when the current port is blank or still equal to the previous engine default; treat SQL Server `dbo` as a dialog-managed suggestion so it can be auto-filled and later cleared without overwriting truly user-edited schema text.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile resources:testResources compiler:testCompile surefire:test "-Dtest=cn.dbmcp.ui.ConnectionEditorDialogTest,cn.dbmcp.ui.MainWindowSmokeTest"`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile resources:testResources compiler:testCompile surefire:test`.
- Follow-up: Manual desktop smoke should switch among SQL Server / Oracle / MySQL / 达梦 in the connection dialog and confirm the visible labels and prompts match the selected engine while custom port/schema edits are preserved.

### 2026-03-21 - jpackage Windows installer pipeline

- Goal: turn the validated desktop app into a formal Windows installer with an embedded Java 21 runtime.
- Files touched: `pom.xml`, `src/main/java/cn/dbmcp/config/AppPaths.java`, `src/main/java/cn/dbmcp/app/AppContext.java`, `src/main/java/cn/dbmcp/core/service/ExportService.java`, `src/main/java/cn/dbmcp/ui/NavicatWorkspaceWindow.java`, `src/main/resources/cn/dbmcp/ui/dbmcp.ico`, `src/test/java/cn/dbmcp/config/AppPathsTest.java`, `src/test/java/cn/dbmcp/core/service/ExportServiceTest.java`, `README.md`, `ReleaseChecklist.md`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: keep `target\dbmcp.cmd` / `target\dbmcp-mcp.cmd` for local development, but move release packaging to a profile-gated `jpackage` flow; package MCP as `dbmcp-mcp.exe` via `--add-launcher`; prefer installed-path MCP export when `dbmcp.app.dir` is present.
- Validation: intended commands are `mvn -q -Pwindows-installer -DskipTests -Ddbmcp.skip.msi=true package` for app-image validation and `mvn -q -Pwindows-installer -DskipTests package` for the final `.msi`; the latter additionally requires WiX Toolset on the build machine.
- Follow-up: run the full installer build on a WiX-enabled Windows machine, install the generated `.msi`, and verify Start menu launch plus installed-path MCP export.

### 2026-03-21 - first `.msi` built successfully

- Goal: finish the Windows release path by producing the actual installer artifact, not just the app-image.
- Files touched: `Plan.md`, `Implement.md`, `Documentation.md`, `README.md`, `ReleaseChecklist.md`.
- Key decisions: when machine-wide WiX 3 installation is blocked by admin requirements, it is still acceptable to use the official WiX 3 bundle payloads extracted to a local tool directory, prepend that directory to `PATH`, and let `jpackage` consume `candle.exe` / `light.exe` from there.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q -Pwindows-installer -DskipTests package` completed successfully after prepending `C:\Users\LeeTo\AppData\Local\dbmcp-tools\wix314-bin` to `PATH`; the resulting installer is `D:\CodexsProjects\dbmcp\target\installer\dbmcp-0.1.1.msi`.
- Follow-up: install `target\installer\dbmcp-0.1.1.msi`, confirm Start menu launch uses the packaged GUI launcher without a console window, and verify exported MCP configs prefer the installed `dbmcp-mcp.exe`.

### 2026-03-21 - installer scope switched to per-user by default

- Goal: make the Windows installer usable on non-admin employee machines while preserving install-directory choice.
- Files touched: `pom.xml`, `Documentation.md`, `README.md`, `Plan.md`, `Implement.md`, `ReleaseChecklist.md`.
- Key decisions: use `jpackage --win-per-user-install` together with `--win-dir-chooser`; this keeps the installer formal and interactive while removing the machine-wide elevation requirement. `jpackage` does not provide a built-in runtime toggle between per-user and all-users scope in the stock MSI UI, so the default release artifact now targets per-user installation.
- Validation: rebuild the `.msi`, then install it to a non-`C:` user-chosen path such as `D:\dbmcp` without elevation.
- Follow-up: if the team later needs an all-users enterprise deployment variant, emit a second machine-scope MSI rather than expecting one stock `jpackage` MSI to prompt for scope choice.

### 2026-03-22 - per-user installer verified on `D:`

- Goal: confirm the rebuilt per-user MSI can actually install and launch on a non-admin Windows account.
- Files touched: `Plan.md`, `Implement.md`, `Documentation.md`, `README.md`.
- Key decisions: keep the release artifact as a per-user MSI with directory choice; this is the closest stable fit for the current `jpackage` toolchain because the stock MSI UI does not offer a runtime scope toggle between current-user and all-users installs.
- Validation: rebuilt with `D:\apache-maven-3.9.14\bin\mvn.cmd -q -Pwindows-installer -DskipTests package`, installed silently with `msiexec /i ... INSTALLDIR=D:\dbmcp /qn`, verified `D:\dbmcp\dbmcp.exe` / `D:\dbmcp\dbmcp-mcp.exe` plus Start menu shortcuts, and confirmed the installed GUI launcher stayed running from `D:\dbmcp\dbmcp.exe`.
- Follow-up: if release engineering later needs a machine-wide installer, add a second machine-scope MSI variant instead of trying to make one stock `jpackage` MSI prompt for scope choice.

### 2026-03-22 - installed MCP export now resolves the packaged launcher

- Goal: fix the installed desktop build so exported IDE configs reference `dbmcp-mcp.exe` from the install directory instead of falling back to a developer Maven path.
- Files touched: `src/main/java/cn/dbmcp/config/AppPaths.java`, `src/test/java/cn/dbmcp/config/AppPathsTest.java`, `pom.xml`.
- Key decisions: stop injecting `-Ddbmcp.app.dir=$APPDIR`; instead rely on the built-in `jpackage.app-path` launcher property and derive the install directory from the packaged executable path.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile resources:testResources compiler:testCompile surefire:test "-Dtest=cn.dbmcp.config.AppPathsTest,cn.dbmcp.core.service.ExportServiceTest"`; then rebuilt and reinstalled the per-user MSI to `D:\dbmcp`.
- Follow-up: open the installed desktop app and confirm the MCP export preview now shows `D:\dbmcp\dbmcp-mcp.exe` as the command.

### 2026-03-22 - multi-agent release review and 0.1.1 packaging

- Goal: use multiple subagents to review release-critical code paths, fix the findings that materially affect the new installer release, then rebuild the Windows MSI as a distinct new version.
- Files touched: `pom.xml`, `src/main/resources/cn/dbmcp/app/build-info.properties`, `src/main/java/cn/dbmcp/app/BuildInfo.java`, `src/main/java/cn/dbmcp/core/service/ExportService.java`, `src/main/java/cn/dbmcp/mcp/McpJsonRpcServer.java`, `src/main/java/cn/dbmcp/ui/NavicatWorkspaceWindow.java`, `src/test/java/cn/dbmcp/core/service/ExportServiceTest.java`, `src/test/java/cn/dbmcp/core/service/LocalLauncherSmokeTest.java`, `src/test/java/cn/dbmcp/mcp/McpJsonRpcServerTest.java`, `src/test/java/cn/dbmcp/ui/NavicatWorkspaceWindowStateTest.java`, `README.md`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: bump the release to `0.1.1`; load the MCP server version from a filtered build-info resource instead of hardcoding it separately; make installed builds fail fast when `dbmcp-mcp.exe` is missing instead of silently falling back to Maven; add packaged-launcher handshake coverage so export validation is not path-only; refresh logic now derives schema/category reload targets from the currently selected navigation node instead of stale object-browser state.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q -DskipTests compile`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q test`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q -Pwindows-installer -DskipTests package`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:testResources compiler:testCompile surefire:test "-Dtest=cn.dbmcp.core.service.LocalLauncherSmokeTest#packagedMcpLauncherCompletesMcpHandshakeWithoutExtraArgs,cn.dbmcp.core.service.ExportServiceTest,cn.dbmcp.mcp.McpJsonRpcServerTest,cn.dbmcp.ui.NavicatWorkspaceWindowStateTest"`.
- Output: `D:\CodexsProjects\dbmcp\target\installer\dbmcp-0.1.1.msi`, SHA256 `8D3B8396FA69EBE8B8A8DDAF45D399B639F5CAA2DE06C2BB19587B83641D85C6`.
- Review notes: subagent review found and fixed a high-severity stale refresh-context bug plus release-tracking/export issues; three medium risks remain documented for future tightening: schema-load failure tree recovery, SQL-side preview limiting, and Redis keyspace truncation messaging.

### 2026-03-22 - medium-risk tightening and 0.1.2 packaging

- Goal: close the remaining medium review findings before release and rebuild the MSI as `0.1.2`.
- Files touched: `pom.xml`, `src/main/java/cn/dbmcp/core/adapter/AbstractJdbcAdapter.java`, `src/main/java/cn/dbmcp/core/adapter/RedisAdapter.java`, `src/main/java/cn/dbmcp/ui/NavicatWorkspaceWindow.java`, `src/test/java/cn/dbmcp/core/adapter/AdapterBehaviorTest.java`, `src/test/java/cn/dbmcp/ui/NavicatWorkspaceWindowStateTest.java`, `README.md`, `Plan.md`, `Implement.md`, `Documentation.md`, `ReleaseChecklist.md`.
- Key decisions: schema-load failures now get a dedicated tree failure placeholder; relational preview SQL now limits rows in SQL and adds primary-key ordering when metadata exposes one; Redis still caps scanning at 5,000 keys, but the UI now warns when that cap is likely reached instead of staying silent.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q -DskipTests compile`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q test`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q -Pwindows-installer -DskipTests package`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:testResources compiler:testCompile surefire:test "-Dtest=cn.dbmcp.core.service.LocalLauncherSmokeTest#packagedMcpLauncherCompletesMcpHandshakeWithoutExtraArgs,cn.dbmcp.core.service.ExportServiceTest,cn.dbmcp.mcp.McpJsonRpcServerTest,cn.dbmcp.ui.NavicatWorkspaceWindowStateTest,cn.dbmcp.core.adapter.AdapterBehaviorTest"`, then installed `target\installer\dbmcp-0.1.2.msi` to `D:\dbmcp` and launched `D:\dbmcp\dbmcp.exe`.
- Output: `D:\CodexsProjects\dbmcp\target\installer\dbmcp-0.1.2.msi`, SHA256 `206A47621C3E635325C26D6F46037D361D89EC768530711BE9CEE3D69E1E9853`.

### 2026-03-22 - 0.1.3 scoped NAME auto-masking documentation handoff

- Goal: document the next masking refinement so future code changes can narrow NAME defaults without guessing at intent.
- Files touched: README.md, Plan.md, Implement.md, Documentation.md.
- Key decisions: keep the scope-rule model generic, default NAME to business-table scope rules, and preserve the existing global keyword editor as the extension point.
- Validation: not run; this session only updated documentation and long-horizon memory.
- Follow-up: implement the scope-rule model in SensitiveColumnSettings, SensitiveColumnMatcher, MaskingService, and the sensitivity-keyword editor when code work starts.

### 2026-03-23 - 0.1.3 scoped NAME auto-masking implementation and UI/test收口

- Goal: finish the actual 0.1.3 scope-aware `NAME` implementation, close the broken tests, and make the sensitive-keyword dialog non-destructive when scope-rule validation fails.
- Files touched: `src/main/java/cn/dbmcp/ui/NavicatWorkspaceWindow.java`, `src/test/java/cn/dbmcp/config/SensitiveScopeRuleTest.java`, `src/test/java/cn/dbmcp/core/service/MaskingServiceTest.java`, `src/test/java/cn/dbmcp/core/store/SQLiteProfileRepositoryTest.java`, `src/test/java/cn/dbmcp/ui/MainWindowSmokeTest.java`, `src/test/java/cn/dbmcp/ui/TableDetailViewTest.java`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: keep `NAME` as the first scoped-only sensitive type by default; persist scope settings separately from the grouped keyword JSON; expose matched scope rules in the UI; keep invalid scope-rule saves inside the dialog instead of closing first; add dedicated `SensitiveScopeRule` unit coverage rather than relying only on matcher tests.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile resources:testResources compiler:testCompile surefire:test "-Dtest=cn.dbmcp.config.SensitiveScopeRuleTest,cn.dbmcp.core.service.SensitiveColumnMatcherTest,cn.dbmcp.core.service.MaskingServiceTest,cn.dbmcp.core.service.MetadataServiceTest,cn.dbmcp.core.store.SQLiteProfileRepositoryTest,cn.dbmcp.ui.TableDetailViewTest,cn.dbmcp.ui.MainWindowSmokeTest,cn.dbmcp.ui.NavicatWorkspaceWindowStateTest"`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q test`.
- Follow-up: run a manual `javafx:run` smoke for the scoped `NAME` behavior and decide whether the next artifact build should bump `pom.xml` / package metadata from `0.1.2` to `0.1.3`.

### 2026-03-23 - 0.1.3 version bump and packaging follow-up

- Goal: move the workspace version to `0.1.3`, verify the versioned build metadata, and push the release path as far as the current shell environment allows.
- Files touched: `pom.xml`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: bump only `pom.xml` because `build-info.properties` is filtered from `${project.version}`; keep README / ReleaseChecklist release-artifact references on `0.1.2` until a fresh `0.1.3` installer is actually produced; treat the missing WiX toolchain as an environment blocker rather than a code issue.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q test`; confirmed `target\classes\cn\dbmcp\app\build-info.properties` reports `version=0.1.3`; `D:\apache-maven-3.9.14\bin\mvn.cmd -q javafx:run` stayed up until an intentional timeout; existing `target\jpackage\dbmcp\dbmcp.exe` stayed alive for an 8-second startup smoke.
- Follow-up: restore WiX on `PATH` and rebuild the `windows-installer` profile for a fresh `0.1.3` MSI; if a clean build is required first, release the current lock on `target\tools\plink.exe`.

### 2026-03-23 - 0.1.3 MSI rebuilt with WiX 3.14 path restored

- Goal: restore the known-good WiX environment in this shell and produce the fresh `0.1.3` Windows installer artifact.
- Files touched: `README.md`, `ReleaseChecklist.md`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: keep using the previously validated local WiX 3.14 payload at `C:\Users\LeeTo\AppData\Local\dbmcp-tools\wix314-bin`; prepend that directory ahead of the default WiX v6 path for packaging commands instead of changing the project build configuration.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q -Pwindows-installer -DskipTests package` with `PATH` prefixed by `C:\Users\LeeTo\AppData\Local\dbmcp-tools\wix314-bin`; output `D:\CodexsProjects\dbmcp\target\installer\dbmcp-0.1.3.msi`; SHA256 `D03D49827CD41A9F3052085520FC2B3FEDE2F497A80A37F627F152946D4C99CA`; existing packaged app `target\jpackage\dbmcp\dbmcp.exe` stayed alive for an 8-second startup smoke.
- Follow-up: install `dbmcp-0.1.3.msi` and rerun the installed-build smoke before treating `0.1.3` as the newly verified installer.

### 2026-03-23 - desktop shortcut restored in the 0.1.3 MSI

- Goal: fix the rebuilt installer so the optional desktop shortcut actually exists when the user selects it during MSI installation.
- Files touched: `pom.xml`, `ReleaseChecklist.md`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: add `--win-shortcut` beside `--win-shortcut-prompt` for the main installer flow; keep `dbmcp-mcp` as an auxiliary packaged executable but explicitly disable `win-shortcut` and `win-menu` in its launcher properties so only `dbmcp` is exposed as a user-facing shortcut.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q test`; `D:\apache-maven-3.9.14\bin\mvn.cmd -q -Pwindows-installer -DskipTests package` with `PATH` prefixed by `C:\Users\LeeTo\AppData\Local\dbmcp-tools\wix314-bin`; MSI table inspection confirmed `target\installer\dbmcp-0.1.3.msi` now contains one `DesktopFolder` shortcut and one Start menu shortcut for `dbmcp`, with component conditions `JP_INSTALL_DESKTOP_SHORTCUT` and `JP_INSTALL_STARTMENU_SHORTCUT`; new SHA256 `26F798D8CD65A5AD244C9EABD488E9DE776ED4F9A6F5955CD82B2272A1804A0C`.
- Follow-up: install the rebuilt `dbmcp-0.1.3.msi` on a clean machine and verify that selecting the desktop-shortcut option produces only a `dbmcp` desktop icon, not `dbmcp-mcp`.

### 2026-03-23 - 0.1.3 MSI rebuilt after EMAIL_BASIC refinement

- Goal: carry the fragment-aware email masking change all the way into the Windows installer artifact instead of leaving it only in the workspace/test state.
- Files touched: `ReleaseChecklist.md`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions: reuse the same local WiX 3.14 path and rebuild in-place as `0.1.3`; keep installer validation lightweight here because full regression had already passed before packaging.
- Validation: `D:\apache-maven-3.9.14\bin\mvn.cmd -q "-Dtest=cn.dbmcp.core.service.MaskTemplateEngineTest,cn.dbmcp.core.service.MaskingServiceTest,cn.dbmcp.core.service.MetadataServiceTest,cn.dbmcp.ui.MainWindowLiveDbClickFlowTest" test`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q test`, `D:\apache-maven-3.9.14\bin\mvn.cmd -q -Pwindows-installer -DskipTests package` with `PATH` prefixed by `C:\Users\LeeTo\AppData\Local\dbmcp-tools\wix314-bin`; output `D:\CodexsProjects\dbmcp\target\installer\dbmcp-0.1.3.msi`; SHA256 `4A153F0A602AF3BEDF74DE2172969254D8E9AAD77CEBEA900900F9D00468DEA4`.
- Follow-up: install this rebuilt MSI on the target machine and manually verify the updated email masking examples in the real desktop preview, especially free-text values containing more than one mailbox.

### 2026-03-24 - phase-2 MCP write design notes

- Goal: capture the recommended architecture for a future MCP write phase before code work starts.
- Files likely to change when implementation begins: `src/main/java/cn/dbmcp/config/AppSettings.java`, `src/main/java/cn/dbmcp/app/AppContext.java`, `src/main/java/cn/dbmcp/core/store/ProfileRepository.java`, `src/main/java/cn/dbmcp/core/store/SQLiteProfileRepository.java`, `src/main/java/cn/dbmcp/mcp/McpJsonRpcServer.java`, `src/main/java/cn/dbmcp/ui/NavicatWorkspaceWindow.java`, `src/main/java/cn/dbmcp/core/adapter/DatabaseAdapter.java`, adapter implementations, MCP tests, and UI smoke tests.
- Key decisions:
  - Keep the permission check server-side. Exported MCP config should not be treated as the source of truth for write permission.
  - The current MCP server is launched as a separate process and loads `AppContext` from disk on startup, so a future write gate must not rely only on in-memory desktop state.
  - Recommended permission shape is `global desktop switch` plus `per-profile allow-write switch`, with effective permission = both enabled. This is safer than a single global switch because exported MCP configs already bind to one profile via `DBMCP_PROFILE_ID`.
  - If the implementation wants write permission to react while an IDE-kept MCP process is still alive, `McpJsonRpcServer` should re-read persisted write settings on each write-tool call instead of trusting only the startup snapshot in `context.settings()`.
  - Prefer a narrow first release. A relational-first write path is much cheaper than forcing one cross-engine mutation contract for JDBC + MongoDB + Redis in the first cut.
  - If raw SQL is introduced, keep it explicitly high-risk, gate it behind the desktop switch, and consider a dry-run / confirm flow plus local audit logging because this product currently has no write audit surface.
- Validation: not run; this session only captured design guidance and pitfalls for the future implementation.
- Follow-up: when phase-2 coding starts, decide whether the first shipped scope is `relational write only` or `full eight-engine write support`, and lock the MCP tool contract before updating README / user help.

### 2026-03-25 - phase-2 relational MCP write implementation

- Goal: ship the first controlled MCP write path with persisted desktop authorization, conservative SQL analysis, DDL confirmation, local audit logging, and UI/MCP/test coverage.
- Files touched: `README.md`, `src/main/java/cn/dbmcp/app/AppContext.java`, `src/main/java/cn/dbmcp/config/AppSettings.java`, `src/main/java/cn/dbmcp/core/adapter/AbstractJdbcAdapter.java`, `src/main/java/cn/dbmcp/core/adapter/DatabaseAdapter.java`, `src/main/java/cn/dbmcp/core/model/McpWriteAudit.java`, `src/main/java/cn/dbmcp/core/model/SqlChangeAnalysis.java`, `src/main/java/cn/dbmcp/core/model/SqlRiskLevel.java`, `src/main/java/cn/dbmcp/core/model/SqlStatementClass.java`, `src/main/java/cn/dbmcp/core/model/WriteExecutionResult.java`, `src/main/java/cn/dbmcp/core/service/SqlChangeAnalyzer.java`, `src/main/java/cn/dbmcp/core/service/WriteService.java`, `src/main/java/cn/dbmcp/core/store/ProfileRepository.java`, `src/main/java/cn/dbmcp/core/store/SQLiteProfileRepository.java`, `src/main/java/cn/dbmcp/mcp/McpJsonRpcServer.java`, `src/main/java/cn/dbmcp/ui/NavicatWorkspaceWindow.java`, `src/test/java/cn/dbmcp/core/service/MetadataServiceTest.java`, `src/test/java/cn/dbmcp/core/service/SqlChangeAnalyzerTest.java`, `src/test/java/cn/dbmcp/core/service/WriteServiceTest.java`, `src/test/java/cn/dbmcp/core/store/SQLiteProfileRepositoryTest.java`, `src/test/java/cn/dbmcp/mcp/McpJsonRpcServerTest.java`, `src/test/java/cn/dbmcp/ui/MainWindowSmokeTest.java`, `Plan.md`, `Implement.md`, `Documentation.md`.
- Key decisions:
  - Keep the permission model as `global desktop switch + per-profile switch`, both defaulting to off and both required for execution.
  - Keep the external MCP surface raw-SQL-based for speed, but introduce a reusable internal `SqlChangeAnalyzer` so future structured tools can share the same gatekeeping rules.
  - Limit the first write release to relational engines only, even though the UI-level authorization copy is global.
  - Require `confirmed=true` for every DDL execution, while DML remains single-step once desktop permissions are enabled.
  - Save only normalized-SQL hashes plus metadata in `mcp_write_audit`; do not persist raw SQL text.
  - Re-read persisted app/profile write settings on every `execute_change_sql` / `validate_change_sql` call instead of trusting `context.settings()` snapshots.
- Implementation notes:
  - `SqlChangeAnalyzer` strips comments/strings conservatively, rejects multi-statement input, blocks transaction/privilege/query verbs, blocks account/database-level DDL, and currently allows only clearly classifiable `ALTER ... ADD` / `ALTER ... DROP`.
  - `WriteService` delegates execution only to adapters that explicitly support write SQL. The JDBC base adapter now wraps execution in `autoCommit=false`, commits on success, and rolls back on failure.
  - Desktop UI now exposes `#global-mcp-write-checkbox` and `#profile-mcp-write-checkbox` beside the MCP export area, with Chinese-first guidance explaining the confirm-first DDL workflow.
  - Export/help copy now states that MCP export only launches the server and never grants write permission by itself.
- Validation:
  - `D:\apache-maven-3.9.14\bin\mvn.cmd -q -DskipTests compile`
  - `D:\apache-maven-3.9.14\bin\mvn.cmd -q test`
- Follow-up:
  - Run one manual relational write smoke through a real IDE-driven MCP session, especially to confirm that desktop toggle changes take effect against an already-running MCP process.
  - Decide later whether to extend DDL classification beyond the current fail-closed `ALTER ... ADD / DROP` coverage or to add higher-level structured tools instead.

### 2026-03-25 - live PostgreSQL MCP write verification

- Goal: verify the shipped MCP write surface against a real relational database instead of stopping at unit and repository-level tests.
- Environment used: PostgreSQL 16 on `192.168.141.128:5432`, database `appdb`, schema `public`, username `dbmcp`, password `dbmcp123` (already recorded in `vm上面安装的数据库.md`).
- Verification performed:
  - Confirmed baseline connectivity with `java -cp "target\\classes;target\\lib\\*" cn.dbmcp.tools.ConnectionSmokeMain --dbType POSTGRESQL --host 192.168.141.128 --port 5432 --database appdb --schema public --username dbmcp --password dbmcp123 --table dbmcp_ui_preview_sample`.
  - Ran an ad-hoc isolated MCP smoke harness (temporary file outside the repo) that created a local saved profile, enabled the desktop write gates in SQLite, and exercised:
    - `validate_change_sql` for `CREATE`, `ALTER ... ADD`, and `DROP`
    - `execute_change_sql` rejection for DDL without `confirmed=true`
    - successful `CREATE -> INSERT -> UPDATE -> ALTER -> DELETE -> DROP` against a temporary table in `public`
    - post-operation verification through live PostgreSQL queries
    - audit verification showing 6 successful `mcp_write_audit` rows, with 3 `confirmed_by_client=1` DDL rows
  - Ran a second ad-hoc long-lived MCP harness using a single server process over piped JSONL I/O and confirmed that changing persisted write settings between requests immediately changed `validate_change_sql` / `execute_change_sql` behavior without restarting the server.
- Key outcomes:
  - The current MCP write contract works end-to-end on live PostgreSQL.
  - `confirmed=true` is enforced for DDL in the real server path, not just in unit tests.
  - The server-side “re-read persisted settings per call” design is now live-verified, not only reasoned about.
- Follow-up:
  - Still do one GUI click-through of the desktop write toggles and export/help copy on a real relational connection, because this live smoke drove the persistence layer programmatically rather than through JavaFX controls.

### 2026-03-25 - live JavaFX PostgreSQL write-toggle verification

- Goal: close the remaining GUI coverage gap for phase-2 MCP write by exercising the desktop write toggles and guidance copy through the real JavaFX shell against PostgreSQL.
- Files touched: `src/test/java/cn/dbmcp/ui/MainWindowLiveDbClickFlowTest.java`, `Plan.md`, `Implement.md`, `Documentation.md`, `ReleaseChecklist.md`.
- Key decisions:
  - Reuse the existing opt-in live database JavaFX flow instead of adding a second dedicated GUI test class, so one test now covers connection info, MCP export preview, write toggles, schema/object drill-down, preview rows, and manual rule refresh in one pass.
  - Make the live test assert both desktop write checkboxes persist back to SQLite before continuing with the rest of the object workflow.
  - Check for `validate_change_sql` and `confirmed=true` guidance in both the main connection pane and the export preview dialog so the user-facing confirm-first DDL contract stays covered.
  - Align the test's schema selector helper with `NavigationEntry.cellId()`: schema node ids always include a catalog slot, and non-SQL Server trees therefore use the `empty-<schema>` shape.
- Validation:
  - `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile resources:testResources compiler:testCompile surefire:test "-Dtest=cn.dbmcp.ui.MainWindowLiveDbClickFlowTest" "-Ddbmcp.liveUiTest=true" "-Ddbmcp.liveUiDbType=POSTGRESQL" "-Ddbmcp.liveUiHost=192.168.141.128" "-Ddbmcp.liveUiPort=5432" "-Ddbmcp.liveUiDatabase=appdb" "-Ddbmcp.liveUiSchema=public" "-Ddbmcp.liveUiUsername=dbmcp" "-Ddbmcp.liveUiPassword=dbmcp123" "-Ddbmcp.liveUiTable=dbmcp_ui_preview_sample" "-Ddbmcp.liveUiExpectedRows=3"`
  - `D:\apache-maven-3.9.14\bin\mvn.cmd -q test`
- Follow-up:
  - The remaining release-time gap is human eyes-on manual smoke (`javafx:run` or installed build), not automated regression coverage.

### 2026-03-25 - phase-2 MCP write release-hardening and 0.1.4 packaging

- Goal: close the final release-review blockers on the new MCP write feature, then cut a fresh `0.1.4` installer artifact.
- Files touched: `pom.xml`, `README.md`, `ReleaseChecklist.md`, `Plan.md`, `Implement.md`, `Documentation.md`, `src/main/java/cn/dbmcp/app/AppContext.java`, `src/main/java/cn/dbmcp/core/service/WriteService.java`, `src/main/java/cn/dbmcp/mcp/McpJsonRpcServer.java`, `src/test/java/cn/dbmcp/core/service/SqlChangeAnalyzerTest.java`, `src/test/java/cn/dbmcp/core/service/WriteServiceTest.java`, `src/test/java/cn/dbmcp/mcp/McpJsonRpcServerTest.java`, `src/test/java/cn/dbmcp/ui/MainWindowSmokeTest.java`.
- Key decisions:
  - Treat local audit persistence as best-effort after the remote write commits. A failed audit insert must not flip the end-user result back to “failed”, because that invites unsafe retries.
  - Sanitize SQL execution failures down to `SQLState` plus vendor `Code` before they reach MCP clients or `mcp_write_audit.error_message`; do not echo raw database exception text that may contain SQL/value literals.
  - Keep the DDL policy conservative for `0.1.4`: explicitly allow only `CREATE TABLE/INDEX`, `ALTER TABLE ... ADD/DROP`, `DROP TABLE/VIEW/INDEX`, `TRUNCATE TABLE`, and `RENAME TABLE/VIEW/INDEX`, while rejecting query-backed `CREATE ... AS SELECT` shapes.
  - Save global settings before mutating `AppContext.settings` so a failed persistence step cannot leave the desktop UI showing a write-toggle state that the server will not honor.
  - Stabilize the SQL Server JavaFX smoke by giving the business-schema lookup a longer wait budget under full-suite load.
- Validation:
  - `D:\apache-maven-3.9.14\bin\mvn.cmd -q "-Dtest=cn.dbmcp.core.service.SqlChangeAnalyzerTest,cn.dbmcp.core.service.WriteServiceTest,cn.dbmcp.mcp.McpJsonRpcServerTest" test`
  - `D:\apache-maven-3.9.14\bin\mvn.cmd -q test`
  - `D:\apache-maven-3.9.14\bin\mvn.cmd -q -Pwindows-installer -DskipTests package`
  - `Get-FileHash target\installer\dbmcp-0.1.4.msi -Algorithm SHA256`
- Outcomes:
  - New installer artifact: `D:\CodexsProjects\dbmcp\target\installer\dbmcp-0.1.4.msi`
  - SHA256: `1775BA77F6781889B4EFDC9C5B28A7E3453277B994779A57DD199BD4DC99F0A8`
- Follow-up:
  - Final release sign-off is now a human smoke pass on the installed `0.1.4` build, not a missing code/test/package step.

### 2026-03-25 - installed-build upgrade verification on this workstation

- Goal: verify the real local install state before release and upgrade the machine from the existing installed build to `0.1.4`.
- Findings before upgrade:
  - `D:\dbmcp\dbmcp.exe` was actually `0.1.2` on disk (`FileVersion/ProductVersion=0.1.2`), even though the workspace conversation had assumed a newer local install.
  - Existing installed layout already lived under `D:\dbmcp`, with `dbmcp.exe` and `dbmcp-mcp.exe` present.
- Actions:
  - Installed `D:\CodexsProjects\dbmcp\target\installer\dbmcp-0.1.4.msi` in place via `msiexec /i ... /qn INSTALLDIR=D:\dbmcp`.
  - Re-checked installed file versions for both `D:\dbmcp\dbmcp.exe` and `D:\dbmcp\dbmcp-mcp.exe`.
  - Ran an installed-path MCP handshake directly against `D:\dbmcp\dbmcp-mcp.exe` and confirmed `serverInfo.version=0.1.4`.
  - Started `D:\dbmcp\dbmcp.exe`, confirmed it stayed alive for a short smoke interval, then stopped it.
  - Checked installed shortcuts under the current user profile.
- Validation:
  - `msiexec /i D:\CodexsProjects\dbmcp\target\installer\dbmcp-0.1.4.msi /qn INSTALLDIR=D:\dbmcp /L*v D:\CodexsProjects\dbmcp\target\installer\dbmcp-0.1.4-install.log`
  - PowerShell `VersionInfo` checks on `D:\dbmcp\dbmcp.exe` and `D:\dbmcp\dbmcp-mcp.exe`
  - Direct stdio MCP handshake against installed `D:\dbmcp\dbmcp-mcp.exe`
- Outcomes:
  - Installed GUI launcher version: `0.1.4`
  - Installed MCP launcher version: `0.1.4`
  - Installed MCP handshake version: `0.1.4`
  - Start menu shortcut present: `C:\Users\LeeTo\AppData\Roaming\Microsoft\Windows\Start Menu\Programs\dbmcp\dbmcp.lnk`
  - No `dbmcp-mcp` Start menu shortcut was created
- Follow-up:
  - If release sign-off still wants eyes-on GUI confirmation, do one manual click-through from the installed `D:\dbmcp\dbmcp.exe` build rather than the workspace launcher.

### 2026-03-25 - add repository MIT license metadata

- Goal: make the repository explicitly open-source by adding a standard MIT license file and matching project metadata.
- Files touched: `LICENSE`, `README.md`, `pom.xml`, `Documentation.md`, `Implement.md`.
- Key decisions:
  - Use the standard MIT License template so GitHub can recognize the repository license automatically.
  - Use `LeeTom208` as the copyright holder, matching the configured Git author identity on this workstation.
  - Keep the README wording minimal and expose the same license through Maven metadata.
- Validation: not run; this change only adds repository/license metadata and does not affect runtime behavior.

### 2026-07-31 - 0.1.5 AI SQL query release packaging and local upgrade

- Goal: package the completed read-only SQL MCP feature and upgrade the existing local installation without losing profiles, masking rules, or encrypted connection credentials.
- Actions:
  - Stopped the four running legacy `dbmcp-mcp.exe` processes before taking the user-data backup.
  - Backed up `%USERPROFILE%\.dbmcp\dbmcp.sqlite` and `master.key` to `C:\Users\LeeTo\Desktop\dbmcp-backup-20260731-122915`.
  - Bumped `pom.xml` from `0.1.4` to `0.1.5`; the filtered build metadata reports `version=0.1.5`.
  - Built the app-image and MSI with the existing `windows-installer` profile and stable upgrade UUID.
  - Installed `target\installer\dbmcp-0.1.5.msi` per-user; the installed launchers are under `C:\Users\LeeTo\AppData\Local\dbmcp`.
- Validation:
  - `mvn -q -DskipTests compile` passed.
  - `mvn -q test` passed on the third run: 125 tests, 1 skipped. Two earlier runs showed different JavaFX timing failures and were treated as transient environment flakiness.
  - Packaged launcher smoke passed, including MCP initialize/tools/list/shutdown.
  - Installed launcher smoke passed with exit code 0 and empty stderr; `tools/list` includes `validate_query_sql` and `execute_query_sql`.
  - MSI installation returned exit code 0; installed GUI and MCP launcher file versions are both `0.1.5`.
- Outcomes:
  - Installer: `D:\CodexProjects\dbmcp\target\installer\dbmcp-0.1.5.msi`.
  - SHA256: `7CF64AE25E805AF9805737BF7F323FB2D5D77BAECBE33EC279BC321AC21D5AF9`.
- Follow-up: re-export MCP configuration from the new installed app, enable the global and connection query gates explicitly, then perform one real PostgreSQL/MySQL query smoke. The live database smoke remains unverified because the configured database endpoints were previously unreachable.
