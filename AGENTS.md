# Agent Guidelines & Project Memory

## Git Worktrees: Required Setup (`google-services.json` & `local.properties`)

Both `app/google-services.json` and `local.properties` are gitignored and are not copied automatically when a new `git worktree` is created. Without them, `./gradlew` builds fail (`com.google.gms.google-services` requires `app/google-services.json` and Android Gradle Plugin requires `sdk.dir` in `local.properties`).

Whenever working in a new `git worktree`, run:
```bash
./scripts/setup_worktree.sh
```
Or copy them manually from the primary repository:
```bash
cp /Users/bbowling/Developer/car-logging/app/google-services.json app/google-services.json
cp /Users/bbowling/Developer/car-logging/local.properties local.properties
```

## CLI & Tooling Notes

- **GitHub CLI (`gh`)**: Installed at `/opt/homebrew/bin/gh`.
- **Verification**: Always run `./gradlew check assembleDebug` (which runs unit tests, lint, and `checkArchitectureGates`) before opening or merging a PR.

## Modularity & Architecture Guardrails

- **Enforced structural invariants (`./gradlew checkArchitectureGates`, attached to `./gradlew check`)**:
  - Collect flows in Compose with `collectAsStateWithLifecycle()` (never `collectAsState()`).
  - Inject collaborators via `AppContainer` and `AppViewModelFactories` (no `AndroidViewModel`).
  - Expose immutable `StateFlow`/`SharedFlow` from UI state holders (no public `MutableStateFlow` under `ui/`).
  - Reuse `AppContainer`'s shared `OkHttpClient` pool (no ad-hoc `OkHttpClient.Builder()` outside `AppContainer`).
  - Zero references to deprecated `com.google.ai.client.generativeai` in `app/` or `gradle/`.
  - Keep savings/work theme colors centralized in `ExpressiveThemeTokens`.
- **Guidance (code-reviewed)**:
  - Keep `ViewModel`s free of `android.content.Context` imports.
  - Favor DRY abstractions, cohesive composable and domain helper extraction, shallow nesting, and readability over arbitrary line quotas.
  - Group large parameter lists or callbacks into cohesive `@Immutable` UI state or calculation context types.
- **Architecture & Compose Lint (`app/lint.xml` + `compose-lint-checks`)**:
  - Place pure math and domain calculations in `data/` or `services/` calculators with JVM unit tests.
  - Follow Slack Compose lint rules (`ComposeViewModelForwarding`, `ComposeViewModelInjection`, `ComposeParameterOrder`, `ComposeMutableParameters`, `ComposePreviewPublic`, `ComposeMultipleContentEmitters`).

## Agent skills

### Issue tracker

Issues and specs are tracked in GitHub Issues (`Brandt-Bowling/car-logging`) via the `gh` CLI. See `docs/agents/issue-tracker.md`.

### Triage labels

Default five-role triage label vocabulary (`needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`). See `docs/agents/triage-labels.md`.

### Domain docs

Single-context layout (`GLOSSARY.md` and `docs/adr/` at the repo root). See `docs/agents/domain.md`.
