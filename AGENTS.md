# Agent Guidelines & Project Memory

## Workspace & Verification

- **Worktree setup**: Run `./scripts/setup_worktree.sh` right after `git worktree add` to copy gitignored `app/google-services.json` and `local.properties` (enable automatic setup once with `git config core.hooksPath githooks`).
- **Fast inner loop**: While iterating, run `./gradlew spotlessApply :app:detektDebug checkArchitectureGates` plus targeted `./gradlew :app:testDebugUnitTest --tests <Class>`.
- **Full verification**: Run `./gradlew check assembleDebug` (unit tests, Android/Compose lint via `app/lint.xml`, Detekt via `config/detekt/detekt.yml` and `config/detekt/baseline.xml`, Spotless/ktlint via `.editorconfig`, architecture gates via `scripts/check_architecture_gates.sh`, and debug APK build) before opening or merging a PR.
- **Compose visual QA**: For UI/layout changes, render `@Preview` PNGs headlessly via `android preview render` (see the `android-cli` skill) to inspect `360dp` Light/Dark layout before opening a PR.
- **Code review standards**: Read `CODING_STANDARDS.md` during review for architecture, Compose ergonomics, and modularity judgement calls.

## Agent skills

- **Issue tracker**: Track issues and specs in GitHub Issues (`Brandt-Bowling/car-logging`) via `gh`. See `docs/agents/issue-tracker.md`.
- **Triage labels**: Use the five-role triage label vocabulary mapped in `docs/agents/triage-labels.md`.
- **Domain docs**: Single-context layout (`GLOSSARY.md` and `docs/adr/` at the repo root). Read `docs/agents/domain.md` before exploring domain logic.
