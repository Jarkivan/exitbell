#!/usr/bin/env python3
"""Ensure every file referenced by a local .module (by url) exists."""
import concurrent.futures as cf, json, os, pathlib, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from fetch_deps import get, BASES, REPO

jobs = []
for mf in pathlib.Path(REPO).rglob("*.module"):
    try: m = json.load(open(mf))
    except Exception: continue
    rel_dir = mf.parent.relative_to(REPO).as_posix()
    for v in m.get("variants", []):
        for f in v.get("files", []) or []:
            url = f.get("url") or f["name"]
            if "sources" in url or "javadoc" in url: continue
            dest = (mf.parent / url)
            if not dest.exists() or dest.stat().st_size == 0:
                jobs.append((rel_dir, url, dest))
jobs = list({(a, b): (a, b, c) for a, b, c in jobs}.values())
print("missing files:", len(jobs))

def one(job):
    rel, url, dest = job
    for b in BASES:
        data = get(f"{b}/{rel}/{url}")
        if data:
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_bytes(data); return url
    return "NOTFOUND " + rel + "/" + url

with cf.ThreadPoolExecutor(max_workers=8) as ex:
    res = list(ex.map(one, jobs))
print("fetched", sum(1 for r in res if not r.startswith("NOTFOUND")))
print("\n".join(r for r in res if r.startswith("NOTFOUND"))[:2000])
