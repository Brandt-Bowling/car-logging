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

def scan_pattern(
    gate: str,
    pattern: re.Pattern[str],
    rel: str,
    text: str,
    message_fn,
) -> None:
    for m in pattern.finditer(text):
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

# Gate 15: Ban wall-clock calendar calls in unit tests (inject a fixed clock/date instead)
test_files = sorted(pathlib.Path("app/src/test/kotlin").rglob("*.kt"))
wall_clock_test_re = re.compile(r"\b(?:LocalDate|LocalDateTime|YearMonth)\.now\(")
for path in test_files:
    rel = path.as_posix()
    text = path.read_text(encoding="utf-8")
    scan_pattern(
        "Gate 15",
        wall_clock_test_re,
        rel,
        text,
        lambda m: f"calls {m.group(0)} in a test. Use a fixed LocalDate/LocalDateTime/YearMonth and inject a clock instead.",
    )

# Gate 16: Cap non-@Preview @Composable parameter counts at 12
def strip_kotlin_comments_and_strings(source: str) -> str:
    out: list[str] = []
    i = 0
    n = len(source)
    while i < n:
        ch = source[i]
        nxt = source[i + 1] if i + 1 < n else ""
        if ch == "/" and nxt == "/":
            i += 2
            while i < n and source[i] != "\n":
                i += 1
        elif ch == "/" and nxt == "*":
            depth = 1
            i += 2
            while i < n and depth > 0:
                c2 = source[i]
                n2 = source[i + 1] if i + 1 < n else ""
                if c2 == "/" and n2 == "*":
                    depth += 1
                    i += 2
                elif c2 == "*" and n2 == "/":
                    depth -= 1
                    i += 2
                else:
                    if c2 == "\n":
                        out.append("\n")
                    i += 1
        elif source.startswith('"""', i):
            i += 3
            while i < n and not source.startswith('"""', i):
                if source[i] == "\n":
                    out.append("\n")
                i += 1
            i += 3
        elif ch == '"':
            i += 1
            while i < n and source[i] != '"':
                if source[i] == "\\" and i + 1 < n:
                    i += 2
                else:
                    i += 1
            i += 1
        else:
            out.append(ch)
            i += 1
    return "".join(out)

def count_top_level_params(inner: str) -> int:
    stripped = inner.strip()
    if not stripped:
        return 0
    d_paren = d_angle = d_brace = 0
    count = 1
    i = 0
    n = len(stripped)
    while i < n:
        ch = stripped[i]
        nxt = stripped[i + 1] if i + 1 < n else ""
        if ch == "-" and nxt == ">":
            i += 2
            continue
        if ch == "(":
            d_paren += 1
        elif ch == ")":
            d_paren -= 1
        elif ch == "<":
            d_angle += 1
        elif ch == ">":
            d_angle = max(0, d_angle - 1)
        elif ch == "{":
            d_brace += 1
        elif ch == "}":
            d_brace -= 1
        elif ch == "," and d_paren == 0 and d_angle == 0 and d_brace == 0:
            count += 1
        i += 1
    return count

MAX_COMPOSABLE_PARAMS = 12
composable_fun_re = re.compile(
    r"^\s*(?:(?:private|internal|public)\s+)?fun\s+([A-Z][A-Za-z0-9_]*)\s*\("
)
for path in main_files:
    rel = path.as_posix()
    cleaned = strip_kotlin_comments_and_strings(path.read_text(encoding="utf-8"))
    lines = cleaned.splitlines()
    for idx, line in enumerate(lines):
        m = composable_fun_re.match(line)
        if not m:
            continue
        window = "\n".join(lines[max(0, idx - 8):idx + 1])
        if "@Composable" not in window or "@Preview" in window:
            continue
        fname = m.group(1)
        rest = "\n".join(lines[idx:])
        open_idx = rest.find("(")
        depth = 0
        close_idx = -1
        for pos in range(open_idx, len(rest)):
            c = rest[pos]
            if c == "(":
                depth += 1
            elif c == ")":
                depth -= 1
                if depth == 0:
                    close_idx = pos
                    break
        if close_idx == -1:
            continue
        param_count = count_top_level_params(rest[open_idx + 1:close_idx])
        if param_count > MAX_COMPOSABLE_PARAMS:
            failures.append(
                f"[Gate 16] {rel}:{idx + 1} @Composable {fname} has {param_count} parameters "
                f"(max {MAX_COMPOSABLE_PARAMS}). Group cohesive state or callbacks into an @Immutable holder."
            )

if failures:
    print(f"\nArchitecture gate check FAILED ({len(failures)} violation(s)):", file=sys.stderr)
    for err in failures:
        print(f"  - {err}", file=sys.stderr)
    sys.exit(1)

print(f"Architecture gates PASSED ({len(main_files)} main files checked).")
PYEOF
