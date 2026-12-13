# Environment — verified reality vs. the plan

Captured 2026-12-13 from the machine. When this file and the design doc disagree,
**this file wins**, because it was measured rather than assumed.

---

## 1. Where things actually live

| Thing | Path |
|---|---|
| Git repo root | `D:\impact\affiliate-marketing-relay` |
| Spring Boot app | `D:\impact\affiliate-marketing-relay\backend` |
| POM | `...\backend\pom.xml` (single module — not a reactor yet) |
| Docs | `...\docs\` |
| Compose file | `...\infra\docker-compose.yaml` (`.yaml`, not `.yml`) |
| Java base package | `com.relay.backend` |
| Main class | `com.relay.backend.BackendApplication` |

`D:\impact` itself is **not** the repo root and contains no POM. `JD.txt` and `.vscode\`
live there. Every build command must be run from `backend\`.

---

## 2. Toolchain (measured)

```
Apache Maven        3.10.3   (via ./mvnw, wrapper-managed — not the global `mvn`)
Java                21.0.13.1, Eclipse Adoptium (temurin-21, via mise)
Platform            Windows 11 / amd64
Encoding            UTF-8
Locale              en_CA     (formatting is locale-dependent — never format money with a default Locale)
Time zone           America/Vancouver  (all DB timestamps are UTC; see `connectionTimeZone=UTC`)
Spring Boot         4.2.0
Spring Framework    7.1.0
Flyway              12.11.0  (flyway-core + flyway-mysql, runtime)
Jackson             3.1.8   (tools.jackson.core)
MySQL driver        mysql-connector-j 26.10.0
MySQL server        8.4 (Docker, container `relay-mysql`, healthy, 0.0.0.0:3306)
Node                28.8.1 declared in mise.toml — **not installed yet** (`mise install` when we reach the tag)
```

`mise.toml` pins the toolchain. If `java -version` disagrees with the above, you're outside
the `mise` shim — run `mise install` and check `mise current`.

---

## 3. The commands

**Only from `backend\`.**

```bash
cd D:/impact/affiliate-marketing-relay/backend

./mvnw -B verify              # compile + tests
./mvnw -B -DskipTests package # compile only
./mvnw spring-boot:run        # Git Bash
.\mvnw.cmd spring-boot:run    # PowerShell

./mvnw -B dependency:tree     # which versions are actually on the classpath
```

MySQL:

```bash
docker compose -f infra/docker-compose.yaml up -d
docker compose -f infra/docker-compose.yaml ps
docker exec -it relay-mysql mysql -urelay -prelaypw relay -e "SHOW TABLES;"
```

---

## 4. The error you hit, and why the message lies

```
No plugin found for prefix 'spring-boot' in the current project and in the plugin
groups [org.apache.maven.plugins, org.codehaus.mojo] ...
```

This reads as "the Spring Boot plugin is missing". It is not. `spring-boot-maven-plugin`
is declared in `pom.xml` (build → plugins) and demonstrably works — `target\` contains
`backend-0.0.1-SNAPSHOT.jar.original`, which only the plugin's `repackage` goal creates.

**Real cause: Maven was run in a directory with no POM.** Maven resolves a goal prefix by
looking at the plugins declared in *the current project*. With no project there is nothing
to resolve against, so it falls back to the two default plugin groups, fails, and prints
"in the current project" — which is technically true and completely misleading.

Self-check before any `mvn` command:

```bash
ls pom.xml     # must print pom.xml
```

If it doesn't, you are one directory too high.

---

## 5. Spring Boot 4 deltas that invalidate Boot 3 tutorials

Boot 4 renamed and restructured artifacts. Copying a Boot 3 guide will fail at dependency
resolution, so use this table instead.

| Boot 3 (tutorials, most of the internet) | Boot 4.2 (this project) |
|---|---|
| `spring-boot-starter-web` | **`spring-boot-starter-webmvc`** |
| `flyway-core` only | **`spring-boot-starter-flyway`** + `flyway-mysql` (runtime) |
| `spring-boot-starter-test` (single) | **per-starter test artifacts**: `spring-boot-starter-jdbc-test`, `-webmvc-test`, `-validation-test`, `-flyway-test`, `-actuator-test` |
| Jackson 2 (`com.fasterxml.jackson.databind.ObjectMapper`) | **Jackson 3 (`tools.jackson.databind.ObjectMapper`)**; annotations stay `com.fasterxml.jackson.annotation` |
| Spring Security 5/6 (`.and()` chaining) | **Spring Security 7 — lambda DSL only** |
| `@MockBean` | **`@MockitoBean`** |
| Java 17 baseline | **Java 21** |

**Rule for this project:** never hand-type an artifactId. Generate a throwaway project on
start.spring.io with the dependency you want, read the `pom.xml` it produces, and copy the
exact coordinates. That takes 30 seconds and prevents a class of silent version drift.

Implications for later milestones:

- **Milestone 3** — persisting `reason_json`: inject `tools.jackson.databind.ObjectMapper`,
  not the Jackson 2 type. Any `ObjectMapper` import from a tutorial is the wrong one.
- **Milestone 4** — JWT security: Spring Security 7, `SecurityFilterChain` as a bean,
  `authorizeHttpRequests` with the lambda DSL, `requestMatchers`. No `.and()`, no
  `WebSecurityConfigurerAdapter`.
- **Milestone 4** — SSE (`SseEmitter`) is unchanged; it lives in `spring-webmvc` 7.1.
- **Tests throughout** — `@MockitoBean` for collaborators; the generated
  `BackendApplicationTests` already uses the Boot 4 test starters.

Everything else in the design doc (JDBC, `JdbcTemplate`, Flyway, `@Scheduled`,
`FOR UPDATE SKIP LOCKED`, `DECIMAL`, Vue 3) is unaffected by the version jump.

---

## 6. Where Milestone 0 actually stands

| Check | State |
|---|---|
| `./mvnw -DskipTests package` | ✅ passes; jar built |
| MySQL 8.4 container | ✅ up, healthy, port 3306 |
| `relay` database exists | ✅ created by the container's `MYSQL_DATABASE` |
| Flyway migrations applied | ❌ **never run** — `SHOW TABLES` in `relay` returns nothing |
| `GET /actuator/health` | ❌ app has never started |
| Demo seed present | ❌ follows from the above |

Expected, and not a problem: Flyway runs at application startup, and the application has
never started because `spring-boot:run` was invoked from the wrong directory. Starting it
once from `backend\` will create the tables and insert the seed in a single boot.

---

## 7. Plan deltas (with reasons)

| Plan said | Reality | Action |
|---|---|---|
| `D:\impact` is the repo root | `D:\impact\affiliate-marketing-relay` | Docs updated; run everything from there |
| Spring Boot 3.x | 4.2.0 | §5 above; API notes added to the learning map |
| Base package `com.relay` | `com.relay.backend` | Keep it — renaming now is churn for no benefit. Feature packages nest as `com.relay.backend.click`, etc. |
| "One Maven reactor" | One module, no `<modules>` yet | Accurate wording: single module today; a reactor only if the build is split |
| `infra/docker-compose.yml` | `infra/docker-compose.yaml` | Use the existing file |
| `spring-boot-starter-web` | `spring-boot-starter-webmvc` | Already correct in the POM |
| `flyway-core` + manual `flyway-mysql` | starter + `flyway-mysql`, both BOM-managed | Already correct |
| Node installed | `mise` reports `node@28.8.1` missing | `mise install` before Milestone 2 (the tag) |
| `mvn` on PATH | wrapper is authoritative (3.10.3) | Always `./mvnw`, never bare `mvn` |
