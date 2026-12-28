import sys, time, shutil, subprocess
from pathlib import Path

ROOT = Path.home() / "UNIVERSAL_AI"
p = ROOT / "universal.py"
mode = p.stat().st_mode & 0o777
backup = ROOT / "backups" / f"universal_final_patch_{int(time.time())}.py"
changed = False

try:
    backup.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(p, backup)
    s = p.read_text(encoding="utf-8")

    if not any("threading" in line and line.startswith("import ")
               for line in s.splitlines()):
        raise RuntimeError("threading import not found")

    old_sync = '''def sync():
    try:
        r=subprocess.run(
            ["rclone","copy",str(ROOT),"gdrive:UNIVERSAL_AI",
             "--quiet"],
            capture_output=True,text=True,timeout=120
        )
        if r.returncode:
            log_event("DRIVE SYNC ERROR: " + r.stderr[-250:])
        else:
            log_event("DRIVE SYNC: OK")
    except Exception as e:
        log_event("DRIVE SYNC: " + type(e).__name__)
'''

    new_sync = '''_sync_lock = threading.Lock()
_sync_thread = None
_sync_dirty = False

def _sync_worker():
    global _sync_thread, _sync_dirty
    while True:
        with _sync_lock:
            if not _sync_dirty:
                _sync_thread = None
                return
            _sync_dirty = False
        try:
            r = subprocess.run(
                ["rclone", "copy", str(ROOT), "gdrive:UNIVERSAL_AI",
                 "--quiet", "--fast-list"],
                capture_output=True, text=True, timeout=300
            )
            if r.returncode:
                log_event("DRIVE SYNC ERROR: " + r.stderr[-500:])
            else:
                log_event("DRIVE SYNC: OK")
        except Exception as e:
            log_event("DRIVE SYNC ERROR: " + str(e))

def sync(wait=False):
    global _sync_thread, _sync_dirty
    with _sync_lock:
        _sync_dirty = True
        if _sync_thread is None or not _sync_thread.is_alive():
            _sync_thread = threading.Thread(target=_sync_worker, daemon=True)
            _sync_thread.start()
    if wait:
        while True:
            with _sync_lock:
                worker = _sync_thread
            if worker is None:
                break
            worker.join()
'''

    old_path = '''def safe_path(name):
    base = (ROOT / "workspace").resolve()
    raw = Path(str(name or "."))
    if raw.is_absolute():
        raise ValueError("Absolute paths are not allowed")
    p = (base / raw).resolve()
    if p != base and base not in p.parents:
        raise ValueError("Path outside workspace rejected")
    return p
'''

    new_path = '''def safe_path(name):
    """Project-wide read/list access."""
    base = ROOT.resolve()
    raw = Path(str(name or "."))
    if raw.is_absolute():
        raise ValueError("Absolute paths are not allowed")
    p = (base / raw).resolve()
    if p != base and base not in p.parents:
        raise ValueError("Path outside project rejected")
    return p

def safe_workspace_path(name):
    """Write/delete access restricted to workspace."""
    base = (ROOT / "workspace").resolve()
    raw = Path(str(name or "."))
    if raw.is_absolute():
        raise ValueError("Absolute paths are not allowed")
    p = (base / raw).resolve()
    if p != base and base not in p.parents:
        raise ValueError("Write blocked: outside workspace")
    return p
'''

    if old_sync not in s:
        raise RuntimeError("Sync function mismatch")
    if old_path not in s:
        raise RuntimeError("Path function mismatch")

    s = s.replace(old_sync, new_sync, 1)
    s = s.replace(old_path, new_path, 1)

    old_list = 'str(x.relative_to(ROOT / "workspace"))'
    if old_list not in s:
        raise RuntimeError("List output path mismatch")
    s = s.replace(old_list, 'str(x.relative_to(ROOT.resolve()))', 1)

    a = s.index('    if kind == "write":')
    b = s.index('    if kind == "delete":', a)
    part = s[a:b]
    if 'p = safe_path(action["path"])' not in part:
        raise RuntimeError("Write path mismatch")
    s = s[:a] + part.replace(
        'p = safe_path(action["path"])',
        'p = safe_workspace_path(action["path"])', 1
    ) + s[b:]

    a = s.index('    if kind == "delete":')
    b = s.index('    if kind == "shell":', a)
    part = s[a:b]
    if 'p = safe_path(action.get("path", ""))' not in part:
        raise RuntimeError("Delete path mismatch")
    s = s[:a] + part.replace(
        'p = safe_path(action.get("path", ""))',
        'p = safe_workspace_path(action.get("path", ""))', 1
    ) + s[b:]

    a = s.index('    if kind == "shell":')
    b = s.index('    if kind == "finish":', a)
    s = s[:a] + '''    if kind == "shell":
        return "BLOCKED: Shell execution is disabled."

''' + s[b:]

    old_prompt = "Use workspace-relative paths. Adapt your method to the user's goal; do not force a fixed workflow."
    new_prompt = "Use project-root-relative paths for read/list. Use workspace-relative paths for write/delete. Project files outside workspace are read-only. Shell execution is disabled. Adapt your method to the user's goal; do not force a fixed workflow."
    if old_prompt not in s:
        raise RuntimeError("Prompt instruction mismatch")
    s = s.replace(old_prompt, new_prompt, 1)

    shell_schema = '{"type":"shell","command":"command","permission_details":"contextual explanation when permission is needed"}\n'
    s = s.replace(shell_schema, "", 1)

    old_save = 'with_loading("सेव कर रहा है...", sync)'
    if s.count(old_save) != 2:
        raise RuntimeError("Save call count mismatch")
    s = s.replace(old_save, "sync()", 1)
    s = s.replace(old_save, "sync(wait=True)", 1)

    p.chmod(0o600)
    changed = True
    p.write_text(s, encoding="utf-8")

    subprocess.run(
        [sys.executable, "-m", "py_compile", str(p)],
        check=True, capture_output=True, text=True
    )

    p.chmod(mode)
    changed = False

    print("PATCH: OK")
    print("SYNTAX: OK")
    print("READ/LIST: PROJECT-WIDE")
    print("WRITE/DELETE: WORKSPACE ONLY")
    print("SHELL: BLOCKED")
    print("SYNC: BACKGROUND + FINAL WAIT")
    print("LOCK RESTORED:", oct(mode))
    print("BACKUP:", backup.name)

except Exception as e:
    if changed:
        try:
            p.chmod(0o600)
            shutil.copy2(backup, p)
        except Exception as restore_error:
            print("RESTORE ERROR:", str(restore_error))
    p.chmod(mode)
    print("PATCH FAILED:", type(e).__name__, str(e))
    print("LOCK:", oct(mode))
    sys.exit(1)
