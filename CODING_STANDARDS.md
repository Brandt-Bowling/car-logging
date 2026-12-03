# Coding Standards

Review-stage judgement calls for `car-logging`. Mechanical invariants are enforced by `scripts/check_architecture_gates.sh` and `app/lint.xml` via `./gradlew check` and are intentionally omitted here.

## Architecture & Domain Boundaries

- Place pure math, date-window, and domain calculations in stateless calculators under `data/` or `services/` with fast JVM unit tests.
- Extract multi-step or reused business workflows into focused use cases under `services/` rather than expanding ViewModels.
- Keep `Flow.map` and state derivation operators pure; trigger startup or one-time side effects explicitly rather than inside transform lambdas.
- Use domain terms as defined in `GLOSSARY.md` and respect decisions recorded in `docs/adr/`.

## Compose UI & State Ergonomics

- Group large parameter lists or related callback sets into cohesive `@Immutable` UI state, action, or calculation context types.
- Hoist suspend callbacks into reusable sheets and dialogs instead of passing concrete service instances down the composable tree.
- For one-shot UI events that must survive lifecycle pauses (toasts, snackbars, navigation, auth prompts), prefer modeling transient state with an explicit consumption callback (or a buffered `Channel`) over `MutableSharedFlow`.

## Modularity & Readability

- Favor DRY abstractions, cohesive composable and helper extraction, shallow nesting, and clear intent over arbitrary file line quotas.
- Keep `ViewModel` collaborator visibility `private` or `internal` so UI composables consume exposed state and actions rather than reaching through to data-layer dependencies.
