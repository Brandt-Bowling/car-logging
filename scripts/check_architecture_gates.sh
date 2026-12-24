#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

python3 - <<'PYEOF'
import pathlib
import re
import subprocess
import sys

failures: list[str] = []

# Temporary baseline allowlist for pre-existing violations tracked by GitHub tickets.
# New violations in any other file fail immediately; stale entries fail once fixed.
GATE_ALLOWLISTS: dict[str, set[str]] = {
    "Gate 13": {
        "app/src/main/kotlin/com/example/car_logger/data/insights/VehicleCostHistoryCalculator.kt",  # #132
    },
    "Gate 14": {
        "app/src/main/kotlin/com/example/car_logger/ui/screens/home/HomeViewModel.kt",  # #133
        "app/src/main/kotlin/com/example/car_logger/ui/screens/home/tabs/settings/SettingsViewModel.kt",  # #134
    },
}
matched_allowlisted: set[tuple[str, str]] = set()


def scan_pattern(
    gate: str,
    pattern: re.Pattern[str],
    rel: str,
    text: str,
    message_fn,
) -> None:
    allowed = GATE_ALLOWLISTS.get(gate, set())
    for m in pattern.finditer(text):
        if rel in allowed:
            matched_allowlisted.add((gate, rel))
            continue
        line_no = text[:m.start()].count("\n") + 1
        failures.append(f"[{gate}] {rel}:{line_no} {message_fn(m)}")


main_files = sorted(pathlib.Path("app/src/main/kotlin").rglob("*.kt"))

# Structural & safety architecture invariants (Gates 1-14)
main_rules = [
    (
        "Gate 1",
        re.compile(r"\.collectAsState\("),
        lambda _rel: True,
        lambda _m: "uses .collectAsState(. Use .collectAsStateWithLifecycle() instead.",
    ),
    (
        "Gate 2",
        re.compile(r"\bAndroidViewModel\b"),
        lambda _rel: True,
        lambda _m: "references AndroidViewModel. Inject dependencies via AppContainer instead.",
    ),
    (
        "Gate 3",
        re.compile(r"(?m)^\s*(?:(?:public|internal)\s+)?(?:val|var)\s+[A-Za-z0-9_]+\s*(?::[^=]+)?=\s*Mutable(?:State|Shared)Flow\s*(?:<[^>]+>)?\s*\("),
        lambda rel: "/ui/" in rel,
        lambda _m: "exposes non-private MutableStateFlow/MutableSharedFlow. Keep backing flow private and expose StateFlow.",
    ),
    (
        "Gate 4",
        re.compile(r"\bOkHttpClient(?:\.Builder)?\("),
        lambda rel: not rel.endswith("di/AppContainer.kt"),
        lambda _m: "instantiates OkHttpClient directly. Reuse AppContainer's shared client.",
    ),
    (
        "Gate 6",
        re.compile(r"0xFF(?:0F4020|D3F5DC|81E6A1|0B5F2A|C6F7D4|072711)\b", re.IGNORECASE),
        lambda rel: "/ui/theme/" not in rel,
        lambda m: f"duplicates savings hex literal {m.group(0)}. Use ExpressiveThemeTokens.",
    ),
    (
        "Gate 7",
        re.compile(r"(?m)^\s*import\s+android\.(?:content\.Context|app\.Application|app\.Activity)\b|\bandroid\.(?:content\.Context|app\.Application|app\.Activity)\b"),
        lambda rel: rel.endswith("ViewModel.kt") or ("/ui/" in rel and rel.endswith("Controller.kt")),
        lambda _m: "references Android Context/Application/Activity in a ViewModel or UI controller. Inject platform seams via AppContainer instead.",
    ),
    (
        "Gate 10",
        re.compile(r"\b(?:GlobalScope|runBlocking)\b"),
        lambda _rel: True,
        lambda m: f"uses {m.group(0)}. Use structured concurrency (viewModelScope, rememberCoroutineScope, or injected applicationScope) instead.",
    ),
    (
        "Gate 11",
        re.compile(r"\bCoroutineScope\("),
        lambda rel: not (rel.endswith("CarLoggerApplication.kt") or rel.endswith("di/AppContainer.kt")),
        lambda _m: "creates an ad-hoc CoroutineScope. Reuse viewModelScope, rememberCoroutineScope(), or an injected scope from AppContainer.",
    ),
    (
        "Gate 12",
        re.compile(r"\bgetSharedPreferences\("),
        lambda rel: not rel.endswith("data/migration/FlutterDataMigrator.kt"),
        lambda _m: "uses SharedPreferences directly. Use Jetpack DataStore (PreferencesManager) instead.",
    ),
    (
        "Gate 13",
        re.compile(r"(?m)^\s*import\s+com\.example\.car_logger\.ui\."),
        lambda rel: rel.startswith("app/src/main/kotlin/com/example/car_logger/data/") or rel.startswith("app/src/main/kotlin/com/example/car_logger/services/"),
        lambda _m: "imports from ui layer inside data/ or services/. Keep layer dependencies strictly one-way (ui -> data/services).",
    ),
    (
        "Gate 14",
        re.compile(r"\bMutableSharedFlow\b"),
        lambda rel: "/ui/" in rel,
        lambda _m: "uses MutableSharedFlow in ui/. Model one-shot UI events as transient state with explicit consumption or a buffered Channel instead.",
    ),
]

for path in main_files:
    rel = path.as_posix()
    text = path.read_text(encoding="utf-8")
    for gate, pattern, path_pred, message_fn in main_rules:
        if path_pred(rel):
            scan_pattern(gate, pattern, rel, text, message_fn)

for gate, allowed_paths in GATE_ALLOWLISTS.items():
    for allowed_rel in sorted(allowed_paths):
        if (gate, allowed_rel) not in matched_allowlisted:
            failures.append(
                f"[{gate}] {allowed_rel} is listed in GATE_ALLOWLISTS but has no violation; remove the stale allowlist entry."
            )

# Gate 5 & Gate 9: Zero legacy generativeai or GoogleSignIn references in app/ or gradle/
generativeai_re = re.compile(r"com\.google\.ai\.client\.generativeai")
legacy_google_signin_rules = [
    ("com.google.android.gms.auth.api.signin", re.compile(r"com\.google\.android\.gms\.auth\.api\.signin")),
    ("GoogleSignIn*", re.compile(r"\bGoogleSignIn\w*\b")),
    ("toGoogleSignInAccount", re.compile(r"\btoGoogleSignInAccount\b")),
    ("GoogleAccountCredential", re.compile(r"\bGoogleAccountCredential\b")),
]
for root_name in ("app", "gradle"):
    root_dir = pathlib.Path(root_name)
    if not root_dir.exists():
        continue
    for path in sorted(root_dir.rglob("*")):
        if not path.is_file():
            continue
        if path.parts[:2] == ("app", "build"):
            continue
        if path.suffix not in {".kt", ".kts", ".toml", ".pro", ".xml"}:
            continue
        text = path.read_text(encoding="utf-8", errors="ignore")
        rel = path.as_posix()
        scan_pattern(
            "Gate 5",
            generativeai_re,
            rel,
            text,
            lambda _m: "references deprecated com.google.ai.client.generativeai.",
        )
        if root_name == "app" and path.parts[:2] == ("app", "src") and path.name != "ArchitectureGateTest.kt":
            for label, regex in legacy_google_signin_rules:
                scan_pattern(
                    "Gate 9",
                    regex,
                    rel,
                    text,
                    lambda _m, lbl=label: f"references forbidden legacy GoogleSignIn API ({lbl}).",
                )

# Gate 8: Repo doc/script pointers in AGENTS.md must exist and be tracked by git
agents_md = pathlib.Path("AGENTS.md")
if agents_md.exists():
    agents_text = agents_md.read_text(encoding="utf-8")
    pointer_re = re.compile(r"`((?:docs|scripts)/[^\s`*?]+|CODING_STANDARDS\.md|GLOSSARY\.md)`")
    git_ok = (
        subprocess.run(
            ["git", "rev-parse", "--is-inside-work-tree"],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        ).returncode
        == 0
    )
    seen_refs: set[str] = set()
    for m in pointer_re.finditer(agents_text):
        ref = m.group(1)
        if ref in seen_refs:
            continue
        seen_refs.add(ref)
        line_no = agents_text[:m.start()].count("\n") + 1
        fs_target = ref.rstrip("/")
        if not pathlib.Path(fs_target).exists():
            failures.append(f"[Gate 8] AGENTS.md:{line_no} references missing path '{ref}'.")
        elif git_ok:
            tracked = (
                subprocess.run(
                    ["git", "ls-files", "--error-unmatch", fs_target],
                    stdout=subprocess.DEVNULL,
                    stderr=subprocess.DEVNULL,
                ).returncode
                == 0
            )
            if not tracked:
                failures.append(
                    f"[Gate 8] AGENTS.md:{line_no} references untracked path '{ref}'. Commit it or update AGENTS.md."
                )

if failures:
    print(f"\nArchitecture gate check FAILED ({len(failures)} violation(s)):", file=sys.stderr)
    for err in failures:
        print(f"  - {err}", file=sys.stderr)
    sys.exit(1)

if matched_allowlisted:
    print(
        f"Architecture gates PASSED ({len(main_files)} main files checked; "
        f"{len(matched_allowlisted)} allowlisted baseline file(s) tracked for migration)."
    )
else:
    print(f"Architecture gates PASSED ({len(main_files)} main files checked).")
PYEOF
