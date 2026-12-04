#!/usr/bin/env python3
"""Idempotent one-way sync from docs/backlog/tickets/*.md to GitHub Issues (--dry-run default)."""
import argparse
import json
import os
import re
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from backlog import load_tickets


def gh_json(args):
    p = subprocess.run(["gh"] + args, capture_output=True, text=True, check=True)
    return json.loads(p.stdout)


def main():
    ap = argparse.ArgumentParser(description="Sync backlog tickets to GitHub Issues (idempotent).")
    ap.add_argument("root", nargs="?", default=os.getcwd())
    ap.add_argument("--apply", action="store_true", help="Actually create issues (default is --dry-run).")
    args = ap.parse_args()

    tickets, errors = load_tickets(args.root)
    if errors:
        print("Fix backlog errors first:", errors, file=sys.stderr)
        sys.exit(1)

    existing = {}
    if args.apply:
        for iss in gh_json(["issue", "list", "--state", "all", "--limit", "500", "--json", "number,title"]):
            m = re.match(r"^\[([A-Z]\d+-\d+)\]", iss["title"])
            if m:
                existing[m.group(1)] = iss["number"]

    for t in tickets:
        tid = t["id"]
        if t.get("status") == "Dropped":
            continue
        title = f"[{tid}] {t['_title'].split('—', 1)[-1].strip()}"
        if tid in existing or t.get("issue"):
            print(f"SKIP {tid}: already linked to issue #{existing.get(tid) or t.get('issue')}")
            continue
        labels = [t.get("priority", "P1"), f"epic:{t.get('epic', 'E0')}"]
        if t.get("priority") == "P2" and not (t.get("depends_on") or []):
            labels.append("good first issue")
        if not args.apply:
            print(f"[DRY-RUN] WOULD CREATE: {title} (labels={labels}, milestone={t.get('milestone')})")
        else:
            cmd = ["gh", "issue", "create", "--title", title, "--body", t["_body"]]
            for lb in labels:
                cmd += ["--label", lb]
            out = subprocess.run(cmd, capture_output=True, text=True, check=True).stdout.strip()
            num_m = re.search(r"/issues/(\d+)$", out)
            if num_m:
                num = num_m.group(1)
                raw = open(t["_path"], "r", encoding="utf-8").read()
                raw = re.sub(r"^issue:\s*.*$", f"issue: {num}", raw, count=1, flags=re.M)
                open(t["_path"], "w", encoding="utf-8").write(raw)
                print(f"CREATED #{num}: {title}")


if __name__ == "__main__":
    main()
