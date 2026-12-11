#!/usr/bin/env python3
"""Pre-fetch Gradle/Maven artifacts over HTTPS into a local file repo.

VM-only workaround: JVM TCP is blocked by the other_tcp policy, while
python/curl HTTPS through the egress proxy works. Downloads .pom/.module
+ main artifact for each coordinate from Google Maven / Maven Central /
Gradle Plugin Portal (in that order), recursively following .module
dependencies, POM dependencies/parent/dependencyManagement where the
version is literal. Existing files are skipped. Usage:
  fetch_deps.py group:name:version [more...]
  fetch_deps.py --from-gradle-log build.log   # fetch "Could not find" coords
"""
import concurrent.futures as cf, json, os, re, sys, urllib.request, urllib.error
import xml.etree.ElementTree as ET

REPO = os.path.expanduser("~/workspace/superteam/android-toolchain/maven-local")
BASES = ["https://dl.google.com/dl/android/maven2",
         "https://repo1.maven.org/maven2",
         "https://plugins.gradle.org/m2"]
seen = set()

def get(url):
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "fetch_deps/1"})
        with urllib.request.urlopen(req, timeout=60) as r:
            return r.read()
    except Exception:
        return None

def path_for(g, n, v):
    return os.path.join(REPO, g.replace(".", "/"), n, v)

def fetch(coord):
    """Returns list of newly discovered coordinates."""
    parts = coord.split(":")
    if len(parts) < 3 or not parts[2] or "$" in coord or "[" in coord or "(" in coord:
        return []
    g, n, v = parts[0], parts[1], parts[2]
    if (g, n, v) in seen:
        return []
    seen.add((g, n, v))
    d = path_for(g, n, v)
    rel = f"{g.replace('.', '/')}/{n}/{v}/{n}-{v}"
    os.makedirs(d, exist_ok=True)
    found_base, pom, module = None, None, None
    for b in BASES:
        pom_file = os.path.join(d, f"{n}-{v}.pom")
        if os.path.exists(pom_file):
            pom = open(pom_file, "rb").read(); found_base = b; break
        pom = get(f"{b}/{rel}.pom")
        if pom:
            open(pom_file, "wb").write(pom); found_base = b; break
    if not found_base:
        print("NOTFOUND", coord, flush=True); return []
    # .module (Gradle metadata) - try all bases, google/central both host some
    mf = os.path.join(d, f"{n}-{v}.module")
    if os.path.exists(mf):
        module = open(mf, "rb").read()
    else:
        for b in ([found_base] + [x for x in BASES if x != found_base]):
            module = get(f"{b}/{rel}.module")
            if module:
                open(mf, "wb").write(module); break
    deps, artifacts = [], set()
    if module:
        try:
            m = json.loads(module)
            for var in m.get("variants", []):
                for dep in var.get("dependencies", []):
                    ver = (dep.get("version") or {}).get("requires") or (dep.get("version") or {}).get("strictly")
                    if ver: deps.append(f"{dep['group']}:{dep['module']}:{ver}")
                for c in var.get("dependencyConstraints", []):
                    ver = (c.get("version") or {}).get("requires")
                    if ver: deps.append(f"{c['group']}:{c['module']}:{ver}")
                for f in var.get("files", []):
                    artifacts.add(f.get("url") or f["name"])
        except Exception as e:
            print("module-parse-err", coord, e, flush=True)
    packaging = "jar"
    if pom:
        try:
            root = ET.fromstring(pom)
            ns = {"m": root.tag.split("}")[0].strip("{")} if "}" in root.tag else {}
            def find(el, tag):
                return el.find(f"m:{tag}", ns) if ns else el.find(tag)
            def findall(el, tag):
                return el.findall(f"m:{tag}", ns) if ns else el.findall(tag)
            def text(el, tag):
                e = find(el, tag); return e.text.strip() if e is not None and e.text else None
            packaging = text(root, "packaging") or "jar"
            props = {}
            pe = find(root, "properties")
            if pe is not None:
                for c in pe: props[c.tag.split("}")[-1]] = (c.text or "").strip()
            props.update({"project.version": v, "project.groupId": g, "pom.version": v})
            def resolve(s):
                if not s: return s
                return re.sub(r"\$\{([^}]+)\}", lambda m: props.get(m.group(1), m.group(0)), s)
            parent = find(root, "parent")
            if parent is not None:
                deps.append(f"{text(parent,'groupId')}:{text(parent,'artifactId')}:{resolve(text(parent,'version'))}")
            for section in ("dependencies",):
                se = find(root, section)
                if se is not None:
                    for dep in findall(se, "dependency"):
                        ver = resolve(text(dep, "version"))
                        if ver: deps.append(f"{resolve(text(dep,'groupId'))}:{text(dep,'artifactId')}:{ver}")
            dm = find(root, "dependencyManagement")
            if dm is not None:
                se = find(dm, "dependencies")
                if se is not None:
                    for dep in findall(se, "dependency"):
                        ver = resolve(text(dep, "version"))
                        # only follow BOM imports here; managed deps fetched when used
                        if ver and text(dep, "scope") == "import":
                            deps.append(f"{resolve(text(dep,'groupId'))}:{text(dep,'artifactId')}:{ver}")
        except Exception as e:
            print("pom-parse-err", coord, e, flush=True)
    if packaging not in ("pom",) and not artifacts:
        artifacts.add(f"{n}-{v}.{packaging if packaging in ('jar','aar') else 'jar'}")
    for a in [x for x in artifacts if "sources" not in x and "javadoc" not in x]:
        dest = os.path.join(d, a)
        if os.path.exists(dest) and os.path.getsize(dest) > 0:
            continue
        data = None
        for b in ([found_base] + [x for x in BASES if x != found_base]):
            data = get(f"{b}/{g.replace('.', '/')}/{n}/{v}/{a}")
            if data: break
        if data:
            os.makedirs(os.path.dirname(dest), exist_ok=True); open(dest, "wb").write(data)
        else: print("ARTIFACT-NOTFOUND", coord, a, flush=True)
    return [x for x in deps if x and "$" not in x and "None" not in x]

def run(coords, recurse=True):
    queue = list(dict.fromkeys(coords))
    total = 0
    while queue:
        nxt = []
        with cf.ThreadPoolExecutor(max_workers=8) as ex:
            for deps in ex.map(fetch, queue):
                nxt += deps
        total += len(queue)
        queue = [c for c in dict.fromkeys(nxt if recurse else [])
                 if tuple(c.split(":")[:3]) not in seen and len(c.split(":")) >= 3]
        print(f"round done, fetched_so_far={total} next={len(queue)}", flush=True)
    print("DONE", total)

if __name__ == "__main__":
    if sys.argv[1:2] == ["--from-gradle-log"]:
        log = open(sys.argv[2], errors="ignore").read()
        coords = set(re.findall(r"Could not find ([A-Za-z0-9_.\-]+:[A-Za-z0-9_.\-]+:[A-Za-z0-9_.\-+]+)", log))
        coords |= set(re.findall(r"No cached version of ([A-Za-z0-9_.\-]+:[A-Za-z0-9_.\-]+:[A-Za-z0-9_.\-+]+)", log))
        coords |= set(re.findall(r"Could not resolve ([A-Za-z0-9_.\-]+:[A-Za-z0-9_.\-]+:[A-Za-z0-9_.\-+]+)", log))
        coords |= set(re.findall(r"\(([A-Za-z0-9_.\-]+:[A-Za-z0-9_.\-]+:[A-Za-z0-9_.\-+]+)\)", log))
        coords = {c.rstrip(".") for c in coords}
        print("coords from log:", len(coords), sorted(coords)[:5])
        run(sorted(coords), recurse=False)
    elif sys.argv[1:2] == ["--no-recurse"]:
        run(sys.argv[2:], recurse=False)
    else:
        run(sys.argv[1:])
