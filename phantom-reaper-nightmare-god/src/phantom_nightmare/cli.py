from __future__ import annotations
import argparse, ast, json, os, platform, shutil, socket, ssl, sys
from pathlib import Path
from urllib.error import URLError
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parent
CATALOG = json.loads((ROOT / "catalog.json").read_text(encoding="utf-8"))

def doctor():
    print(f"PHANTOM REAPER NIGHTMARE GOD v0.2.0 | {platform.system()} {platform.release()} | Python {platform.python_version()}")
    for cmd in ("git","python","openssl","nmap","tcpdump","tshark","wireshark","testssl","nikto","whatweb","gobuster","sqlmap","msfconsole","burpsuite","zaproxy","lynis","chkrootkit","rkhunter","john","hashcat","r2","ghidra","semgrep","pip-audit"):
        print(f"{'FOUND' if shutil.which(cmd) else '—'}  {cmd}")
    print("No Android APK or device/emulator validation is implied by this host check.")

def catalog():
    for item in CATALOG:
        print(f"{item['name']:20} {item['category']:22} installed={'yes' if shutil.which(item['binary']) else 'no'}")
        print(f"  {item['purpose']}")
        print(f"  Kali/Parrot: {item['kali']} | BlackArch: {item['arch']}")

def inventory():
    print("HOST", socket.gethostname())
    print("PLATFORM", platform.platform())
    print("PYTHON", sys.executable)
    print("CPU", platform.machine(), "CORES", os.cpu_count())
    try:
        for name in sorted(os.listdir("/sys/class/net")):
            print("INTERFACE", name)
    except OSError:
        print("INTERFACES unavailable on this platform")

def url_check(url):
    req = Request(url, headers={"User-Agent":"Phantom-Nightmare/0.2 security-posture-check"}, method="GET")
    try:
        with urlopen(req, timeout=8, context=ssl.create_default_context()) as r:
            h = {k.lower():v for k,v in r.headers.items()}
            print("URL", r.geturl(), "STATUS", r.status)
            checks = {
                "strict-transport-security":"HSTS",
                "content-security-policy":"CSP",
                "x-content-type-options":"X-Content-Type-Options",
                "referrer-policy":"Referrer-Policy",
                "permissions-policy":"Permissions-Policy",
                "x-frame-options":"X-Frame-Options"
            }
            for key,label in checks.items():
                print(("PRESENT" if key in h else "MISSING"), label, h.get(key,""))
    except (URLError, OSError, ValueError) as e:
        print("CHECK FAILED:", e)
        return 2
    return 0

DANGEROUS = {"eval","exec"}
def code_audit(path):
    root = Path(path)
    files = [root] if root.is_file() else list(root.rglob("*.py"))
    count = 0
    for file in files:
        if file.suffix != ".py": continue
        try: tree = ast.parse(file.read_text(encoding="utf-8"))
        except (OSError, UnicodeError, SyntaxError) as e:
            print("SKIP", file, e); continue
        for node in ast.walk(tree):
            msg = None
            if isinstance(node, ast.Call):
                name = node.func.id if isinstance(node.func, ast.Name) else (node.func.attr if isinstance(node.func, ast.Attribute) else "")
                if name in DANGEROUS: msg = f"dynamic code execution call: {name}"
                if name == "system" and isinstance(node.func, ast.Attribute) and node.func.attr == "system":
                    msg = "os.system call; review shell-injection risk"
                if name == "Popen" and any(k.arg == "shell" and isinstance(k.value, ast.Constant) and k.value.value is True for k in node.keywords):
                    msg = "subprocess shell=True; review command-injection risk"
                if name == "load" and isinstance(node.func, ast.Attribute) and node.func.attr == "load" and "pickle" in ast.unparse(node.func):
                    msg = "pickle.load can execute attacker-controlled code"
            if msg:
                count += 1; print(f"{file}:{getattr(node,'lineno',0)}: REVIEW: {msg}")
    print(f"Review findings: {count}. Heuristic only; not a complete SAST or proof of exploitability.")
    return 1 if count else 0

def forge_headers(output):
    source = '''#!/usr/bin/env python3
"""Harmless HTTP security-header validation for a host you own or are authorized to assess."""
import sys
from urllib.request import Request, urlopen
from urllib.error import URLError
REQUIRED = ("strict-transport-security", "content-security-policy",
            "x-content-type-options", "referrer-policy")
def main():
    if len(sys.argv) != 2 or not sys.argv[1].startswith(("https://", "http://")):
        raise SystemExit("usage: headers_check.py https://your-lab-host")
    req = Request(sys.argv[1], headers={"User-Agent":"Phantom-Lab-Header-Check"}, method="GET")
    try:
        with urlopen(req, timeout=6) as response:
            headers = {k.lower():v for k,v in response.headers.items()}
            print("HTTP", response.status)
            for key in REQUIRED:
                print(("OK" if key in headers else "MISSING"), key, headers.get(key, ""))
    except (URLError, OSError) as exc:
        raise SystemExit(f"request failed: {exc}")
if __name__ == "__main__": main()
'''
    p = Path(output); p.parent.mkdir(parents=True, exist_ok=True); p.write_text(source, encoding="utf-8")
    print("Generated harmless validation script:", p)

def main():
    p = argparse.ArgumentParser(prog="phantom", description="Phantom Reaper Nightmare God defensive security suite")
    sub = p.add_subparsers(dest="cmd", required=True)
    sub.add_parser("doctor"); sub.add_parser("catalog"); sub.add_parser("inventory")
    u = sub.add_parser("url-check"); u.add_argument("url")
    a = sub.add_parser("code-audit"); a.add_argument("path")
    f = sub.add_parser("forge"); f.add_argument("template", choices=["headers-check"]); f.add_argument("--output", default="headers_check.py")
    args = p.parse_args()
    if args.cmd == "doctor": doctor(); return 0
    if args.cmd == "catalog": catalog(); return 0
    if args.cmd == "inventory": inventory(); return 0
    if args.cmd == "url-check":
        if not args.url.startswith(("https://","http://")): p.error("URL must start with http:// or https://")
        return url_check(args.url)
    if args.cmd == "code-audit": return code_audit(args.path)
    if args.cmd == "forge": forge_headers(args.output); return 0
    return 2

if __name__ == "__main__":
    raise SystemExit(main())
