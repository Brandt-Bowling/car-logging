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

# Structural & safety architecture invariants (Gates 1-8)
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
        re.compile(r"(?m)^\s*(?:val|var)\s+[A-Za-z0-9_]+\s*(?::[^=]+)?=\s*MutableStateFlow\("),
        lambda rel: "/ui/" in rel,
        lambda _m: "exposes public MutableStateFlow. Keep _state private and expose StateFlow.",
    ),
    (
        "Gate 4",
        re.compile(r"OkHttpClient\.Builder\("),
        lambda rel: not rel.endswith("di/AppContainer.kt"),
        lambda _m: "instantiates OkHttpClient.Builder(). Reuse AppContainer's shared client.",
    ),
    (
        "Gate 6",
        re.compile(r"0xFF(?:0F4020|D3F5DC|81E6A1|0B5F2A|C6F7D4|072711)\b", re.IGNORECASE),
        lambda rel: "/ui/theme/" not in rel,
        lambda m: f"duplicates savings hex literal {m.group(0)}. Use ExpressiveThemeTokens.",
    ),
    (
        "Gate 7",
        re.compile(r"(?m)^\s*import\s+android\.content\.Context\b"),
        lambda rel: rel.endswith("ViewModel.kt"),
        lambda _m: "imports android.content.Context in a ViewModel. Inject platform seams via AppContainer instead.",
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

if failures:
    print(f"\nArchitecture gate check FAILED ({len(failures)} violation(s)):", file=sys.stderr)
    for err in failures:
        print(f"  - {err}", file=sys.stderr)
    sys.exit(1)

print(f"Architecture gates PASSED ({len(main_files)} main files checked).")
PYEOF
