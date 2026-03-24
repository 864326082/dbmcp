<!-- Managed by $project-memory-bootstrap -->
# AGENTS.md

## Purpose

This repository contains `dbmcp`, a Chinese-first Windows desktop tool plus local MCP stdio server for database metadata browsing, masking-rule management, and IDE MCP export.

## Read Order

When starting a new session in this repo, read these files in order:

1. `AGENTS.md`
2. `Prompt.md`
3. `Plan.md`
4. `Implement.md`
5. `Documentation.md`

## Repository Map

- `pom.xml`: Maven build for Java 21 + JavaFX + Jackson + SQLite/JDBC drivers
- `src/main/java/cn/dbmcp/app`: application bootstrap and shared app context
- `src/main/java/cn/dbmcp/config`: app paths and persisted settings model
- `src/main/java/cn/dbmcp/core`: adapters, models, services, and SQLite repository
- `src/main/java/cn/dbmcp/ui`: JavaFX desktop shell
- `src/main/java/cn/dbmcp/mcp`: stdio JSON-RPC MCP server
- `src/main/resources/cn/dbmcp/ui`: JavaFX stylesheet
- `src/test/java/cn/dbmcp`: repository and masking-service tests

## Working Rules

- Prefer small, well-scoped changes over broad refactors.
- Preserve documented or user-facing behavior unless the task explicitly changes it.
- Add or update tests when behavior changes.
- Update user-facing docs, examples, or configuration samples when behavior or setup changes.
- Keep the UI Chinese-first.
- Avoid exposing raw sensitive data to the model; the current product behavior is default-visible for unmatched columns, with automatic sensitive-column matches applying masking templates unless a manual rule overrides them.
- Codex should decide whether to use subagents based on task complexity, coupling, and parallelizable slices; use them when they help, not by rote.

## Validation Commands

- Set `JAVA_HOME` to `D:\Program Files\Eclipse Adoptium\jdk-21.0.10.7-hotspot` in shells that do not inherit it automatically.
- `D:\apache-maven-3.9.14\bin\mvn.cmd -q -DskipTests compile`
- `D:\apache-maven-3.9.14\bin\mvn.cmd -q test`
- `D:\apache-maven-3.9.14\bin\mvn.cmd -q -Dexec.mainClass=cn.dbmcp.Main -Dexec.args="mcp" exec:java`
- `D:\apache-maven-3.9.14\bin\mvn.cmd javafx:run`

Run the smallest relevant set, but call out anything you did not verify.

## Long-Horizon Memory

These files are the durable memory for multi-session work:

- `Prompt.md`: standing project context and task framing
- `Plan.md`: live plan, current milestone, blockers, and next actions
- `Implement.md`: implementation notes, touched files, and technical decisions
- `Documentation.md`: durable discoveries, commands, pitfalls, and doc update rules

Update them whenever:

- work will continue in another session
- the plan or next step changes materially
- you discover a non-obvious implementation detail or pitfall
- architecture, conventions, or documentation expectations change

## Done Checklist

- Relevant code and tests are updated
- Relevant validation commands were run, or skipped with a reason
- Long-horizon memory files were updated if the task spans sessions
- User-facing docs or examples were updated if behavior, setup, or configuration changed
