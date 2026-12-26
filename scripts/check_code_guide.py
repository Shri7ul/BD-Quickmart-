#!/usr/bin/env python3
"""Validate the five BD QuickMart CODE_GUIDE.md files.

Checks:
  1. Every backticked repository path in the guides exists.
  2. Every Spring controller endpoint is documented in docs/CODE_GUIDE.md
     and backend/CODE_GUIDE.md.
  3. Every ```mermaid block is structurally valid (known diagram type,
     balanced brackets/quotes, closed sub-blocks, no unclosed fence).

Exit code 0 = all checks pass, 1 = at least one problem.
Usage: python scripts/check_code_guide.py [repo-root]
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

GUIDES = [
    "docs/CODE_GUIDE.md",
    "backend/CODE_GUIDE.md",
    "customer-app/CODE_GUIDE.md",
    "rider-app/CODE_GUIDE.md",
    "admin-web/CODE_GUIDE.md",
]

PATH_ROOTS = (
    "backend/",
    "customer-app/",
    "rider-app/",
    "admin-web/",
    "docs/",
    "scripts/",
    "installers/",
    "infrastructure/",
    "ai/",
    "apps/",
    ".github/",
)
TOP_LEVEL_FILES = {
    "README.md",
    "PROJECT_KNOWLEDGE.md",
    "plan.md",
    "render.yaml",
    "LICENSE",
    "start-backend.ps1",
    ".env.example",
}
BACKTICK_RE = re.compile(r"`([^`\n]+)`")

MERMAID_HEADERS = (
    "flowchart",
    "graph",
    "sequenceDiagram",
    "erDiagram",
    "classDiagram",
    "stateDiagram",
    "stateDiagram-v2",
    "journey",
    "gantt",
    "pie",
    "mindmap",
    "timeline",
)


def strip_anchor(token: str) -> str:
    return token.split("#", 1)[0]


def is_path_candidate(token: str) -> bool:
    token = token.strip()
    if not token or " " in token:
        return False
    for bad in ("<", ">", "*", "{", "}", "|", "...", "://", "`"):
        if bad in token:
            return False
    if token.startswith("/") or token.startswith("~"):
        return False
    if token.endswith(":"):
        return False
    if token in TOP_LEVEL_FILES:
        return True
    if not token.startswith(PATH_ROOTS):
        return False
    # Tokens ending in a known non-file suffix are names, not paths.
    if token.endswith((".java", ".dart", ".tsx", ".ts", ".sql", ".md", ".yml",
                       ".yaml", ".json", ".sh", ".ps1", ".txt", ".apk", ".xml",
                       ".properties", ".example", ".py", "/")):
        return True
    # Directory / pattern-like tokens with a dot in the last segment.
    last = token.rstrip("/").rsplit("/", 1)[-1]
    return "." in last


def check_paths(root: Path, guides: list[Path]) -> list[str]:
    problems: list[str] = []
    seen: set[tuple[str, str]] = set()
    for guide in guides:
        text = guide.read_text(encoding="utf-8")
        for m in BACKTICK_RE.finditer(text):
            token = strip_anchor(m.group(1).strip())
            if not is_path_candidate(token):
                continue
            rel = token.rstrip("/")
            if not rel:
                continue
            # Runtime-only files are git-ignored and may not exist locally.
            if rel.rsplit("/", 1)[-1] in (".env", "key.properties"):
                continue
            key = (guide.name, rel)
            if key in seen:
                continue
            seen.add(key)
            target = root / rel
            if not target.exists():
                # Some tokens are glob-like without a literal '*'.
                if any(ch in rel for ch in "[]"):
                    continue
                line = text.count("\n", 0, m.start()) + 1
                problems.append(
                    f"{guide.relative_to(root)}:{line}: path does not exist: {token}"
                )
    return problems


def parse_controllers(root: Path) -> list[tuple[str, str, str]]:
    """Return (HTTP method, full path, controller.method) for every mapping."""
    endpoints: list[tuple[str, str, str]] = []
    mapping_re = re.compile(
        r"@(Get|Post|Put|Patch|Delete)Mapping(?:\s*\(\s*(?:value\s*=\s*)?\"([^\"]*)\")?"
    )
    base_re = re.compile(r"@RequestMapping\s*\(\s*\"([^\"]*)\"")
    controllers = sorted(
        (root / "backend/src/main/java").rglob("*Controller.java")
    )
    for ctrl in controllers:
        src = ctrl.read_text(encoding="utf-8")
        base_match = base_re.search(src)
        base = base_match.group(1).rstrip("/") if base_match else ""
        class_name = ctrl.stem
        for m in mapping_re.finditer(src):
            verb = m.group(1).upper()
            sub = m.group(2) or ""
            if sub and not sub.startswith("/"):
                sub = "/" + sub
            full = (base + sub) or "/"
            full = re.sub(r"/{2,}", "/", full)
            # Method name: first identifier after the annotation's closing paren.
            tail = src[m.end():]
            close = tail.find(")")
            after = tail[close + 1:] if close >= 0 else tail
            name_m = re.search(r"(?:public|protected|private)?\s*[\w<>, ?\[\]]+\s+(\w+)\s*\(", after)
            method_name = name_m.group(1) if name_m else "?"
            endpoints.append((verb, full, f"{class_name}.{method_name}"))
    return endpoints


def endpoint_documented(text: str, verb: str, path: str) -> bool:
    # Match table rows like: | GET | `/api/v1/...` | ... or prose with backticks.
    escaped = re.escape(path)
    patterns = [
        rf"\|\s*{verb}\s*\|\s*`{escaped}`",
        rf"\b{verb}\s+`{escaped}`",
    ]
    return any(re.search(p, text) for p in patterns)


def check_endpoints(root: Path, guides: list[Path]) -> list[str]:
    problems: list[str] = []
    endpoints = parse_controllers(root)
    if not endpoints:
        return ["no controller endpoints found under backend/src/main/java"]
    targets = [root / "docs/CODE_GUIDE.md", root / "backend/CODE_GUIDE.md"]
    texts = {p: p.read_text(encoding="utf-8") for p in targets if p.exists()}
    for verb, path, name in endpoints:
        for guide, text in texts.items():
            if not endpoint_documented(text, verb, path):
                problems.append(
                    f"{guide.relative_to(root)}: endpoint not documented: "
                    f"{verb} {path} ({name})"
                )
    return problems


def strip_quoted(line: str) -> str:
    out = []
    in_quote = False
    i = 0
    while i < len(line):
        ch = line[i]
        if ch == '"':
            in_quote = not in_quote
            out.append('"')
        elif not in_quote:
            out.append(ch)
        i += 1
    return "".join(out)


def check_mermaid_block(guide: Path, start_line: int, block: str) -> list[str]:
    problems: list[str] = []
    lines = block.splitlines()
    non_empty = [ln.strip() for ln in lines if ln.strip()]
    if not non_empty:
        return [f"{guide}:{start_line}: empty mermaid block"]
    header = non_empty[0].split()[0].rstrip(";")
    if header not in MERMAID_HEADERS:
        problems.append(
            f"{guide}:{start_line}: unknown mermaid diagram type '{header}'"
        )
        return problems

    if header in ("sequenceDiagram",):
        stack = 0
        for idx, raw in enumerate(non_empty[1:], start=2):
            ln = raw.strip()
            if ln.startswith("%%"):
                continue
            first = ln.split()[0].rstrip(":")
            if first in ("loop", "alt", "opt", "par", "critical", "break", "rect", "box"):
                stack += 1
                continue
            if first == "end":
                stack -= 1
                if stack < 0:
                    problems.append(
                        f"{guide}:{start_line + idx - 1}: unexpected 'end'"
                    )
                    stack = 0
                continue
            if first in ("sequenceDiagram", "participant", "actor", "Note", "note",
                         "activate", "deactivate", "autonumber", "else", "and",
                         "title", "link", "links", "properties", "details",
                         "create", "destroy"):
                continue
            if "-->" not in ln and "->" not in ln and "-)" not in ln and "-x" not in ln:
                problems.append(
                    f"{guide}:{start_line + idx - 1}: not a valid sequence line: {ln[:60]}"
                )
        if stack != 0:
            problems.append(
                f"{guide}:{start_line}: {stack} unclosed sequence block(s) (missing 'end')"
            )
        return problems

    if header == "erDiagram":
        # erDiagram uses `{` for entity attribute blocks and `||--o{` for
        # cardinality, so only validate entity block braces here.
        depth = 0
        rel_re = re.compile(r"(\|\||\}o|\}\||o\{|o\||\|\{)--(\|\||o\{|o\||\|\{)")
        for idx, raw in enumerate(non_empty[1:], start=2):
            ln = raw.strip()
            if ln.startswith("%%"):
                continue
            if ln.endswith("{"):
                depth += 1
            elif ln == "}":
                depth -= 1
                if depth < 0:
                    problems.append(
                        f"{guide}:{start_line + idx - 1}: unexpected '}}'"
                    )
                    depth = 0
            elif ":" in ln and "--" in ln and not rel_re.search(ln):
                problems.append(
                    f"{guide}:{start_line + idx - 1}: invalid relationship: {ln[:60]}"
                )
            if ln.count('"') % 2 != 0:
                problems.append(
                    f"{guide}:{start_line + idx - 1}: unbalanced double quote: {ln[:60]}"
                )
        if depth != 0:
            problems.append(
                f"{guide}:{start_line}: {depth} unclosed entity block(s)"
            )
        return problems

    # Generic bracket/quote/subgraph validation for all other diagram types.
    subgraph_depth = 0
    for idx, raw in enumerate(lines):
        ln = raw.strip()
        if not ln or ln.startswith("%%"):
            continue
        if ln.count('"') % 2 != 0:
            problems.append(
                f"{guide}:{start_line + idx}: unbalanced double quote: {ln[:60]}"
            )
        cleaned = strip_quoted(ln)
        stack: list[str] = []
        pairs = {")": "(", "]": "[", "}": "{"}
        for ch in cleaned:
            if ch in "([{":
                stack.append(ch)
            elif ch in ")]}":
                if not stack or stack[-1] != pairs[ch]:
                    problems.append(
                        f"{guide}:{start_line + idx}: unbalanced '{ch}': {ln[:60]}"
                    )
                    break
                stack.pop()
        if stack:
            problems.append(
                f"{guide}:{start_line + idx}: unclosed bracket: {ln[:60]}"
            )
        if header in ("flowchart", "graph"):
            if re.match(r"^subgraph\b", cleaned):
                subgraph_depth += 1
            elif cleaned == "end" or cleaned.startswith("end "):
                subgraph_depth -= 1
                if subgraph_depth < 0:
                    problems.append(
                        f"{guide}:{start_line + idx}: unexpected 'end'"
                    )
                    subgraph_depth = 0
    if header in ("flowchart", "graph") and subgraph_depth != 0:
        problems.append(
            f"{guide}:{start_line}: {subgraph_depth} unclosed subgraph block(s)"
        )
    return problems


def check_mermaid(root: Path, guides: list[Path]) -> list[str]:
    problems: list[str] = []
    for guide in guides:
        text = guide.read_text(encoding="utf-8")
        lines = text.splitlines()
        in_block = False
        block_lines: list[str] = []
        block_start = 0
        for idx, line in enumerate(lines, start=1):
            stripped = line.strip()
            if not in_block:
                if stripped.startswith("```mermaid"):
                    in_block = True
                    block_lines = []
                    block_start = idx
            else:
                if stripped.startswith("```"):
                    in_block = False
                    problems.extend(
                        check_mermaid_block(guide.relative_to(root), block_start, "\n".join(block_lines))
                    )
                else:
                    block_lines.append(line)
        if in_block:
            problems.append(
                f"{guide.relative_to(root)}:{block_start}: unclosed ```mermaid fence"
            )
    return problems


def main() -> int:
    root = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else Path(__file__).resolve().parent.parent
    guides = [root / g for g in GUIDES]
    missing = [g for g in GUIDES if not (root / g).exists()]
    if missing:
        print("Missing guide files:")
        for g in missing:
            print(f"  - {g}")
        return 1

    problems: list[str] = []
    problems.extend(check_paths(root, guides))
    problems.extend(check_endpoints(root, guides))
    problems.extend(check_mermaid(root, guides))

    endpoints = parse_controllers(root)
    if problems:
        print(f"CODE_GUIDE check FAILED ({len(problems)} problem(s)):")
        for p in problems:
            print(f"  - {p}")
        return 1
    print(
        f"CODE_GUIDE check OK: {len(guides)} guides, "
        f"{len(endpoints)} controller endpoints documented, "
        "all backticked paths exist, all Mermaid blocks valid."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
