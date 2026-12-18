"""Dependency advisory lookup using the public OSV API.

Only package names and versions are submitted; never upload source code or lockfiles.
"""
from __future__ import annotations
import json
from pathlib import Path
from urllib.request import Request, urlopen
from urllib.error import URLError

def parse_requirements(path):
    items=[]
    for raw in Path(path).read_text(encoding="utf-8").splitlines():
        line=raw.strip()
        if not line or line.startswith("#") or line.startswith(("-","--")):
            continue
        # Deliberately support simple pinned requirements only; avoid guessing markers/extras.
        for op in ("==",):
            if op in line:
                name,version=line.split(op,1)
                name=name.strip().split("[",1)[0]
                version=version.split(";",1)[0].strip()
                if name and version:
                    items.append((name,version))
                break
    return items

def query_osv(name, version, ecosystem="PyPI", timeout=10):
    body=json.dumps({"package":{"name":name,"ecosystem":ecosystem},"version":version}).encode()
    req=Request("https://api.osv.dev/v1/query",data=body,headers={"Content-Type":"application/json","User-Agent":"Phantom-Nightmare/0.2"},method="POST")
    with urlopen(req,timeout=timeout) as response:
        data=json.loads(response.read().decode("utf-8"))
    rows=[]
    for vuln in data.get("vulns",[]):
        rows.append({
            "package":name,"version":version,"id":vuln.get("id","UNKNOWN"),
            "summary":vuln.get("summary","No summary supplied"),
            "modified":vuln.get("modified"),"details":vuln.get("details",""),
            "references":[r.get("url") for r in vuln.get("references",[]) if r.get("url")]
        })
    return rows

def audit_requirements(path, output=None):
    findings=[]
    errors=[]
    for name,version in parse_requirements(path):
        try:
            findings.extend(query_osv(name,version))
        except (URLError,TimeoutError,OSError,ValueError) as exc:
            errors.append({"package":name,"version":version,"error":str(exc)})
    result={"source":str(path),"provider":"OSV.dev","findings":findings,"errors":errors,
            "note":"Advisory lookup is best-effort. No result does not prove a package is secure."}
    rendered=json.dumps(result,indent=2)
    if output:
        Path(output).write_text(rendered+"\n",encoding="utf-8")
    print(rendered)
    return 2 if errors else (1 if findings else 0)
