"""Compare two unmodified SpendDiary JSON exports locally. No file writes or network."""
from collections import Counter
from datetime import date
import json
from pathlib import Path
import re
import sys


def check(condition):
    if not condition:
        raise ValueError("Unexpected backup content")


def unique(pairs):
    result = {}
    for key, value in pairs:
        check(key not in result)
        result[key] = value
    return result


def read(path):
    with path.open("rb") as handle:
        data = handle.read(100 * 1024 * 1024 + 1)
    check(len(data) <= 100 * 1024 * 1024)
    doc = json.loads(data.decode("utf-8-sig"), object_pairs_hook=unique)
    check(type(doc) is dict and doc.keys() == {"app", "version", "entries"})
    check(doc["app"] == "SpendDiary" and type(doc["version"]) is int and doc["version"] == 1)
    check(type(doc["entries"]) is list)
    rows = {}
    groups = Counter()
    for r in doc["entries"]:
        check(type(r) is dict and r.keys() == {
            "id", "date", "category", "type", "payment", "paise", "note", "created", "updated"})
        check(all(type(r[k]) is str for k in ("id", "date", "category", "type", "payment", "note")))
        check(all(type(r[k]) is int for k in ("paise", "created", "updated")))
        check(re.fullmatch(r"[A-Za-z0-9_-]{1,80}", r["id"]) and r["id"] not in rows)
        check(date.fromisoformat(r["date"]).isoformat() == r["date"])
        check(0 < r["paise"] <= 99999999999 and 0 < r["created"] <= r["updated"] <= 9007199254740991)
        check(r["category"] in ("Food", "Travel", "Shopping", "Bills", "Recharge", "Health", "Education", "Other"))
        check(r["payment"] in ("Saving", "Credit Card", "Cash"))
        check(len(r["type"].encode("utf-16-le")) <= 120 and len(r["note"].encode("utf-16-le")) <= 1000)
        rows[r["id"]] = r
        for group in ("all", r["date"][:7], r["category"], r["payment"]):
            groups[group] += r["paise"]
    return rows, groups


def compare(before, after):
    if before.samefile(after):
        raise ValueError("Choose two different files")
    left, old = read(before)
    right, new = read(after)
    if not left or not right:
        print("Empty backup. Confirm the original diary independently.")
        return 2
    if left != right or old != new:
        print("DIFFERENCE. Keep both backups and the installed app intact.")
        print("Missing", len(left.keys() - right.keys()), "Added", len(right.keys() - left.keys()),
              "Changed", sum(left[key] != right[key] for key in left.keys() & right.keys()))
        return 1
    print("MATCH.", len(left), "records. All fields, IDs and grouped paise totals agree.")
    return 0


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit("Usage: python compare_backups.py before.json after.json")
    try:
        sys.exit(compare(Path(sys.argv[1]), Path(sys.argv[2])))
    except (ValueError, OSError, TypeError, MemoryError, RecursionError):
        sys.exit("Cannot verify these backups. Keep both files and the original installation intact.")
