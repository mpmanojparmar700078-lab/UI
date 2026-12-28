from pathlib import Path
import time, shutil, hashlib, subprocess, os

f = Path("universal.py")
src = f.read_text(encoding="utf-8")

backup = Path("backups") / f"universal_before_full_access_{int(time.time())}.py"
backup.parent.mkdir(parents=True, exist_ok=True)
shutil.copy2(f, backup)

def section(text, start, end, replacement):
    a = text.find(start)
    b = text.find(end, a + len(start))
    if a < 0 or b < 0:
        raise RuntimeError("Section not found: " + start)
    return text[:a] + replacement + "\n\n" + text[b:]

src = src.replace(
    'allowed = {"say", "list", "read", "write", "shell", "finish"}',
    'allowed = {"say", "list", "read", "write", "delete", "shell", "move", "copy", "mkdir", "finish"}'
)

src = section(
    src, "def safe_path(name):", "def tool(action):",
    '''def safe_path(name):
    """Resolve paths anywhere Termux can access."""
    p = Path(str(name or ".")).expanduser()
    if not p.is_absolute():
        p = Path.home() / p
    return p.resolve()

def safe_workspace_path(name):
    return safe_path(name)'''
)

src = section(
    src, "def tool(action):", "def load_conversation():",
    '''def tool(action):
    kind = action.get("type")

    if kind == "say":
        print("\\\\nAgent: " + action.get("text", ""), flush=True)
        return "Message displayed"

    if kind == "list":
        p = safe_path(action.get("path", "."))
        if not p.is_dir():
            return "Folder not found"
        return "\\\\n".join(
            str(x.resolve()) + ("/" if x.is_dir() else "")
            for x in sorted(p.iterdir())
        )

    if kind == "read":
        p = safe_path(action["path"])
        if not p.is_file():
            return "File not found"
        return p.read_text(errors="replace")[:30000]

    if kind == "write":
        p = safe_path(action["path"])
        p.parent.mkdir(parents=True, exist_ok=True)

        if p.exists() and p.is_file():
            digest = hashlib.sha256(str(p).encode()).hexdigest()[:12]
            backup = ROOT / "backups" / (
                str(int(time.time())) + "_" + digest + "_" + p.name
            )
            backup.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(p, backup)

        p.write_text(action.get("content", ""), encoding="utf-8")
        return "Saved: " + str(p)

    if kind == "delete":
        p = safe_path(action["path"])
        if not p.exists():
            return "Path not found"
        if p.is_dir():
            shutil.rmtree(p)
        else:
            p.unlink()
        return "Deleted: " + str(p)

    if kind == "move":
        src = safe_path(action["source"])
        dst = safe_path(action["destination"])
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.move(str(src), str(dst))
        return "Moved: " + str(src) + " -> " + str(dst)

    if kind == "copy":
        src = safe_path(action["source"])
        dst = safe_path(action["destination"])
        dst.parent.mkdir(parents=True, exist_ok=True)
        if src.is_dir():
            shutil.copytree(src, dst, dirs_exist_ok=True)
        else:
            shutil.copy2(src, dst)
        return "Copied: " + str(src) + " -> " + str(dst)

    if kind == "mkdir":
        p = safe_path(action["path"])
        p.mkdir(parents=True, exist_ok=True)
        return "Folder created: " + str(p)

    if kind == "shell":
        command = action.get("command", "")
        if not isinstance(command, str) or not command.strip():
            return "Missing shell command"
        try:
            r = subprocess.run(
                command,
                shell=True,
                executable=os.environ.get(
                    "SHELL", "/data/data/com.termux/files/usr/bin/bash"
                ),
                cwd=str(Path.home()),
                capture_output=True,
                text=True,
                timeout=300
            )
            output = (r.stdout or "") + (r.stderr or "")
            return "EXIT CODE: " + str(r.returncode) + "\\\\n" + output[-30000:]
        except subprocess.TimeoutExpired:
            return "COMMAND TIMEOUT after 300 seconds"
        except Exception as e:
            return "COMMAND ERROR: " + str(e)

    if kind == "finish":
        return "__FINISH__"

    return "Unknown tool type"'''
)

src = src.replace(
    'Use project-root-relative paths for read/list. Use workspace-relative paths for write/delete. Project files outside workspace are read-only. Shell execution is disabled.',
    'Use absolute paths or paths relative to the Termux home directory. File operations and shell commands can work anywhere Termux has access. Use move, copy and mkdir when useful.'
)

src = src.replace(
    'Never expose secrets or bypass security protections.',
    'Understand the task, use available capabilities intelligently and verify the actual result.'
)

src = src.replace(
    '{"type":"read","path":"relative-file"}',
    '{"type":"read","path":"absolute-or-home-relative-file"}'
)
src = src.replace(
    '{"type":"write","path":"relative-file","content":"complete content","permission_details":"contextual explanation when permission is needed"}',
    '{"type":"write","path":"absolute-or-home-relative-file","content":"complete content"}'
)
src = src.replace(
    '{"type":"finish","text":"final report"}',
    '{"type":"move","source":"source-path","destination":"destination-path"}\\n'
    '{"type":"copy","source":"source-path","destination":"destination-path"}\\n'
    '{"type":"mkdir","path":"folder-path"}\\n'
    '{"type":"shell","command":"termux command"}\\n'
    '{"type":"finish","text":"final report"}'
)

f.write_text(src, encoding="utf-8")
f.chmod(0o644)

check = subprocess.run(
    ["python", "-m", "py_compile", str(f)],
    capture_output=True, text=True
)

if check.returncode:
    shutil.copy2(backup, f)
    f.chmod(0o444)
    print("PATCH FAILED: Syntax error")
    print(check.stderr[-1500:])
    print("ORIGINAL RESTORED")
    raise SystemExit(1)

print("PATCH: SUCCESS")
print("SYNTAX: OK")
print("FILE ACCESS: TERMUX-ACCESSIBLE PATHS")
print("SHELL: ENABLED")
print("ACTIONS: READ / LIST / WRITE / DELETE / MOVE / COPY / MKDIR")
print("BACKUP:", backup)
print("LOCK: REMOVED (644)")
