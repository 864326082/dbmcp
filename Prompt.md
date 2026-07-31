<!-- Managed by $project-memory-bootstrap -->
# Prompt.md

## Standing Prompt

Work on `dbmcp` as a maintainer of a Java desktop + MCP codebase. Keep changes focused, preserve existing behavior unless the task requires a change, and treat documented interfaces, configuration, and tests as contract surfaces.

Project summary:

- Java 21 + Maven + JavaFX application
- Chinese-first desktop shell in `src/main/java/cn/dbmcp/ui`
- Local stdio JSON-RPC MCP server in `src/main/java/cn/dbmcp/mcp`
- Local state in SQLite with encrypted password storage
- Current desktop shell is a Navicat-style three-pane object browser with table-centric masking workflows
- Current database surface includes relational engines plus MongoDB and Redis under a compatibility mapping layer

## Session Bootstrap

Before implementing a task:

1. Read `AGENTS.md`, `Plan.md`, `Implement.md`, and `Documentation.md`.
2. Confirm which area is affected: UI, MCP, repository, masking logic, export, or JDBC adapters.
3. Identify the smallest verification set that can prove the change.
4. Update the long-horizon files if the task is likely to continue in another session.
5. Decide whether to use subagents based on task complexity, coupling, and parallelizable slices; do not force a split when the task is tightly coupled or small.

## Definition Of Done

- The requested behavior is implemented or the blocker is clearly documented.
- The affected validation commands were run, or skipped with an explicit reason.
- Tests and docs are updated when behavior or configuration changes.
- `Plan.md`, `Implement.md`, and `Documentation.md` reflect the latest state for the next session.
- Subagents are optional and should be chosen pragmatically, not mechanically.

## Active Objective

- Goal: Stabilize `dbmcp` as an eight-engine desktop + MCP tool across relational and non-relational backends, while making the MCP surface useful for AI-generated, bounded, masked read-only SQL.
- Constraints: Use Java 21, keep the UI Chinese-first, preserve the existing MCP tool contract, and map MongoDB/Redis into that contract without adding a second MCP surface.
- Acceptance criteria: Users can create a connection profile for the supported engines, browse objects, configure masking rules, preview masked data, enable independent bounded relational SQL query access for MCP, export usable MCP config, and start a local MCP stdio server from the same codebase.
- Files most likely to change: `pom.xml`, `README.md`, `src/main/java/**`, `src/main/resources/**`, `src/test/java/**`, long-horizon memory files.
- Validation plan: `mvn -q -DskipTests compile`, `mvn -q test`, a local MCP handshake smoke test, and manual `javafx:run` when GUI verification matters.
