<!-- Managed by $project-memory-bootstrap -->
# Documentation.md

Last updated: 2026-10-27

## 2026-10-27 GitHub Publication

- Public release: https://github.com/864326082/dbmcp/releases/tag/0.1.5; tag points to `f8c79c3`.
- Published asset `dbmcp-0.1.5.msi` is 101,765,704 bytes; GitHub asset digest matches SHA256 `7CF64AE25E805AF9805737BF7F323FB2D5D77BAECBE33EC279BC321AC21D5AF9`.
- Publication was explicitly approved by the maintainer despite three unresolved JavaFX regression failures in the current 125-test run (one additional test skipped). See `Plan.md` for remaining validation work.
- This workstation currently has the JDK/Maven paths used in the July implementation notes, rather than the original bootstrap paths: `D:\Program Files\jdk-21.0.10+7` and `D:\Program Files\apache-maven-3.8.4\bin\mvn.cmd`.

## Durable Project Facts

- Runtime: Java 21
- JDK path used for validation: `D:\Program Files\Eclipse Adoptium\jdk-21.0.10.7-hotspot`
- Project name: `dbmcp`
- Repository license: `MIT`
- Build tool: Maven 3.9.14 at `D:\apache-maven-3.9.14\bin\mvn.cmd`
- Desktop UI: JavaFX
- Local state store: SQLite
- MCP transport: stdio JSON-RPC

## 2026-07-31 Release Upgrade

- Release version: `0.1.5`.
- Installer: `D:\CodexProjects\dbmcp\target\installer\dbmcp-0.1.5.msi`.
- Installer SHA256: `7CF64AE25E805AF9805737BF7F323FB2D5D77BAECBE33EC279BC321AC21D5AF9`.
- Verified per-user install: `C:\Users\LeeTo\AppData\Local\dbmcp`.
- Before installation, back up `%USERPROFILE%\.dbmcp\dbmcp.sqlite` and `master.key` together; this run's backup is `C:\Users\LeeTo\Desktop\dbmcp-backup-20260731-122915`.
- After upgrading, re-export MCP settings from the installed desktop app because clients may still reference a previous launcher path.
- Query authorization remains off by default and independent of MCP write authorization; enable both the global and connection-level query switches before using `execute_query_sql`.

## Validation Commands

- In shells that do not inherit Java automatically:
  - PowerShell:
    `$env:JAVA_HOME='D:\Program Files\Eclipse Adoptium\jdk-21.0.10.7-hotspot'; $env:Path="$env:JAVA_HOME\bin;$env:Path"`
- Compile:
  - `D:\apache-maven-3.9.14\bin\mvn.cmd -q -DskipTests compile`
- Fast compile without launcher regeneration:
  - `D:\apache-maven-3.9.14\bin\mvn.cmd -q resources:resources compiler:compile`
- Tests:
  - `D:\apache-maven-3.9.14\bin\mvn.cmd -q test`
- Targeted JavaFX click-flow smoke:
  - `D:\apache-maven-3.9.14\bin\mvn.cmd -q "-Dtest=cn.dbmcp.ui.MainWindowSmokeTest" test`
- Opt-in live DB JavaFX click-flow:
  - `D:\apache-maven-3.9.14\bin\mvn.cmd -q "-Dtest=cn.dbmcp.ui.MainWindowLiveDbClickFlowTest" "-Ddbmcp.liveUiTest=true" test`
  - For the current PostgreSQL VM path, add `-Ddbmcp.liveUiDbType=POSTGRESQL -Ddbmcp.liveUiHost=192.168.141.128 -Ddbmcp.liveUiPort=5432 -Ddbmcp.liveUiDatabase=appdb -Ddbmcp.liveUiSchema=public -Ddbmcp.liveUiUsername=dbmcp -Ddbmcp.liveUiPassword=dbmcp123 -Ddbmcp.liveUiTable=dbmcp_ui_preview_sample -Ddbmcp.liveUiExpectedRows=3`
- Seed retained Dameng sample data for the live UI flow:
  - `D:\apache-maven-3.9.14\bin\mvn.cmd -q -Dexec.mainClass=cn.dbmcp.tools.SeedLiveUiDataMain exec:java`
- Seed all supported VM engines with release-style sample data:
  - `D:\apache-maven-3.9.14\bin\mvn.cmd -q -Dexec.mainClass=cn.dbmcp.tools.SeedSupportedDbSamplesMain exec:java`
- MCP startup:
  - `D:\apache-maven-3.9.14\bin\mvn.cmd -q -Dexec.mainClass=cn.dbmcp.Main -Dexec.args="mcp" exec:java`
- Local launcher after build:
  - `D:\CodexsProjects\dbmcp\target\dbmcp.cmd`
  - `D:\CodexsProjects\dbmcp\target\dbmcp-mcp.cmd mcp`
- Single-connection smoke:
  - `D:\apache-maven-3.9.14\bin\mvn.cmd -q -Dexec.mainClass=cn.dbmcp.tools.ConnectionSmokeMain -Dexec.args="--dbType MYSQL --host 127.0.0.1 --port 3306 --database appdb --schema appdb --username dbmcp --password dbmcp123" exec:java`
- MCP handshake smoke:
  - Send Content-Length framed JSON-RPC messages for `initialize`, `tools/list`, and `shutdown` to the command above.
- Desktop UI:
  - `D:\apache-maven-3.9.14\bin\mvn.cmd javafx:run`
- MongoDB smoke:
  - `D:\apache-maven-3.9.14\bin\mvn.cmd -q -Dexec.mainClass=cn.dbmcp.tools.ConnectionSmokeMain -Dexec.args="--dbType MONGODB --host 192.168.141.128 --port 27017 --database appdb --table dbmcp_ui_preview_sample" exec:java`
- Refresh launcher runtime libs after dependency changes:
  - `D:\apache-maven-3.9.14\bin\mvn.cmd -q dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=target/lib`

## Product Surface To Preserve

- JavaFX desktop flow for connection management, Navicat-style schema/object browsing, table-centric masking-rule CRUD, and MCP export preview
- Keep a single MCP tool contract even as non-relational backends expand underneath it; MongoDB and Redis must stay reachable through `load_schemas`, `load_tables`, `load_columns`, and `preview_data`
- JavaFX desktop shell should use the native Windows title-bar close button and menu `退出`; do not reintroduce a duplicate in-app close button unless the product direction changes again
- The right information pane should retain the connection-level automatic sensitive-column masking toggle, the global sensitive-keyword editor, and compact MCP export controls; the full MCP JSON preview now lives in a popup dialog instead of a permanently embedded right-pane text area
- Table detail tabs should retain the column-state grid, automatic-match echo, right-side rule editor, and masked preview flow
- The connection editor should adapt by database type: smart default-port replacement, type-specific database/service wording, type-specific schema prompt, and SQL Server `dbo` as a suggestion that does not overwrite user-entered custom schema text
- SQL Server desktop browsing should use `连接 -> 数据库 -> Schema -> 对象` when the connection leaves `数据库名` blank, and fixed-database SQL Server connections should only show the configured database node
- SQL Server should default to hiding system catalogs/schemas (`master/model/msdb/tempdb`, `sys/INFORMATION_SCHEMA/guest/db_*`) unless the left-pane “显示系统对象” toggle is enabled
- MongoDB should use `数据库 / 集合 / 字段` wording in the desktop shell, and Redis should use `逻辑库 / 键 / 字段` wording or key-type-specific terminology where appropriate
- JavaFX desktop startup should remain non-maximized by default and size itself from the primary screen's visual bounds instead of covering the Windows taskbar
- MCP tool surface: `list_profiles`, `load_schemas`, `load_tables`, `load_columns`, `preview_data`, `validate_change_sql`, `execute_change_sql`, `export_mcp_config`
- Masking behavior is now default-visible for unmatched columns; precedence is `manual rule > automatic sensitive template > default visible`
- Automatic masking now also covers three newer categories: `名称类`, `密码类`, and `账号标识类`
- `NAME` automatic masking is now scope-gated by default, with the current defaults `table=BIZ_*;column=name` and `table=SYS_USER;column=name`
- Exported MCP config prefers a generated `target/dbmcp-mcp.cmd` launcher when runtime assets are present and falls back to Maven exec otherwise; `DBMCP_PROFILE_ID` remains the default profile hint
- Export targets currently include `KIRO`, `CURSOR`, `TRAE`, `CLAUDE_CODE`, and `CODEX`; Trae uses the same exported `mcpServers` JSON shape and suggests `trae-mcp.json`
- The desktop shell is now a Navicat-style three-pane workflow: left navigation tree, center object workspace, right information pane.
- Codex should decide whether to use subagents based on task complexity, coupling, and parallelizable slices; use them when they reduce friction, not as a default ritual.

## Documentation Update Rules

- Update `README.md` when installation, validation, or usage examples change.
- Update `ReleaseChecklist.md` when the release smoke path, active sample objects, or VM container-switch routine changes.
- Update examples and troubleshooting notes when a new workflow or failure mode becomes important.
- Document any future Dameng driver version bump or packaging change clearly.

## Cross-Session Handoff Checklist

- Move the current objective and next action into `Plan.md`
- Append important touched files and decisions to `Implement.md`
- Record newly discovered pitfalls, commands, or conventions here
- Keep `Prompt.md` aligned with the current standing context

## Known Pitfalls

- The shell used by Codex may not inherit `JAVA_HOME` even when Java works in an interactive terminal window; set it explicitly before Maven commands.
- SQLite cascade deletes require `PRAGMA foreign_keys = ON` per connection; repository code now does this in `open()`.
- Malformed persisted `preview.limit` or `active.profile.id` settings should fall back safely instead of crashing startup.
- `javafx:run` is interactive and not well-suited to non-blocking automation; treat it as a manual smoke check when UI verification matters.
- Updated 2026-03-20: JavaFX smoke tests on Windows should isolate dbmcp state through `dbmcp.userDataDir` instead of changing `user.home`, otherwise `.openjfx` cache DLLs can make temp directories undeletable.
- The current environment initially saw timeouts to `192.168.141.128` on 2026-03-20; after the VM restart, Oracle, 达梦, SQL Server compatible endpoint, and MySQL all became reachable for smoke validation.
- The custom app header is user-visible UI surface; regressions like removing an obvious close affordance should be treated as product issues, not cosmetic differences.
- Updated 2026-03-20: SQL Server compatible endpoint, Oracle, 达梦, and MySQL all completed CLI smoke successfully from this environment.
- Updated 2026-03-20: for the validated Dameng VM setup, leave the database/service field blank; appending `DAMENG` in the URL path is not required and was less compatible than omitting it.
- Updated 2026-03-20: the generated local launcher depends on `target/classes` and `target/lib/*.jar`; it is available after compile/test when the dependency copy goal runs.
- Updated 2026-03-20: the generated launcher now defaults to the build-time `java.exe` path and supports `JAVA_HOME` override, which makes it more reliable in shells where `java` is not on `PATH`.
- Updated 2026-03-21: desktop GUI launch and MCP launch are now intentionally split. `target\dbmcp.cmd` uses `javaw.exe` so the desktop app does not keep an attached console window, while `target\dbmcp-mcp.cmd` still uses `java.exe` because MCP stdio needs a console-capable process.
- Updated 2026-03-21: `target\dbmcp.cmd` and `target\dbmcp-mcp.cmd` are generated in the Maven `compile` lifecycle via `maven-antrun-plugin`; running `compiler:compile` alone is useful for quick code validation but does not refresh those launcher scripts.
- Updated 2026-03-20: `MainWindowSmokeTest` isolates app state with `-Ddbmcp.userDataDir=...`; on Windows, redirecting JavaFX through a JUnit temp home was less reliable because `.openjfx` may cache DLLs there.
- Updated 2026-03-20: replaying raw keyboard input through Robot was not reliable under the current Windows input-method setup; the stable compromise was to use Robot for real clicks and then write text into the focused `TextInputControl`.
- Updated 2026-03-20: JavaFX test support now sets `Platform.setImplicitExit(false)` so closing the in-app window does not tear down the FX thread before test cleanup finishes.
- Updated 2026-03-20: `JavaFxRobotTestSupport.waitUntil()` already evaluates its predicate on the FX thread; do not nest another `runOnFxThread()` call inside that predicate or the test can deadlock on the 20-second FutureTask timeout.
- Updated 2026-03-20: `MainWindowLiveDbClickFlowTest` is intentionally opt-in and currently defaults to Dameng `192.168.141.128:5236`, `SYSDBA`, table `DBMCP_UI_PREVIEW_SAMPLE`.
- Updated 2026-03-20: automatic sensitive-column masking is per-connection and defaults to off; users must enable it in the mask-rule page before previewing future-sensitive columns through the desktop UI.
- Updated 2026-03-20: manual `mask_rules` still win over automatic sensitive-column matching; the automatic path only fills the gap when no persisted rule matches a column.
- Updated 2026-03-20: the live preview click-flow now enables automatic sensitive-column masking in the UI and verifies masked `PHONE_NO` / `EMAIL` values instead of pre-seeding an `ALLOW` rule.
- Updated 2026-03-20: `SeedLiveUiDataMain` creates and retains `SYSDBA.DBMCP_UI_PREVIEW_SAMPLE` with three sample rows; do not delete those rows if you still need manual release testing.
- Updated 2026-03-20: `mvn javafx:run` stayed alive for a 20-second startup smoke from this environment, which confirms launch stability but does not replace a human click-through.
- Updated 2026-03-20: application startup should size the initial JavaFX scene from `Screen.getPrimary().getVisualBounds()` rather than a fixed `1600 x 980`, otherwise higher Windows scaling can make the app look maximized and hide the taskbar.
- Updated 2026-03-20: the current UI direction is a Navicat-style object browser and table-centric masking workflow, not a generic admin dashboard.
- Updated 2026-03-20: subagents are an optional implementation tool; choose them when the task is meaningfully parallelizable or loosely coupled.
- Updated 2026-03-20: some JDBC adapters may return `TableMetadata.schemaName()` as blank; the desktop shell should fall back to the currently selected Schema when opening a table detail tab.
- Updated 2026-03-20: do not run multiple Maven test commands in parallel on Windows in this repo; `maven-dependency-plugin:copy-dependencies` writes into `target/lib` during the build and can trip file-lock failures when two Maven processes overlap.
- Updated 2026-03-20: the reliable Navicat-like left-tree path is now “expand connection -> expand schema -> schema prefetches objects -> expand `表`”; `MainWindowLiveDbClickFlowTest` now covers that exact path before it opens the center object pane.
- Updated 2026-03-21: automatic sensitive matches no longer use a fixed `******` replacement by default; they now map to typed partial-mask templates such as `PHONE_CN -> 139****6124` and `EMAIL_BASIC -> 85****7@e******.com`.
- Updated 2026-03-23: `EMAIL_BASIC` is now fragment-aware. It can mask embedded ASCII email snippets inside longer text, keeps local-part separators (`.`, `_`, `-`), fully masks `+tag` suffixes, and preserves the first visible domain character plus the final suffix (with a two-label heuristic for common ccTLD patterns like `com.cn` and `co.uk`).
- Updated 2026-03-22: name-like columns (`name`, `项目名称`, `论文标题` etc.) now map to `SensitiveType.NAME` and use `MaskTemplate.NAME_EDGE`; short Chinese names keep the first and last character when possible.
- Updated 2026-03-22: password-like columns (`password`, `pwd`, `登录密码` etc.) now map to `SensitiveType.PASSWORD` and intentionally use `MASK_FIXED + ******` instead of a partial template.
- Updated 2026-03-22: account-identifier columns (`account`, `employee_no`, `zgh`, `职工号` etc.) now map to `SensitiveType.ACCOUNT_ID` and use `MaskTemplate.ACCOUNT_EDGE`.
- Updated 2026-03-22: for `NAME`, `PASSWORD`, and `ACCOUNT_ID`, ASCII keyword matching is intentionally stricter than the older phone/email/address matching path. These categories match exact names, trailing tokens, or token sequences so fields like `project_name` and `login_password` are caught without broad false positives such as `filename`, `password_hint`, or `account_status`.
- Updated 2026-03-21: `SensitiveColumnSettings` now persists grouped JSON under `sensitive.column.category_keywords`; legacy flat newline values are migrated on read, and uncategorized leftovers must be resolved before saving.
- Updated 2026-03-21: `mask_rules` now has an additive `mask_template` column so hand-authored template rules can persist without breaking existing SQLite files.
- Updated 2026-03-21: both the desktop preview and MCP `preview_data` now surface unmatched non-sensitive columns by default; this is an intentional product behavior change from the earlier default-deny model.
- Updated 2026-03-23: scope-aware sensitive settings are persisted under `sensitive.column.scoped_only_types` and `sensitive.column.scope_rules` in `app_settings`; grouped keyword JSON remains under `sensitive.column.category_keywords`.
- Updated 2026-03-23: the sensitive-keyword dialog now validates scope rules before closing. Invalid scope-rule input should show a warning and keep the dialog state intact for correction.
- Updated 2026-03-23: the workspace version is now `0.1.3`; `src/main/resources/cn/dbmcp/app/build-info.properties` remains filtered from `${project.version}`, so Maven compile/test regenerates the MCP-reported version automatically.
- Updated 2026-03-23: SQL Server navigation is now catalog-aware only in the desktop shell. `NavigationEntry` ids for schema/category/object nodes include `catalogName`, and `MetadataService` / adapter APIs now accept an optional catalog parameter so the UI can locate tables by `catalog + schema + table`.
- Updated 2026-03-23: `AppSettings` persists `navigation.show_system_objects`; the checkbox in the left pane is a global preference, not a per-connection setting.
- Updated 2026-03-23: the automated SQL Server UI smoke now expects `#nav-node-schema-<catalog>-<schema>` selectors, and the opt-in live UI test requires `-Ddbmcp.liveUiDatabase=...` when targeting SQL Server.
- Updated 2026-03-23: Oracle / 达梦 `CLOB` preview values must be materialized before the JDBC result set closes. `AbstractJdbcAdapter.previewRows()` now converts `Clob` / `Blob` / `SQLXML` to Java scalars on read, and `MaskingService` keeps a fallback normalization path for any residual JDBC LOB object.
- Updated 2026-03-23: in PowerShell, pass the app-image skip property as `'-Ddbmcp.skip.msi=true'` when invoking Maven; otherwise the dotted property name may be misparsed.
- Updated 2026-03-23: this workstation still has a working WiX 3.14 tool payload at `C:\Users\LeeTo\AppData\Local\dbmcp-tools\wix314-bin`. The default shell `PATH` may surface WiX v6 first, so prepend the WiX 3.14 directory before running the `windows-installer` profile.
- Updated 2026-03-25: with the WiX 3.14 path restored, the current release artifact is `D:\CodexsProjects\dbmcp\target\installer\dbmcp-0.1.4.msi`, SHA256 `1775BA77F6781889B4EFDC9C5B28A7E3453277B994779A57DD199BD4DC99F0A8`.
- Updated 2026-03-25: this workstation's installed build at `D:\dbmcp` was still `0.1.2` before the final release smoke. It has now been upgraded in place to `0.1.4`, and both installed launchers plus the installed MCP handshake report `0.1.4`.
- Updated 2026-03-25: the repository root now includes a standard MIT `LICENSE` file, and `README.md` plus `pom.xml` expose the same license metadata for GitHub and Maven consumers.
- Updated 2026-03-23: in the two-step `jpackage` flow used here (`app-image` then `msi`), `--win-shortcut-prompt` alone did not emit a `DesktopFolder` shortcut. Keep `--win-shortcut` on the main MSI command, and explicitly set `win-shortcut=false` plus `win-menu=false` in `dbmcp-mcp.properties` so the auxiliary MCP launcher does not create user-facing shortcuts.
- Updated 2026-03-23: `mvn clean` is currently blocked by a lock on `target\tools\plink.exe`; if a fully clean rebuild is needed, release that file handle first.
- Updated 2026-03-24: GitHub rejects this project's packaged outputs when they are committed into normal history because `target\installer\*.msi` exceeds the recommended blob size and packaged runtime files such as `target\jpackage\**\runtime\lib\modules` exceed the hard 100 MiB limit. Keep `target/` ignored in Git, and publish installers through GitHub Releases instead of repository history.
- Updated 2026-03-21: preview rows must be normalized into plain serializable scalars before they are returned through MCP. Oracle JDBC can surface values such as `oracle.sql.TIMESTAMP`; those should be converted to strings instead of being passed through as driver objects.
- Updated 2026-03-21: the table-detail preview grid should estimate each column width from the header plus sample values and allow horizontal scrolling, rather than stretching the first short column across most of the pane.
- Updated 2026-03-21: Trae CN in the current Windows environment appears to parse stdio output as line-delimited JSON rather than MCP `Content-Length` frames; the `TRAE` export target now adds `DBMCP_STDIO_OUTPUT_MODE=jsonl`, and `McpJsonRpcServer` honors that compatibility mode while keeping framed output as the default for other IDEs.
- Updated 2026-03-21: export target shapes are no longer one-size-fits-all. Kiro uses plain `mcpServers` JSON, Cursor and Claude Code use `mcpServers` JSON with `type: "stdio"`, Codex uses TOML under `config.toml`, and all exported stdio targets now set `DBMCP_STDIO_OUTPUT_MODE=jsonl`.
- Updated 2026-03-21: the current VM only keeps Dameng running by default; MySQL, Babelfish, and Oracle may need `podman start dbmcp-mysql dbmcp-babelfish dbmcp-oracle` on `192.168.141.128` before cross-engine smoke or seeding.
- Updated 2026-03-21: `SeedSupportedDbSamplesMain` seeds these retained sample tables for manual release testing: MySQL `appdb.DBMCP_UI_PREVIEW_SAMPLE`, SQL Server compatible `dbo.DBMCP_UI_PREVIEW_SAMPLE`, Oracle `DBMCP.DBMCP_UI_PREVIEW_SAMPLE`, Dameng `SYSDBA.DBMCP_UI_PREVIEW_SAMPLE`.
- Updated 2026-03-21: SQL Server-compatible metadata on the Babelfish VM may under-report tables or columns through standard JDBC metadata. `SqlServerAdapter` now falls back to the Babelfish namespace form `master_dbo` and lower-case relation names when needed.
- Updated 2026-03-21: Dameng now retains six rows in `SYSDBA.DBMCP_UI_PREVIEW_SAMPLE`: the earlier three UI regression rows plus the new all-engine seed rows with ids `1001-1003`.
- Updated 2026-03-21: the connection editor dialog is now non-destructive. `测试连接` keeps the dialog open, and `保存` only closes it after a real save succeeds. Validation failures and test failures should leave all current field values intact.
- Updated 2026-03-21: the connection editor now adapts its form by database type. Default ports are replaced only when the current port is blank or still equal to the previous engine default, and SQL Server `dbo` is treated as a dialog-managed suggestion rather than a hard overwrite.
- Updated 2026-03-21: if the desktop app is running, the regular Maven lifecycle may fail on Windows while `maven-dependency-plugin:copy-dependencies` tries to overwrite jars in `target/lib`. In that situation, close the app or validate with `resources:resources compiler:compile resources:testResources compiler:testCompile surefire:test` to avoid the runtime-copy step.
- Updated 2026-03-21: `DatabaseAdapter` is now `ConnectionDraft`-centric, which allows MongoDB and Redis to share the same connection, metadata, masking, and MCP path as the JDBC adapters.
- Updated 2026-03-21: MongoDB currently maps `schema=database`, `table=collection`, and `column=flattened field path`. Arrays and nested objects are compact JSON strings in preview rows.
- Updated 2026-03-21: Redis currently maps `schema=dbN`, `table=key`, and `column=field-or-synthetic-column`. `HASH` is the best fit for field-level masking; other key types use small synthetic column models such as `value`, `member`, `score`, or `value_json`.
- Updated 2026-03-21: MongoDB `192.168.141.128:27017` was live-seeded and smoke-tested from this workstation during the expansion session.
- Updated 2026-03-21: PostgreSQL `192.168.141.128:5432` and Redis `192.168.141.128:6379` were later brought up successfully by stopping `dbmcp-mysql`, `dbmcp-babelfish`, and `dbmcp-oracle` on the VM first, then starting `dbmcp-postgres` and `dbmcp-redis`.
- Updated 2026-03-21: the current VM only has 2.6 GiB RAM, so it cannot comfortably keep the MySQL / Babelfish / Oracle / PostgreSQL / Redis container set running all at once. Plan for container switching during manual cross-engine smoke.
- Updated 2026-03-21: KingbaseES support is code-complete with JDBC driver integration, but live deployment and validation are intentionally not release blockers until a licensed runtime is available.
- Updated 2026-03-24: desktop UI and MCP server run in separate processes. `Main` creates a fresh `AppContext` for `mcp` mode, so future MCP write permission must be enforced from persisted local settings on the server side, not only from desktop-process memory.
- Updated 2026-03-24: `AppSettings` plus `SQLiteProfileRepository.loadAppSettings/saveAppSettings` is the existing global-toggle path, and `profile_sensitive_mask_configs` is the existing per-profile boolean-toggle pattern. A future MCP write gate should reuse those persistence shapes instead of relying on exported environment variables.
- Updated 2026-03-25: MCP write phase-2 is now implemented for relational databases only. The effective gate is `AppSettings.mcpWriteEnabled && ProfileRepository.loadMcpWriteEnabled(profileId)`, and `McpJsonRpcServer` re-reads both persisted values on every `validate_change_sql` / `execute_change_sql` call.
- Updated 2026-03-25: the first write tool contract is raw-SQL-based but intentionally conservative. `SqlChangeAnalyzer` rejects multi-statement SQL, blocks query/transaction/privilege verbs, blocks account/database-level DDL, and currently only accepts clearly classifiable `ALTER ... ADD` / `ALTER ... DROP`.
- Updated 2026-03-25: every DDL execution must pass `confirmed=true`; the server does not prove user confirmation itself, but it does enforce the explicit flag and records `confirmed_by_client` in `mcp_write_audit`.
- Updated 2026-03-25: local write audit persists only normalized SQL hashes plus metadata in `mcp_write_audit`; raw SQL text is intentionally not stored.
- Updated 2026-03-25: the desktop connection info pane now includes `#global-mcp-write-checkbox` and `#profile-mcp-write-checkbox`, and the MCP help/export copy explains the required workflow `validate_change_sql -> 用户确认 -> execute_change_sql`.
- Updated 2026-03-25: live PostgreSQL smoke confirmed the new MCP write path works end-to-end on `192.168.141.128:5432/appdb` with `dbmcp/dbmcp123`, including `CREATE -> INSERT -> UPDATE -> ALTER -> DELETE -> DROP` on a temporary table plus audit-row verification.
- Updated 2026-03-25: a separate long-lived MCP smoke confirmed that the same server process re-reads persisted write settings between requests. Turning off the global or per-profile gate in SQLite immediately changed `validate_change_sql` / `execute_change_sql` behavior without restarting the server process.
- Updated 2026-03-25: `NavigationEntry.cellId()` for schema nodes always includes a catalog slot. For non-SQL Server trees the selector shape is therefore `#nav-node-schema-empty-<schema>` rather than `#nav-node-schema-<schema>`.
- Updated 2026-03-25: `MainWindowLiveDbClickFlowTest` now uses the live PostgreSQL path to click the MCP write toggles, wait for persisted `mcpWriteEnabled` / `loadMcpWriteEnabled(profileId)` state, and assert `validate_change_sql` plus `confirmed=true` guidance in both the connection pane and export preview dialog.
- Updated 2026-03-25: `SqlChangeAnalyzer` now hard-blocks query-backed `CREATE ... AS SELECT` patterns and any DDL outside the conservative whitelist (`CREATE TABLE/INDEX`, `ALTER TABLE ... ADD/DROP`, `DROP TABLE/VIEW/INDEX`, `TRUNCATE TABLE`, `RENAME TABLE/VIEW/INDEX`) to reduce masking-bypass and high-blast-radius risk in `0.1.4`.
- Updated 2026-03-25: `WriteService` now treats post-commit audit persistence as best-effort. If the remote write succeeds but `mcp_write_audit` insert fails, the service still returns `committed=true` with `auditId=-1` and a warning not to retry the SQL.
- Updated 2026-03-25: SQL execution failures exposed to MCP clients or persisted into `mcp_write_audit.error_message` are now sanitized to `SQLState` / vendor `Code` (or a generic exception type) instead of raw database exception text.
- Updated 2026-03-25: `AppContext.updateSettings()` now saves first and mutates in-memory settings second, so a failed desktop write-toggle save cannot leave the UI and server disagreeing about the global gate state.
- Updated 2026-03-25: the SQL Server JavaFX smoke can be slower under full-suite load; `MainWindowSmokeTest` now gives the business-schema node a 20-second wait budget instead of 10 seconds.

- Updated 2026-07-31: the MCP server now has independent relational read-query tools, `validate_query_sql` and `execute_query_sql`. They accept only one lexical `SELECT` / `WITH` statement, reject writes/DDL/control/locking/`SELECT INTO`/multi-statement input, and bind optional scalar `?` parameters.
- Updated 2026-07-31: query authorization is persisted separately from write authorization. The effective gate is `AppSettings.mcpQueryEnabled && ProfileRepository.loadMcpQueryEnabled(profileId)`, and the MCP server re-reads both values from SQLite on every query call.
- Updated 2026-07-31: query defaults are 200 rows, 10 seconds, and 1 MiB; product hard caps are 1,000 rows, 30 seconds, and 5 MiB. The JavaFX Tools menu exposes a validated global limit dialog, while the connection pane shows the effective limits.
- Updated 2026-07-31: JDBC query results carry `ResultSetMetaData` source catalog/schema/table/column information. `MaskingService.applyQueryMasking` applies existing manual/automatic/default rules to traceable columns and replaces untraceable expression values with `[已隐藏：无法确认来源]`.
- Updated 2026-07-31: `mcp_query_audit` stores only profile/database, statement type/hash, success, row count, truncation, duration, and sanitized error metadata; raw SQL, parameters, and results are not persisted.
- Updated 2026-07-31: this workstation uses `D:\Program Files\jdk-21.0.10+7` and `D:\Program Files\apache-maven-3.8.4\bin\mvn.cmd` for Java 21 verification; the older `Eclipse Adoptium` / Maven 3.9.14 paths in the original bootstrap notes are unavailable here.
- Updated 2026-07-31: after adding the query tools, the Windows launcher smoke test must drain stdout/stderr while waiting for the child process; otherwise the larger `tools/list` response can fill the pipe before the server receives the later shutdown frame. The test now does this and the full suite passes (124 tests, 1 skipped).

## Open Knowledge Gaps

- If release sign-off still wants human eyes-on validation, run a manual JavaFX smoke test (`javafx:run` or installed build). Automated live JavaFX coverage now exercises a PostgreSQL end-to-end desktop path including the MCP write toggles, export guidance, schema/object drill-down, preview rows, and manual rule refresh.
- On a real SQL Server machine, manually confirm the new browse behavior with both blank-database and fixed-database connections, especially business库优先显示 and the “显示系统对象” toggle.
- Re-check one Oracle table and one 达梦 table with `CLOB` columns in the installed build, because automated tests now cover generic `Clob` normalization but not a live driver round-trip on this workstation.
- Decide later whether phase-2 should stay conservative or grow beyond the current relational/raw-SQL first cut into richer DDL coverage, structured mutation tools, or non-relational write support.
- Updated 2026-03-21: PostgreSQL sample seeding now succeeds into `public.dbmcp_ui_preview_sample`, and Redis sample seeding now succeeds into `db0:dbmcp_ui_preview_string/hash/list/set/zset` once the matching containers are the active VM workload.
- Consider adding more MCP server tests for tool-call error paths once the protocol surface stabilizes.
- Updated 2026-03-21: SQL Server-compatible preview rows from Babelfish may return uppercase result-set labels such as `ID` and `CUSTOMER_NAME` even when column metadata is lower-case. `MaskingService` now normalizes preview rows against `ColumnMetadata.columnName()` with a case-insensitive fallback so the desktop preview and MCP `preview_data` stay populated.
- Updated 2026-03-21: `TableDetailView` now also performs a case-insensitive preview-cell lookup as a UI-side safeguard, so mixed-case preview maps do not render as blank cells even if an upstream path misses canonicalization.
- Updated 2026-03-21: the product still keeps a single `SQL Server` database type backed by the official Microsoft JDBC driver; the current VM `1433` endpoint is a Babelfish compatibility environment used for regression coverage, not a separate first-class database type.
- Updated 2026-03-21: after adding new runtime dependencies, `target/lib` should be refreshed before relying on `target\dbmcp-mcp.cmd`, otherwise launcher-based smoke can miss fresh jars even if compilation succeeds.
- Updated 2026-03-21: the Windows release pipeline now has a dedicated Maven profile `windows-installer`. Run `-Pwindows-installer -Ddbmcp.skip.msi=true package` to validate the app-image flow without WiX, and run the same profile without `dbmcp.skip.msi` on a WiX-enabled machine to emit the final `.msi`.
- Updated 2026-03-21: the first full installer build succeeded on this workstation as `D:\CodexsProjects\dbmcp\target\installer\dbmcp-0.1.2.msi`; later notes record the newer release artifacts.
- Updated 2026-03-21: if machine-wide WiX 3 installation is blocked by admin policy, the official WiX 3 bundle can still be used by extracting its core payloads to a local tools directory and prepending that directory to `PATH` before running `mvn -Pwindows-installer -DskipTests package`.
- Updated 2026-03-21: the Windows installer now defaults to `--win-per-user-install` while keeping `--win-dir-chooser`, so non-admin employees can install to a user-chosen path such as `D:\dbmcp` without requiring machine-wide elevation.
- Updated 2026-03-22: the rebuilt per-user MSI installed successfully to `D:\dbmcp` on this workstation, created Start menu entries under the current user profile, and the installed GUI launcher started successfully from `D:\dbmcp\dbmcp.exe`.
- Updated 2026-03-25: after the `0.1.4` in-place upgrade, the installed Start menu entry is still only `dbmcp.lnk`; there is no user-facing `dbmcp-mcp` shortcut in the Start menu.
- Updated 2026-03-22: installed builds should resolve their MCP launcher path from the built-in `jpackage.app-path` property. The earlier `-Ddbmcp.app.dir=$APPDIR` workaround was removed because it did not reliably resolve to the install directory at runtime.
- Updated 2026-03-22: installed MCP exports must not silently fall back to Maven. `ExportService` now treats the presence of `dbmcp.exe` as an installed-layout signal and throws a user-facing error if `dbmcp-mcp.exe` is missing.
- Updated 2026-03-22: `McpJsonRpcServer` now reads its reported version from filtered build metadata, so the MSI version and MCP `serverInfo.version` move together on each release.
- Updated 2026-03-22: the packaged `target\jpackage\dbmcp\dbmcp-mcp.exe` launcher was handshake-tested directly with zero extra args after packaging; do not rely on path-only export assertions for installer releases.
- Updated 2026-03-22: schema-load failures now switch the left tree to an explicit failure placeholder instead of leaving a generic loading child behind.
- Updated 2026-03-22: JDBC previews now use SQL-side row limiting by dialect (`TOP`, `ROWNUM`, `FETCH FIRST`, `LIMIT`) and order by primary-key columns when available, with `Statement.setMaxRows()` left as a secondary guard.
- Updated 2026-03-22: Redis object browsing still caps key scanning at 5,000 keys, but the object-pane summary now warns when the visible list has likely reached that cap.

## 0.1.3 Scoped NAME

- `NAME` is the first sensitive type using scope-gated automatic matching in the local 0.1.3 workspace implementation.
- Default scope rules are `table=BIZ_*;column=name` and `table=SYS_USER;column=name`.
- Scope rules use case-insensitive `*` wildcards, and empty pattern segments mean `any`.
- The global sensitive-keyword editor remains the extension point for additional naming conventions.
