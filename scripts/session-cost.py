#!/usr/bin/env python3
"""What a piece of work cost in Claude Code: weighted tokens, model calls, compactions, elapsed time.

    scripts/session-cost.py ~/.claude/projects/<project> <session-id>...

Reads <session-id>.jsonl and <session-id>/subagents/*.jsonl and prints one row per transcript and a total.
Prints figures only: transcripts are private.
"""
import argparse
import json
from collections import Counter
from datetime import datetime
from pathlib import Path

PARTS = ("input", "read", "write", "output")


def weigh(usage):
    """Weighted tokens, in units of one uncached input token."""
    cache = usage.get("cache_creation") or {}
    return Counter(
        input=usage.get("input_tokens") or 0,
        read=0.1 * (usage.get("cache_read_input_tokens") or 0),
        write=1.25 * (cache.get("ephemeral_5m_input_tokens") or 0) + 2 * (cache.get("ephemeral_1h_input_tokens") or 0),
        output=5 * (usage.get("output_tokens") or 0),
    )


def context_size(usage):
    return sum(usage.get(k) or 0 for k in ("input_tokens", "cache_read_input_tokens", "cache_creation_input_tokens"))


def instant(text):
    """An ISO 8601 time; without an offset it is local time."""
    return datetime.fromisoformat(text).astimezone()


def measure(path, since, until, counted):
    """One transcript. `counted` holds the message ids of earlier transcripts: a resumed session can repeat them."""
    calls, compactions, times = {}, 0, []
    with open(path, encoding="utf-8") as lines:
        for line in lines:
            entry = json.loads(line)
            if not entry.get("timestamp"):
                continue
            time = instant(entry["timestamp"])
            if (since and time < since) or (until and time >= until):
                continue
            times.append(time)
            if entry.get("subtype") == "compact_boundary":
                compactions += 1
            message = entry.get("message") or {}
            # "<synthetic>" marks a message Claude Code wrote itself, without a model call.
            if entry.get("type") == "assistant" and message.get("usage") and message.get("model") != "<synthetic>":
                if message["id"] not in counted:
                    calls[message["id"]] = (message["usage"], message["model"])  # one message, several lines: the last wins
    counted.update(calls)
    tokens = Counter()
    for usage, _ in calls.values():
        tokens.update(weigh(usage))
    return {
        "tokens": tokens,
        "calls": len(calls),
        "compactions": compactions,
        "first": context_size(next(iter(calls.values()))[0]) if calls else 0,
        "seconds": (max(times) - min(times)).total_seconds() if times else 0,
        "models": Counter(model for _, model in calls.values()),
    }


def row(name, m):
    total = sum(m["tokens"].values())
    shares = " | ".join(f"{m['tokens'][p] / total:.0%}" if total else "-" for p in PARTS)
    first = f"{m['first'] / 1000:.0f} k" if m["first"] else "-"
    hours, minutes = divmod(round(m["seconds"] / 60), 60)
    models = ", ".join(f"{model} ({n})" for model, n in m["models"].most_common())
    return (f"| {name} | {total / 1e6:.2f} M | {shares} | {m['calls']} | {m['compactions']} "
            f"| {first} | {hours}:{minutes:02} | {models} |")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("project", type=Path, help="the project's folder in ~/.claude/projects")
    parser.add_argument("session", nargs="+", help="session id; several are added up")
    parser.add_argument("--since", type=instant, help="count only from this time on (ISO 8601, local without an offset)")
    parser.add_argument("--until", type=instant, help="count only before this time")
    args = parser.parse_args()

    rows, counted = [], set()
    for number, session in enumerate(dict.fromkeys(args.session), 1):
        transcript = args.project / f"{session}.jsonl"
        if not transcript.is_file():
            parser.error(f"no transcript {transcript}")
        rows.append((f"session {number}", measure(transcript, args.since, args.until, counted)))
        for n, path in enumerate(sorted((args.project / session / "subagents").glob("*.jsonl")), 1):
            rows.append((f"session {number}, subagent {n}", measure(path, args.since, args.until, counted)))

    total = {
        "tokens": sum((m["tokens"] for _, m in rows), Counter()),
        "calls": sum(m["calls"] for _, m in rows),
        "compactions": sum(m["compactions"] for _, m in rows),
        "first": 0,
        # Subagents run while their session does.
        "seconds": sum(m["seconds"] for name, m in rows if "subagent" not in name),
        "models": sum((m["models"] for _, m in rows), Counter()),
    }
    print("| Transcript | Weighted tokens | Uncached input | Cache read | Cache write | Output "
          "| Model calls | Compactions | First context | Elapsed (h:mm) | Models |")
    print("|---|---|---|---|---|---|---|---|---|---|---|")
    for name, m in rows:
        print(row(name, m))
    print(row("**Total**", total))


if __name__ == "__main__":
    main()
