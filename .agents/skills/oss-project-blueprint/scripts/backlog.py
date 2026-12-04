#!/usr/bin/env python3
"""Deterministic backlog CLI for oss-project-blueprint: lint, render (EPICS.md), and next."""
import glob
import os
import re
import sys
from collections import defaultdict

VALID_STATUSES = {"Todo", "In Progress", "Blocked", "Done", "Dropped"}
VALID_SIZES = {"S", "M"}  # L must be split before execution


def parse_frontmatter(path: str):
    text = open(path, "r", encoding="utf-8").read()
    m = re.match(r"^---\s*\n(.*?)\n---\s*\n(.*)$", text, re.S)
    if not m:
        return None, text
    raw_fm, body = m.group(1), m.group(2)
    fm = {}
    for line in raw_fm.splitlines():
        line = line.strip()
        if not line or line.startswith("#") or ":" not in line:
            continue
        k, v = line.split(":", 1)
        k, v = k.strip(), v.strip()
        if v.startswith("[") and v.endswith("]"):
            inner = v[1:-1].strip()
            fm[k] = [x.strip().strip("'\"") for x in inner.split(",") if x.strip()] if inner else []
        elif v.lower() in ("null", "none", "~", ""):
            fm[k] = None
        else:
            fm[k] = v.strip("'\"")
    title_m = re.search(r"^#\s+(.+)$", body, re.M)
    fm["_title"] = title_m.group(1).strip() if title_m else os.path.basename(path)
    fm["_path"] = path
    fm["_body"] = body
    return fm, body


def load_tickets(root: str):
    tdir = os.path.join(root, "docs", "backlog", "tickets")
    files = sorted(glob.glob(os.path.join(tdir, "*.md")))
    tickets = []
    errors = []
    for f in files:
        fm, _ = parse_frontmatter(f)
        if fm is None:
            errors.append(f"{f}: missing YAML frontmatter")
        else:
            tickets.append(fm)
    return tickets, errors


def check_dag(by_id: dict):
    errors = []
    state = {}  # 0=unvisited, 1=visiting, 2=done

    def dfs(tid, stack):
        state[tid] = 1
        for dep in by_id[tid].get("depends_on") or []:
            if dep not in by_id:
                errors.append(f"{tid}: depends_on unknown ticket '{dep}'")
                continue
            if state.get(dep) == 1:
                cycle = " -> ".join(stack[stack.index(dep):] + [dep])
                errors.append(f"Dependency cycle detected: {cycle}")
            elif state.get(dep, 0) == 0:
                dfs(dep, stack + [dep])
        state[tid] = 2

    for tid in sorted(by_id):
        if state.get(tid, 0) == 0:
            dfs(tid, [tid])
    return errors


def cmd_lint(root: str) -> int:
    tickets, errors = load_tickets(root)
    if not tickets and not errors:
        print("No tickets found in docs/backlog/tickets/")
        return 0

    by_id = {}
    in_progress = []
    covered_frs = set()

    for t in tickets:
        p = t["_path"]
        tid = t.get("id")
        if not tid:
            errors.append(f"{p}: missing 'id'")
            continue
        if tid in by_id:
            errors.append(f"{p}: duplicate ticket id '{tid}'")
        by_id[tid] = t

        st = t.get("status")
        if st not in VALID_STATUSES:
            errors.append(f"{tid}: invalid status '{st}' (allowed: {sorted(VALID_STATUSES)})")
        if st == "In Progress":
            in_progress.append(tid)

        sz = t.get("size")
        if sz not in VALID_SIZES and st not in ("Done", "Dropped"):
            errors.append(f"{tid}: invalid size '{sz}' (must be S or M; split L tickets)")

        for fr in (t.get("implements") or []):
            covered_frs.add(fr)

        body = t["_body"]
        if "[NEEDS CLARIFICATION" in body or re.search(r"\bTBD\b", body):
            errors.append(f"{tid}: contains unresolved [NEEDS CLARIFICATION] or TBD")
        if not re.search(r"^##\s+Not in scope\b", body, re.M | re.I):
            errors.append(f"{tid}: missing '## Not in scope' section")
        ac_lines = re.findall(r"^\s*-\s*\[[ xX]\]\s*(.+)$", body, re.M)
        if not ac_lines:
            errors.append(f"{tid}: must have at least one Acceptance Criterion checklist item")
        for ac in ac_lines:
            if "Verify:" not in ac:
                errors.append(f"{tid}: AC missing 'Verify:' -> {ac[:70]}")

    if len(in_progress) > 1:
        errors.append(f"Multiple tickets In Progress ({', '.join(in_progress)}); max 1 allowed")

    errors.extend(check_dag(by_id))

    # FR traceability check against docs/PRD.md
    prd_path = os.path.join(root, "docs", "PRD.md")
    if os.path.exists(prd_path):
        prd_text = open(prd_path, "r", encoding="utf-8").read()
        if "[NEEDS CLARIFICATION" in prd_text:
            errors.append("docs/PRD.md: contains unresolved [NEEDS CLARIFICATION] marker")
        prd_frs = sorted(set(re.findall(r"\bFR-\d{3}\b", prd_text)))
        for fr in prd_frs:
            if fr not in covered_frs:
                errors.append(f"docs/PRD.md: requirement {fr} is not covered by any ticket's 'implements'")

    if errors:
        print(f"FAIL ({len(errors)} issue(s)):")
        for e in errors:
            print(f"  - {e}")
        return 1
    print(f"OK: {len(tickets)} ticket(s) validated cleanly.")
    return 0


def cmd_render(root: str) -> int:
    tickets, errors = load_tickets(root)
    if errors:
        for e in errors:
            print("ERR:", e, file=sys.stderr)
        return 1

    epics = defaultdict(list)
    epic_titles = {}
    for t in tickets:
        ep = t.get("epic") or "E0"
        epics[ep].append(t)
        if t.get("epic_title"):
            epic_titles[ep] = t["epic_title"]

    lines = [
        "# Epics & Backlog Board",
        "",
        "<!-- AUTO-GENERATED by scripts/backlog.py render — DO NOT HAND-EDIT STATUSES -->",
        "",
        "## Summary",
        "",
        "| Epic | Milestone | Progress | Status |",
        "| :--- | :--- | :--- | :--- |",
    ]
    for ep in sorted(epics):
        tlist = epics[ep]
        active = [t for t in tlist if t.get("status") != "Dropped"]
        done = sum(1 for t in active if t.get("status") == "Done")
        in_prog = any(t.get("status") == "In Progress" for t in active)
        blocked = any(t.get("status") == "Blocked" for t in active)
        ep_status = "Done" if active and done == len(active) else ("In Progress" if in_prog else ("Blocked" if blocked else "Todo"))
        ms = tlist[0].get("milestone") or "-"
        label = f"{ep} — {epic_titles[ep]}" if ep in epic_titles else ep
        lines.append(f"| **{label}** | `{ms}` | {done}/{len(active)} | {ep_status} |")

    for ep in sorted(epics):
        label = f"{ep} — {epic_titles[ep]}" if ep in epic_titles else ep
        lines += ["", f"## {label}", "", "| Ticket | Prio | Size | Status | Depends on | Issue |", "| :--- | :--- | :--- | :--- | :--- | :--- |"]
        for t in epics[ep]:
            rel = os.path.relpath(t["_path"], os.path.join(root, "docs", "backlog"))
            deps = ", ".join(t.get("depends_on") or []) or "—"
            iss = f"#{t['issue']}" if t.get("issue") else "—"
            lines.append(f"| [{t['_title']}](./{rel}) | `{t.get('priority','-')}` | `{t.get('size','-')}` | **{t.get('status','-')}** | {deps} | {iss} |")

    out_path = os.path.join(root, "docs", "backlog", "EPICS.md")
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    open(out_path, "w", encoding="utf-8").write("\n".join(lines) + "\n")
    print(f"Rendered {out_path} ({len(tickets)} tickets across {len(epics)} epics).")
    return 0


def cmd_next(root: str) -> int:
    tickets, errors = load_tickets(root)
    if errors:
        for e in errors:
            print("ERR:", e, file=sys.stderr)
        return 1
    by_id = {t["id"]: t for t in tickets if t.get("id")}
    for t in tickets:
        if t.get("status") == "In Progress":
            print(f"IN_PROGRESS: {t['id']} — {t['_title']} ({t['_path']})")
            return 0
    prio_rank = {"P0": 0, "P1": 1, "P2": 2}
    ready = []
    for t in tickets:
        if t.get("status") != "Todo":
            continue
        deps = t.get("depends_on") or []
        if all(by_id.get(d, {}).get("status") == "Done" for d in deps):
            ready.append(t)
    ready.sort(key=lambda t: (prio_rank.get(t.get("priority"), 9), t.get("id", "")))
    if not ready:
        print("NO_READY_TICKETS (all Done, Blocked, or waiting on dependencies).")
        return 0
    nxt = ready[0]
    print(f"NEXT: {nxt['id']} [{nxt.get('priority')}/{nxt.get('size')}] — {nxt['_title']}")
    print(f"FILE: {nxt['_path']}")
    return 0


if __name__ == "__main__":
    if len(sys.argv) < 2 or sys.argv[1] not in ("lint", "render", "next"):
        print("Usage: backlog.py <lint|render|next> [repo_root]")
        sys.exit(2)
    cmd = sys.argv[1]
    root = sys.argv[2] if len(sys.argv) > 2 else os.getcwd()
    sys.exit({"lint": cmd_lint, "render": cmd_render, "next": cmd_next}[cmd](root))
