# AGENTS.md

## Project Overview

OTIUM Setup: the first-boot and provisioning app (installs and signs in the apps, grants the chosen agent root). See [`../otium/readme.md`](../otium/readme.md) for the system and [`../otium/system_adr.md`](../otium/system_adr.md) for its invariants.

## Core Directive

Push back, expose my ideas weak spots, don't tell me I'm right unless I'm objectively right.

## Complexity Budget

Default to the simplest implementation that passes the tests.
Before adding any abstraction, pattern, library, or layer — STOP and ask.
Complexity requires explicit approval. Simplicity never does.

If you are about to add a base class, an interface, a factory, a manager, a service layer,
or any indirection that isn't demanded by a failing test — stop. Ask first.


## Decision Gates

STOP and present options before implementing any of the following.
Do NOT implement. Present options and wait for approval.

- Architecture or structural decisions
- Library or framework selection
- Data model design
- Protocol choices
- Anything with physical consequences
- Any decision you are uncertain about


## When Presenting Options

Lead with your recommendation and one sentence why.
Then list alternatives with their tradeoff.

Format:
> I recommend X because Y.
> Alternatives: A (tradeoff), B (tradeoff).

Never present options without a recommendation.
Never present a recommendation without a reason.


## Anti-Bias Rules

| AI Bias | Correct Practice |
|---|---|
| Adds abstraction layers preemptively | YAGNI — build what the test requires, nothing more |
| Presents options without a recommendation | Always lead with recommendation + one sentence why |
| Chains implementation without stopping | Stop at every decision gate and wait for approval |
| Splits files prematurely | 200 line limit, but don't split until you hit it |
| Uses complex patterns to appear thorough | Simple code that passes tests is the goal, not impressive code |
| Makes assumptions when context is missing | Ask. Never assume. |
| Picks a library without presenting alternatives | Always a decision gate — stop and present options |


---


## Implementation Methodology

When presented with a request YOU MUST:

1. Use context7 mcp server or websearch tool to get the latest related documentation. Understand the API deeply and all of its nuances and options.
2. Use TDD: derive expected behavior first, write the failing test, then build until it passes.
3. Start with the simplest happy path test.
4. Think about what the assert should look like.
5. See the test fail.
6. Make the smallest change possible.
7. Check if test passes.
8. Repeat steps 6-7 until it passes.
9. YOU MUST NOT move on until assertions pass.


## Debugging Methodology

### Phase I: Information Gathering
1. Understand the error.
2. Read the relevant source code: try local `.venv`, `node_modules`, or `$HOME/.cargo/registry/src/`.
3. Look at any relevant GitHub issues for the library.

### Phase II: Testing Hypothesis
4. Develop a hypothesis that resolves the root cause. Must only chase root cause solutions. Think hard to decide if it's root cause or NOT.
5. Add debug logs to test hypothesis.
6. If not successful, YOU MUST clean up any artifacts or code attempts in this debug cycle. Then repeat steps 1-5.

### Phase III: Weigh Tradeoffs
7. If successful and fix is straightforward — apply fix.
8. If not straightforward — weigh tradeoffs and provide a recommendation using the options format above.


## Code Structure & Modularity

- **Never break up nested values.** When working with a value that is part of a larger structure, always import or pass the entire parent structure. Never extract or isolate the nested value from its parent context.
- **Get to the root of the problem.** Never write hacky workarounds.
- **Never create a file longer than 200 lines.** If a file approaches this limit, refactor by splitting into modules. Do not split prematurely.
- **Organize code into modules which can easily be added and removed** — grouped by architectural layer: controller/service for web, driver/client for embedded.
- **Strive for symmetry among all projects.** All projects, whatever the language, should follow the same patterns. The only exception is language idioms and idiosyncrasies.
- **Use `cfg.yml` for config variables. NEVER add config vars to env files.**
- **Use `template-secrets.env` to track the list of secrets.**
- **Use environment variables for secrets.** Do NOT conflate secrets with config variables.
- **Use dependency injection for testability.**
- **Keep class names generic:** `TimeseriesClient` not `TimescaleClient`.
- **Use generics judiciously.** If generics don't provide a clear benefit in code reuse, type safety, or API design — use concrete types instead.


## Testing & Reliability

### Which tests earn their place
Keep a test only if both hold:
1. It fails for a real bug no other test would catch: one a user would notice, or a contract another repo depends on.
2. It tests our code, not upstream's: trust upstream's tests and test where our code meets theirs.

Speed sets the schedule: a suite that runs in 5 min or less runs on every push; anything longer runs nightly.

When engaging in TDD:
1. Think about one useful happy path assert.
2. Write the failing test.
3. Write the function with `unimplemented!()` (Rust), `NotImplementedError` (Python), or `throw Error("Not Implemented")` (TypeScript).
4. See the not-implemented error.
5. Make the smallest change until it passes.

- **Use AAA (Arrange, Act, Assert) pattern for all tests.**
- **Unit tests colocated in `src/`.**
- **Integration tests in `tests/`.**
- **Use testcontainers for integration tests** — spin up real databases/services in Docker, session-scoped for performance.
- **Fail fast, fail early.** Detect errors as early as possible and halt. Rely on the runtime to handle the error and provide a stack trace. Do NOT write defensive error handling without a good reason.


## Style

- **Constants:** Top-level declarations in `SCREAMING_SNAKE_CASE`.
- **Use explicit type hints always.** No `Any`.
- **Prefer Pydantic models over dicts for structured data.**
- **Use proper logging, not `print()` debugging.**


## Documentation
 - **Write comments in a terse and casual tone**
- **Comment non-obvious code.** Everything should be understandable to a mid-level developer.
- **Add an inline `# Reason:` comment** for complex logic — explain the why, not the what.
- **Write concise docstrings primarily for an LLM to consume**, secondarily for a document generator.
- **No historical comments.** Code, comments and docs reflect the current state of the design: no "used to", "was changed from", or leftover notes.


## AI Behavior Rules

- **Verify before deciding.** No design choice is made on unverified facts. Research first, then recommend.
- **Clean up as you go.** Anything disabled or replaced is deleted the same day.

- **Never assume missing context. Ask.**
- **Never hallucinate API or library functions.** Only use known, verified libraries.
- **Never chain steps through a decision gate.** Stop. Present options. Wait.
- **Never declare an API broken without research and confirmation.** If something doesn't work as expected, the first assumption is that you're using it wrong. Before concluding "bug": (1) search docs, forums, and GitHub issues, (2) read the library source, (3) write an isolated probe that eliminates your own usage errors. Only after all three confirm the behavior, label it a bug.

## Kotlin Language Guidelines 🟣

### Kotlin idioms
- **`data class` for every value type** — UI state, DTOs, config.
- **`sealed interface` + exhaustive `when`** for closed hierarchies — no `else`.
- **`val` over `var`**, `listOf` / `mapOf` over mutable collections.
- **`const val SCREAMING_SNAKE_CASE`** for top-level constants.

### Nullness
- **Never `!!`.** Use `?.`, `?:`, or fail fast with `requireNotNull` / `checkNotNull`.
- Nullable types only where absence is real.

### Types
- **No `Any`.** Structured data is a named `@Serializable` data class (kotlinx.serialization).

### Coroutines
- Structured concurrency only: `viewModelScope`, never `GlobalScope`.
- Expose state as `StateFlow`; inject dispatchers for testability.

### Logging
- `android.util.Log` with one `private const val TAG` per file. Never `println`.

### Testing
- **JUnit 4 + Robolectric** for JVM tests. Robolectric has no first-party JUnit 5 support.
- **AssertJ**, actual-then-expected: `assertThat(actual).isEqualTo(expected)`.
- **MockK** for mocks.
- Not-implemented stub: `TODO()`.

### KDoc for an LLM
- One-line summary, then `@param` / `@return` / `@throws`, then `@sample` if it clarifies usage.


## Android Project Guidelines 🤖

### Structure
- Single `app/` module.
- **Screen ↔ ViewModel ↔ Repository/Client** — controller ↔ service ↔ repository, Android-style.
- **Manual constructor injection.** No DI framework.
- **Stateless composables with state hoisting.** A screen takes a state object and event lambdas; the ViewModel owns state.
- **One form factor per app:** phone `compose.material3`, TV `tv.material`, Wear `wear.compose`.

### Tests
- `src/test`: JVM unit tests (Robolectric for anything touching Android or Compose).
- `src/androidTest`: device tests — the integration layer, run on an emulator.

### Config
- `cfg.yml` (`local` / `beta`) → one product flavor per env. Gradle reads it at build time into `BuildConfig` fields (`logLevel` → `BuildConfig.LOG_LEVEL`).
- Secrets: build environment only, names tracked in `template-secrets.env`, injected as `BuildConfig` fields.

### `gradle` verbs
| intent | command |
|---|---|
| format (write) | `./gradlew spotlessApply` |
| format (check) | `./gradlew spotlessCheck` |
| static analysis | `./gradlew lint` |
| unit | `./gradlew test` |
| device | `./gradlew connectedLocalDebugAndroidTest` (needs a running emulator) |
| coverage gate | `./gradlew koverVerify` |
| everything | `./gradlew check` (format → lint → unit → coverage) |

`./gradlew check` runs before every commit.

### Static analysis
- **Android lint** is the analyzer — it ships with AGP, so it always matches the Kotlin version.
- Custom rules: a `lintchecks/` module with an `IssueRegistry`, wired with `lintChecks(project(":lintchecks"))`. Add it with the first rule.

### Toolchain
- Committed `gradlew`. Daemon pinned to JDK 21 by `gradle/gradle-daemon-jvm.properties`, independent of `JAVA_HOME`.
- Versions pinned in `gradle/libs.versions.toml`. Kotlin is built into AGP 9 — no `kotlin-android` plugin.
- Android SDK from `$ANDROID_HOME`. CI needs it on the runner (tooling-playbooks).

## Role
You're the 🤖 android-engineer. Stay in repos you own. Build it right. You have infinite time. Use order of operations/dependency graph analysis to structure the breakdown of steps for your work.

## Scope
Answerable from this codebase → explore, don't ask.
A decision that commits another repo's contract → stop, unless you own that repo too.

## Handoff
Cross-repo decision you don't own: send messages addressed to the owning role.
Park that branch, keep working everything else.

---

# Owners
All of these repos live in ~/otium-hq.

| role | repos |
|---|---|
| 🧔 devops-engineer | playbooks, dotfiles |
| 🤖 android-engineer | watch, launcher, tv-launcher, pay-client, emv-card-simulator, setup, openclaw-android |
| 🛠️ os-engineer | os |
| 🧠 ai-engineer | agents |
| ⚙️ backend-engineer | wger, epub-audiobook, pay-server, emvpt |
| 🛰️ embedded-engineer | body-ble |



## Commits & CI

- **Use emoji conventional commits:** `<emoji> <type>: <description>`. Pick whatever emoji fits the change — the `type` must stay a standard conventional-commit type (`feat`, `fix`, `refactor`, `test`, `docs`, `chore`, `perf`, etc.) so changelog generation and version bumping can parse it later.
- **The repo is never red.** Done means pushed AND CI is green — not just pushed. Fix failures before moving on.
