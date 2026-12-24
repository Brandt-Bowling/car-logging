# Agent Guidelines & Project Memory

## Workspace & Verification

- **Worktree setup**: `.git/hooks/post-checkout` automatically copies gitignored `app/google-services.json` and `local.properties` into new worktrees. If either is missing and Gradle fails, run `./scripts/setup_worktree.sh`.
- **GitHub CLI (`gh`)**: Installed at `/opt/homebrew/bin/gh`.
- **Verification**: Run `./gradlew check assembleDebug` (unit tests, Android/Compose lint via `app/lint.xml`, Detekt static analysis via `config/detekt/detekt.yml`, Spotless/ktlint formatting via `.editorconfig`, architecture gates via `scripts/check_architecture_gates.sh`, and debug APK build) before opening or merging a PR. Run `./gradlew spotlessApply` to auto-format Kotlin and Gradle files.

## Standards & Guardrails

- **Automated checks**: Structural invariants live in `scripts/check_architecture_gates.sh`, Compose/Lifecycle lint errors live in `app/lint.xml`, Kotlin static analysis lives in `config/detekt/detekt.yml` (with baseline in `config/detekt/baseline.xml`), and formatting runs via Spotless/ktlint (`.editorconfig`) — all run under `./gradlew check`.
- **Code review standards**: Read `CODING_STANDARDS.md` during review for architecture, Compose ergonomics, and modularity judgement calls.

## Agent skills

- **Issue tracker**: Track issues and specs in GitHub Issues (`Brandt-Bowling/car-logging`) via `gh`. See `docs/agents/issue-tracker.md`.
- **Triage labels**: Use the five-role triage label vocabulary mapped in `docs/agents/triage-labels.md`.
- **Domain docs**: Single-context layout (`GLOSSARY.md` and `docs/adr/` at the repo root). Read `docs/agents/domain.md` before exploring domain logic.
