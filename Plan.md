<!-- Managed by $project-memory-bootstrap -->
# Plan.md

Last updated: 2026-10-27

## Current Status

Active objective: add a safe, masked, relational read-only SQL MCP path so AI clients can generate and execute their own queries through dbmcp.

## How To Use This File

- Keep exactly one active objective.
- Record milestone status in execution order.
- Update blockers and the next concrete action before ending a session.
- Remove stale items instead of letting the plan drift.

## Objective

- Goal: let AI clients call `validate_query_sql` and `execute_query_sql` for bounded, masked SQL Server/MySQL/Oracle/达梦/PostgreSQL/KingbaseES reads while keeping MongoDB/Redis on the existing contract.
- Why it matters: the current MCP surface can browse metadata and preview tables but cannot answer arbitrary business questions; direct SQL support is the natural AI workflow, so the new path must not bypass existing masking or write authorization.
- Acceptance criteria: single-statement SELECT/WITH validation, scalar parameter binding, independent global/profile query gates, persisted row/time/byte limits, source-aware masking with derived-column hiding, query audit without raw SQL, green regression tests, and documented desktop/MCP usage.

## Milestones

- [x] Implement the initial desktop + MCP vertical slice
- [x] Add repository, masking, and MCP regression coverage
- [x] Finish the Navicat-style three-pane desktop workflow
- [x] Add automatic sensitive-column masking and grouped keyword settings
- [x] Replace fixed masking with typed partial-mask templates and default-visible preview behavior
- [x] Extend automatic masking with name / password / account-id categories
- [x] Document the 0.1.3 scoped `NAME` auto-masking plan
- [x] Implement the 0.1.3 scoped `NAME` auto-masking flow and regression coverage
- [x] Bump workspace version metadata to `0.1.3`
- [x] Fix left-tree loading, duplicate close affordance, and compact MCP export preview
- [x] Add Trae / Cursor / Claude Code / Codex target-specific export formats
- [x] Expand the adapter/service stack from 4 engines to 8 engines
- [x] Add connection-form metadata and validation rules for PostgreSQL / KingbaseES / MongoDB / Redis
- [x] Add MongoDB and Redis compatibility mappings under the existing MCP contract
- [x] Extend seeding and smoke tooling for PostgreSQL / MongoDB / Redis
- [x] Seed and smoke-validate MongoDB on the current VM
- [x] Re-check PostgreSQL and Redis live validation after freeing VM memory and starting only the needed containers
- [x] Split desktop GUI launcher from MCP launcher so desktop startup no longer keeps an attached console window
- [x] Add a `jpackage`-based Windows installer pipeline with installed-path MCP export preference
- [x] Harden phase-2 MCP write based on multi-agent release review and rebuild as `0.1.4`
- [ ] Re-run manual desktop smoke across the new engines
- [x] Build the first `.msi` on a Windows release machine
- [x] Install the generated `.msi` and smoke the installed build
- [x] Correct SQL Server browsing to use `连接 -> 数据库 -> Schema -> 对象` with default-hidden system objects
- [x] Tighten `EMAIL_BASIC` masking for embedded emails and multi-level domains
- [ ] Decide whether KingbaseES live deployment should be a pre-release step or a documented follow-up
- [x] Add relational read-only SQL query models, analyzer, JDBC execution, and source-aware masking
- [x] Add independent MCP query permissions, limits, SQLite persistence, and query audit
- [x] Add `validate_query_sql` / `execute_query_sql` MCP tools and JavaFX query settings
- [x] Add query analyzer, masking, repository, MCP, and JavaFX regression coverage
- [ ] Run live PostgreSQL/MySQL MCP query smoke and manual JavaFX query-settings smoke

## Risks And Blockers

- MySQL, SQL Server-compatible endpoint, Oracle, Dameng, and MongoDB have working code paths and current live validation evidence.
- PostgreSQL and Redis are now live-validated, but the VM cannot comfortably keep all database containers up at once on 2.6 GiB RAM. To validate PostgreSQL / Redis, MySQL, Babelfish, and Oracle were stopped first.
- The `windows-installer` profile now emits a real per-user `.msi` on this workstation, and that installer has already been installed successfully to `D:\dbmcp`.
- KingbaseES is code-complete with driver integration, but this cycle intentionally does not block on live deployment because of the license/runtime constraint.
- The product still keeps a single `SQL Server` database type. Official SQL Server remains the primary support target; the current VM `1433` endpoint is only a Babelfish compatibility environment used for regression coverage.
- MongoDB is mapped as `数据库 -> 集合 -> 字段`, while MCP stays compatible via `schema=database`, `table=collection`, and flattened field paths.
- Redis is mapped as `逻辑库 -> 键类型 -> 键`, while MCP stays compatible via `schema=dbN`, `table=key`, and field/synthetic-column previews per key type.
- The current masking priority remains `手工规则 > 自动敏感模板 > 默认可见`.
- Automatic masking now also covers `名称类`, `密码类`, and `账号标识类`; passwords default to fixed `******`, while names and account identifiers use partial-mask templates.
- `SeedSupportedDbSamplesMain` now seeds the retained sample objects for relational engines plus MongoDB and Redis.
- The current VM container set is switched to PostgreSQL + Redis for this round; if MySQL / Babelfish / Oracle need to be re-tested, their containers must be started again and PostgreSQL / Redis may need to be stopped to stay within memory limits.
- `javafx:run` remains an actual manual smoke step; automated JavaFX tests are useful regressions, not a full replacement for release-time desktop verification.
- Codex should decide whether to use subagents based on coupling and parallelism, not by default.
- Read-only SQL execution is application-gated and uses `Connection.setReadOnly(true)`; production connections should still use database-native read-only credentials.
- Query source provenance depends on JDBC `ResultSetMetaData`; expressions and columns without source table/column metadata are returned as safe placeholders.
- Current shell has JDK 21 at `D:\Program Files\jdk-21.0.10+7` and Maven 3.8.4 at `D:\Program Files\apache-maven-3.8.4\bin\mvn.cmd`; the paths in older release notes are not present on this workstation.
- The `windows-installer` Maven profile is now the intended release path for employee-facing Windows delivery. The current verified artifact is a per-user MSI that installs successfully without admin elevation and can target a non-`C:` path such as `D:\dbmcp`.
- Before shipping the next MSI, keep the package/app version and MCP `serverInfo.version` in sync, and make installed MCP exports fail fast if `dbmcp-mcp.exe` is missing instead of silently falling back to Maven.
- Multi-agent review on 2026-03-22 found and fixed the stale refresh-context bug plus the installer/export release issues around version drift, installed-path launcher resolution, and packaged MCP launcher execution coverage.
- The remaining medium review risks from the 2026-03-22 review have been closed in `0.1.2`: schema-load failures now show a failure placeholder, relational previews use SQL-side row limiting with primary-key ordering when available, and Redis object browsing now surfaces a truncation hint in the object summary.
- Local workspace code now implements scope-aware `NAME` matching by default: `NAME` auto-matches only when a rule such as `BIZ_*`.`name` or `SYS_USER`.`name` is satisfied, while other sensitive types keep their existing global keyword behavior.
- Scope configuration is now persisted via `sensitive.column.scoped_only_types` and `sensitive.column.scope_rules`, and the sensitive-keyword dialog keeps the form open on invalid scope-rule input instead of closing first.
- `pom.xml` and filtered build metadata are now bumped to `0.1.3`, and `mvn -q test` passes on that version.
- Updated 2026-03-23: SQL Server desktop navigation is now catalog-aware. Blank-database connections first enumerate accessible databases, fixed-database connections only show the configured database node, and `showSystemObjects=false` hides `master/model/msdb/tempdb` plus `sys/INFORMATION_SCHEMA/guest/db_*` by default.
- Updated 2026-03-23: `AppSettings` now persists `navigation.show_system_objects`, and the left pane exposes a global “显示系统对象” toggle that refreshes the current tree immediately.
- Updated 2026-03-23: Oracle / 达梦 `CLOB` preview values are now materialized into plain text before the JDBC result set closes, so the desktop preview no longer shows driver object references such as `oracle.sql.CLOB@...`.
- Updated 2026-03-23: `EMAIL_BASIC` now keeps a recognizable domain lead plus suffix (`example.com -> e******.com`), uses a two-label suffix heuristic for common ccTLD patterns, masks embedded ASCII email fragments inside free text, and fully masks `+tag` suffixes.
- The default shell `PATH` still prefers WiX v6, but the legacy `jpackage` installer flow works after prepending `C:\Users\LeeTo\AppData\Local\dbmcp-tools\wix314-bin`.
- A packaged `0.1.3` app-image already exists under `target\jpackage\dbmcp`, and `dbmcp.exe` stayed alive for an 8-second startup smoke.
- A fresh `0.1.3` installer now exists at `target\installer\dbmcp-0.1.3.msi`.
- Updated 2026-03-23: after the `EMAIL_BASIC` refinement, `0.1.3` was rebuilt again with the same WiX 3.14 path. The current MSI SHA256 is `4A153F0A602AF3BEDF74DE2172969254D8E9AAD77CEBEA900900F9D00468DEA4`.
- Updated 2026-03-23: the `0.1.3` MSI packaging config now uses `--win-shortcut` together with `--win-shortcut-prompt`, and the auxiliary `dbmcp-mcp` launcher explicitly disables `win-shortcut` / `win-menu` so only the main app can appear on the desktop or Start menu.
- Updated 2026-03-23: the rebuilt `0.1.3` MSI now contains one `DesktopFolder` shortcut for `dbmcp` plus one Start menu shortcut for `dbmcp`; MSI table inspection confirmed `dbmcp-mcp` no longer emits user-facing shortcuts.
- `mvn clean` is currently blocked by a lock on `target\tools\plink.exe`, so avoid relying on `clean` until that handle is released.
- Updated 2026-03-24: the key phase-2 design constraint was that desktop UI and MCP runtime are separate processes, so write permission must be re-checked from persisted settings on the server side rather than trusting only startup-cached state. That design is now implemented and live-smoked.
- Updated 2026-03-25: release-review fixes for phase-2 MCP write are now in place. `WriteService` no longer converts successful remote writes into failures when local audit persistence breaks, SQL execution failures are sanitized down to `SQLState` / vendor `Code` before audit/MCP exposure, `SqlChangeAnalyzer` is fail-closed for out-of-whitelist or query-backed DDL, and `AppContext.updateSettings` now saves before mutating in-memory UI state.
- Updated 2026-03-25: the workspace version is now `0.1.4`, full `mvn -q test` is green again, and the current Windows installer artifact is `target\installer\dbmcp-0.1.4.msi` with SHA256 `1775BA77F6781889B4EFDC9C5B28A7E3453277B994779A57DD199BD4DC99F0A8`.
- Updated 2026-03-25: this workstation's installed build at `D:\dbmcp` turned out to be `0.1.2`, not `0.1.3`. It has now been upgraded in place to `0.1.4`, and both `dbmcp.exe` and `dbmcp-mcp.exe` report `0.1.4`.

## Next Session Start

- Re-read `Prompt.md`, `Plan.md`, and `Implement.md`.
- If the next step is installer verification, install `target\installer\dbmcp-0.1.4.msi` and re-check Start menu launch, desktop-shortcut creation when selected in the installer UI, no black console window, and installed-path MCP export.
- Re-check the 2026-03-22 release notes before changing release-critical UI or export behavior.
- Use `ReleaseChecklist.md` as the single manual-release checklist instead of rebuilding the smoke path ad hoc.
- On a real SQL Server machine, verify both browse modes:
  - blank database name -> `连接 -> 数据库 -> Schema -> 对象`
  - fixed database name -> only one database node is shown
- During SQL Server manual smoke, confirm the default tree hides system objects and the left-pane “显示系统对象” toggle reveals them when needed.
- Do a manual `javafx:run` or installed-build smoke for the `0.1.4` change set: verify `BIZ_*`.`name` and `SYS_USER`.`name` auto-mask by default, `users.full_name` stays default-visible, invalid scope-rule saves keep the sensitive-keyword dialog open, and the MCP write authorization area/workflow copy looks correct by eye.
- During Oracle / 达梦 manual smoke, open a table containing `CLOB` fields and confirm both the sample-result column and the preview grid show real text instead of JDBC object ids.
- During manual masking smoke, verify email previews such as `8573217@example.com`, `alice@example.com`, and free-text values containing multiple mailboxes now render as partial masks like `85****7@e******.com` instead of the older `@***.com` shape.
- If the shell still blocks `mvn clean`, identify and release the `target\tools\plink.exe` file lock before trying to rebuild from a clean tree.
- If the next step is final release verification, use the installed build at `D:\dbmcp`, verify Start menu launch, no black console window, installed-path MCP export, and the current `0.1.4` MSI hash recorded in `Implement.md`.
- If the VM was rebooted, start the needed services/containers and re-run `SeedSupportedDbSamplesMain`.
- Decide which engine set should stay up on the VM for manual release smoke, because the host cannot comfortably keep every container running at once.
- If phase-2 MCP write work starts before the remaining manual release smoke, begin from `AppSettings` / `ProfileRepository` / `McpJsonRpcServer` / `NavicatWorkspaceWindow`, and decide whether the first shipped scope is `global + per-profile write gate` with `relational-first` support.
- Do a manual `javafx:run` smoke pass across the currently needed engines; switch container sets on the VM when moving between `MySQL / SQL Server-compatible / Oracle` and `PostgreSQL / Redis`.
- During manual smoke, verify:
  - connection creation and database-type-driven form defaults
  - schema/object drill-down
  - MongoDB / Redis wording and navigation shape
  - automatic sensitive-column echo
  - template-shaped preview output
  - manual rule save and preview refresh
  - MCP export preview
  - installed builds export MCP configs against `dbmcp-mcp.exe` instead of a workspace `target` launcher
  - MCP 写入授权区的全局/连接开关回显
  - `validate_change_sql -> 用户确认 -> execute_change_sql` 的 DDL 工作流说明

## 2026-03-25 Update

- [x] Implement phase-2 relational MCP write support with persisted global + per-profile desktop gates
- [x] Add `validate_change_sql` / `execute_change_sql` MCP tools with DDL `confirmed=true` enforcement
- [x] Add local write audit persistence without storing raw SQL text
- [x] Add desktop-side MCP write authorization controls and updated export/help copy
- [x] Add repository, analyzer, write-service, MCP, and JavaFX smoke coverage for the new workflow
- [x] Run a real MCP write smoke against PostgreSQL, including DML/DDL and audit verification
- [x] Verify a long-lived MCP server process re-reads persisted write toggles between requests
- [x] Run an opt-in live JavaFX PostgreSQL click-flow covering MCP write toggles and export guidance
- [ ] Click through the desktop write toggles manually against a real relational database

### New Risks / Follow-up

- MCP write is intentionally relational-only in this cut; MongoDB / Redis remain read-only even if the desktop write toggles are enabled globally.
- The server now re-reads persisted write settings on each write-tool call, and that behavior has been live-smoked against one long-lived PostgreSQL-backed MCP process. The opt-in JavaFX live flow now also clicks the desktop write toggles against PostgreSQL and checks the `validate_change_sql` / `confirmed=true` guidance in both the main pane and export dialog.
- The remaining GUI gap is now human eyes-on release smoke via `javafx:run` or the installed build, not missing automated coverage.
- `SqlChangeAnalyzer` is deliberately fail-closed for unsupported or hard-to-classify DDL. If future users need `ALTER ... MODIFY` or richer dialect coverage, extend the analyzer before broadening the UX promise.

## 2026-03-25 Release-Hardening Update

- [x] Fix the release-review blocker where a successful remote write could be reported as failed if local audit persistence threw after commit
- [x] Sanitize MCP/audit-visible SQL execution failures so raw SQL text is not echoed back or stored
- [x] Tighten the DDL gate to a conservative whitelist and reject query-backed `CREATE ... AS SELECT` patterns
- [x] Ensure desktop settings save-before-mutate so failed write-toggle persistence does not leave stale in-memory state
- [x] Add regression coverage for sanitized failures, audit-save-after-commit behavior, and conservative DDL rejection
- [x] Bump the workspace to `0.1.4` and rebuild the Windows installer
- [x] Upgrade the local installed build in `D:\dbmcp` to `0.1.4` and verify the installed MCP handshake/version
- [ ] Run the final human release smoke on the installed `0.1.4` build

## 2026-07-31 AI SQL Query MCP

- Implemented the relational read-only query path behind `validate_query_sql` and `execute_query_sql`.
- Query permissions are independent from MCP write permissions: global `mcp.query.enabled` plus per-profile `mcp_query_enabled` must both be true.
- Query limits default to 200 rows / 10 seconds / 1 MiB and are capped at 1,000 rows / 30 seconds / 5 MiB.
- Direct JDBC result columns use source provenance for masking; untraceable expressions are hidden with `[已隐藏：无法确认来源]`.
- `mvn -q -DskipTests compile` and `mvn -q test` pass locally; the launcher smoke test now consumes child-process output concurrently so the expanded `tools/list` response cannot self-deadlock on Windows pipes.
- Remaining release work is a live PostgreSQL/MySQL query smoke and a manual JavaFX check of the new query settings dialog.

## 2026-07-31 Release Upgrade

- [x] Back up `%USERPROFILE%\.dbmcp\dbmcp.sqlite` and `master.key` before installation
- [x] Bump the release version to `0.1.5`
- [x] Build and verify the `0.1.5` app-image and Windows MSI
- [x] Upgrade the local per-user installation and verify the installed MCP handshake
- [x] Verify the installed tool list includes `validate_query_sql` and `execute_query_sql`
- [ ] Re-export MCP configuration from the installed desktop app into each IDE/client
- [ ] Run a live PostgreSQL/MySQL query smoke and a manual JavaFX check of query settings

Release artifact: `target\installer\dbmcp-0.1.5.msi`, SHA256 `7CF64AE25E805AF9805737BF7F323FB2D5D77BAECBE33EC279BC321AC21D5AF9`.
Installed target: `C:\Users\LeeTo\AppData\Local\dbmcp`.

## 2026-10-27 GitHub Release

- Published `0.1.5` at https://github.com/864326082/dbmcp/releases/tag/0.1.5 after the maintainer explicitly approved shipping the locally used build.
- Pushed commits `2992ada` and `f8c79c3`; tag `0.1.5` targets `f8c79c3`.
- Uploaded `dbmcp-0.1.5.msi` (101,765,704 bytes); GitHub asset SHA256 matches the local packaging record above.
- Current regression run: 125 tests, 3 failures, 1 skipped. All failures are in `MainWindowSmokeTest` (blank/fixed SQL Server catalog navigation and invalid scope-rule warning); root cause remains unconfirmed.
- Follow-up: investigate these GUI regressions and complete the live PostgreSQL/MySQL query smoke plus manual query-settings check. These remain open after publication.
- Nine untracked Codex application files were excluded from the release commits and left untouched.
