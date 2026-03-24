<!-- Managed by $project-memory-bootstrap -->
# Plan.md

Last updated: 2026-03-23

## Current Status

Active objective: keep `0.1.3` release-ready while tightening masking edge cases from real-machine feedback, with automated regressions green and only manual cross-machine smoke left.

## How To Use This File

- Keep exactly one active objective.
- Record milestone status in execution order.
- Update blockers and the next concrete action before ending a session.
- Remove stale items instead of letting the plan drift.

## Objective

- Goal: keep `0.1.3` release-ready after incorporating recent real-machine feedback on SQL Server browsing, Oracle / 达梦 preview values, and email masking edge cases.
- Why it matters: the desktop tool is judged by whether business data looks trustworthy at a glance; if browsing front-loads system objects or masking leaves obvious gaps, users lose confidence even when export and rule persistence still work.
- Acceptance criteria: SQL Server can browse as `连接 -> 数据库 -> Schema -> 对象`, preview values stay materialized for Oracle / 达梦 LOBs, `EMAIL_BASIC` masks single emails and embedded email fragments consistently, automated regressions pass, and the remaining manual release smoke is explicit.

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
- [ ] Re-run manual desktop smoke across the new engines
- [x] Build the first `.msi` on a Windows release machine
- [x] Install the generated `.msi` and smoke the installed build
- [x] Correct SQL Server browsing to use `连接 -> 数据库 -> Schema -> 对象` with default-hidden system objects
- [x] Tighten `EMAIL_BASIC` masking for embedded emails and multi-level domains
- [ ] Decide whether KingbaseES live deployment should be a pre-release step or a documented follow-up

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

## Next Session Start

- Re-read `Prompt.md`, `Plan.md`, and `Implement.md`.
- If the next step is installer verification, install `target\installer\dbmcp-0.1.3.msi` and re-check Start menu launch, desktop-shortcut creation when selected in the installer UI, no black console window, and installed-path MCP export.
- Re-check the 2026-03-22 release notes before changing release-critical UI or export behavior.
- Use `ReleaseChecklist.md` as the single manual-release checklist instead of rebuilding the smoke path ad hoc.
- On a real SQL Server machine, verify both browse modes:
  - blank database name -> `连接 -> 数据库 -> Schema -> 对象`
  - fixed database name -> only one database node is shown
- During SQL Server manual smoke, confirm the default tree hides system objects and the left-pane “显示系统对象” toggle reveals them when needed.
- Do a manual `javafx:run` smoke for the 0.1.3 change set: verify `BIZ_*`.`name` and `SYS_USER`.`name` auto-mask by default, `users.full_name` stays default-visible, and invalid scope-rule saves keep the sensitive-keyword dialog open.
- During Oracle / 达梦 manual smoke, open a table containing `CLOB` fields and confirm both the sample-result column and the preview grid show real text instead of JDBC object ids.
- During manual masking smoke, verify email previews such as `8573217@example.com`, `alice@example.com`, and free-text values containing multiple mailboxes now render as partial masks like `85****7@e******.com` instead of the older `@***.com` shape.
- If the shell still blocks `mvn clean`, identify and release the `target\tools\plink.exe` file lock before trying to rebuild from a clean tree.
- If the next step is final release verification, use the installed build at `D:\dbmcp`, verify Start menu launch, no black console window, installed-path MCP export, and the current `0.1.3` MSI hash recorded in `Implement.md`.
- If the VM was rebooted, start the needed services/containers and re-run `SeedSupportedDbSamplesMain`.
- Decide which engine set should stay up on the VM for manual release smoke, because the host cannot comfortably keep every container running at once.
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
