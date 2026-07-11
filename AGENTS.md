# AGENTS.md — modbcum

Guidance for AI agents and new contributors working on this repository.

## What this is

**modbcum** is a lightweight streaming JDBC access library (LGPL-3), extracted from the
AMBIT `ambit-db` module and consumed by AMBIT REST services. It deliberately avoids ORM
frameworks: queries are executed via processor/executor classes and results are streamed
to reporters. Long-running batch imports and large HTTP downloads are the primary
workloads — resource lifecycle correctness matters more here than in a typical CRUD app.

## Layout and build

The Maven parent POM is **not** at the repo root — it is in [modbcum/pom.xml](modbcum/pom.xml)
(`net.idea:modbcum`). Modules:

| Module | Content |
|---|---|
| `modbcum-i` | Interfaces: `IDBProcessor`, `IQueryRetrieval`, `ProcessorsChain`, batch statistics |
| `modbcum-e` | Exceptions (`AmbitException` and friends) |
| `modbcum-p` | Processors/executors: `AbstractDBProcessor`, `StatementExecutor`, `QueryExecutor`, `UpdateExecutor`, `DbReader`, batch processors |
| `modbcum-q` | Query objects and conditions (`AbstractQuery`, `EQCondition`, facets) |
| `modbcum-r` | Reporters: `QueryReporter` / `QueryAbstractReporter` (query → output stream) |
| `modbcum-c` | Connections: `DatasourceFactory`, c3p0 pool (`DataSourceC3P0`), config readers |

Test and build (Java 8 source/target; builds fine on JDK 17):

```
cd modbcum
mvn test
mvn -DskipTests package
```

Unit tests use JUnit 4 and run by default; they do not require a live database.
Artifacts deploy to the IdeaConsult Nexus (see `distributionManagement`); releases are
cut with the maven-release-plugin, so version bumps must update the parent POM **and**
the `<parent>` section of all six module POMs (or use `mvn versions:set`).

## Resource ownership rules (read before touching JDBC code)

These rules exist because past leaks came from breaking them:

- **Connections are owned by whoever created them.** Processors receive a `Connection`
  via `setConnection()`; the `closeConnection` flag on `AbstractDBProcessor` decides
  whether `close()` returns it to the pool. With c3p0, `Connection.close()` = check-in;
  a connection that is never closed is leaked from the pool.
- **Every `PreparedStatement` needs exactly one owner.** `StatementExecutor` has a
  statement cache, but it is force-disabled since commit `eb9a9a6`
  (`setUseCache()` is hard-wired to `false`). Therefore: if code prepares a statement
  and does not hand it to the cache, it **must** close it in a `finally` block.
  Do not re-enable the cache without restoring cache-owned closing everywhere.
- **Failure paths must close what they created.** Callers only get to call
  `closeResults()` on success; executors close their own statements when `process()`
  throws (`closeResultsQuietly` in `QueryExecutor`).
- **Cleanup must survive broken output streams.** `QueryAbstractReporter.process()`
  writes headers/footers to (typically) an HTTP response stream. Clients abort
  downloads; a throwing write must never skip `batch.close()` / `close()` in the
  `finally` block.
- **MySQL streaming mode.** `QueryExecutor` sets `setFetchSize(Integer.MIN_VALUE)`
  (Connector/J row-streaming). The `ResultSet` must be fully consumed or closed before
  the same connection can run another query.

## Known quirks

- `AbstractBatchProcessor.close()` with `closeConnection == false` propagates
  `setConnection(null)` to chain processors whose own `closeConnection` defaults to
  `true` — they may close the shared connection prematurely. Left as-is deliberately;
  downstream AMBIT behavior may depend on it.
- The MySQL driver is legacy `com.mysql.jdbc.Driver` (Connector/J 5.x). Do not propose
  dependency upgrades unless explicitly asked.
- Formatting is inconsistent across files (tabs vs. spaces, varying indent width).
  Match the style of the file you are editing; never reformat whole files in a
  functional change.
- IDE metadata (`.project`, `.classpath`, `.settings/`, `*.code-workspace`) and
  `target/` are not tracked — do not commit them.
