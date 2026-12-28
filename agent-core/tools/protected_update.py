import sys, ast, os, shutil, hashlib, time
from pathlib import Path

ROOT = Path.home() / "UNIVERSAL_AI"
CORE = ROOT / "universal.py"
BASE = ROOT / "PROTECTED_CORE"
BACKUPS = ROOT / "backups" / "updates"

if len(sys.argv) != 2:
    raise SystemExit("Usage: agent-update /path/to/new_universal.py")

candidate = Path(sys.argv[1]).expanduser().resolve()
if not candidate.is_file() or candidate == CORE.resolve():
    raise SystemExit("ERROR: Invalid update file")

try:
    code = candidate.read_text()
    ast.parse(code)
except Exception as e:
    raise SystemExit(f"UPDATE REJECTED: {e}")

stamp = time.strftime("%Y%m%d_%H%M%S")
backup = BACKUPS / f"universal_{stamp}.py"
temp = ROOT / "universal.update.tmp"

BACKUPS.mkdir(parents=True, exist_ok=True)
shutil.copy2(CORE, backup)

try:
    temp.write_text(code)
    os.chmod(temp, 0o444)
    os.replace(temp, CORE)
    os.chmod(CORE, 0o444)

    import py_compile
    py_compile.compile(str(CORE), doraise=True)

    shutil.copy2(CORE, BASE / "universal.py")
    os.chmod(BASE / "universal.py", 0o444)

    digest = hashlib.sha256(CORE.read_bytes()).hexdigest()
    sums = BASE / "SHA256SUMS"
    os.chmod(sums, 0o644)
    sums.write_text(digest + "  universal.py\n")
    os.chmod(sums, 0o444)

    print("UPDATE: SUCCESS")
    print("BACKUP:", backup)
    print("CORE: LOCKED")
except Exception as e:
    shutil.copy2(backup, temp)
    os.chmod(temp, 0o444)
    os.replace(temp, CORE)
    os.chmod(CORE, 0o444)
    print("UPDATE FAILED; OLD VERSION RESTORED")
    raise SystemExit(str(e))
