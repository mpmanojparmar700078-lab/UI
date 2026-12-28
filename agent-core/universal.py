import os,sys,json,time,re,shutil,subprocess,threading,hashlib
from pathlib import Path
from urllib.request import Request,urlopen
from urllib.error import HTTPError,URLError

ROOT=Path.home()/"UNIVERSAL_AI"
KEYFILE=Path.home()/".config/gemini-bridge/api_keys.json"
STATE=ROOT/"state/api_balance.json"
MODEL="gemini-3.5-flash-lite"
URL=f"https://generativelanguage.googleapis.com/v1beta/models/{MODEL}:generateContent"
MAX_STEPS=100
TIMEOUT=180


LOG_PATH = ROOT / "logs" / "chat_runtime.log"

def log_event(message):
    try:
        LOG_PATH.parent.mkdir(parents=True, exist_ok=True)
        with LOG_PATH.open("a", encoding="utf-8") as f:
            f.write(time.strftime("[%Y-%m-%d %H:%M:%S] ") +
                    str(message) + "\n")
    except Exception:
        pass

def with_loading(label, function, *args):
    stop = threading.Event()
    frames = ["|", "/", "-", "\\"]

    def animate():
        i = 0
        while not stop.is_set():
            sys.stdout.write("\r" + frames[i % 4] + " " + label + "   ")
            sys.stdout.flush()
            i += 1
            stop.wait(0.12)

    worker = threading.Thread(target=animate, daemon=True)
    worker.start()
    try:
        return function(*args)
    finally:
        stop.set()
        worker.join(timeout=1)
        sys.stdout.write("\r" + " " * (len(label) + 12) + "\r")
        sys.stdout.flush()


def load_state():
    if STATE.exists():
        try:
            s=json.loads(STATE.read_text())
            if len(s.get("successful_requests",[]))==4:
                return s
        except Exception:
            pass
    return {"threshold":100,"active_key":1,
            "successful_requests":[0]*4,
            "failed_requests":[0]*4}

def save_state(s):
    STATE.parent.mkdir(parents=True,exist_ok=True)
    STATE.write_text(json.dumps(s,indent=2))

_sync_lock = threading.Lock()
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

def get_keys():
    d=json.loads(KEYFILE.read_text())
    if not isinstance(d,list) or len(d)!=4:
        raise RuntimeError("Four-key configuration required")
    if not all(isinstance(k,str) and k.strip() for k in d):
        raise RuntimeError("Invalid key configuration")
    return [k.strip() for k in d]

def ask(prompt):
    keys=get_keys()
    s=load_state()
    counts=s["successful_requests"]
    active=max(0,min(3,int(s.get("active_key",1))-1))
    low=min(counts)
    if counts[active]-low>100:
        active=counts.index(low)
    order=[active]+[i for i in sorted(range(4),key=lambda x:counts[x]) if i!=active]
    last=None
    for idx in order:
        body={"contents":[{"parts":[{"text":prompt}]}],
              "generationConfig":{"temperature":0.2,"maxOutputTokens":8192,"responseMimeType":"application/json"}}
        req=Request(URL,data=json.dumps(body).encode(),
                    headers={"Content-Type":"application/json",
                             "x-goog-api-key":keys[idx]})
        try:
            with urlopen(req,timeout=TIMEOUT) as r:
                data=json.loads(r.read())
            reply=data["candidates"][0]["content"]["parts"][0]["text"]
            counts[idx]+=1
            s["active_key"]=idx+1
            s["last_success"]=time.strftime("%Y-%m-%d %H:%M:%S")
            save_state(s)
            return reply
        except HTTPError as e:
            s["failed_requests"][idx]+=1
            last=f"HTTP {e.code}"
        except Exception as e:
            s["failed_requests"][idx]+=1
            last=type(e).__name__
        save_state(s)
        log_event("API key " + str(idx+1) + " unavailable: " + str(last))
    raise RuntimeError("All four API keys failed: "+str(last))

def extract(s):
    decoder = json.JSONDecoder()
    allowed = {"say", "list", "read", "write", "delete", "shell", "move", "copy", "mkdir", "finish"}

    if not isinstance(s, str):
        raise ValueError("Gemini response is not text")

    text = re.sub(r"```(?:json)?|```", "", s.strip(), flags=re.I)

    for pos, char in enumerate(text):
        if char != "{":
            continue
        try:
            obj, end = decoder.raw_decode(text[pos:])
            if isinstance(obj, dict) and obj.get("type") in allowed:
                return obj
        except json.JSONDecodeError:
            continue

    raise ValueError("No valid JSON action found in Gemini response")


def safe_path(name):
    """Resolve paths anywhere Termux can access."""
    p = Path(str(name or ".")).expanduser()
    if not p.is_absolute():
        p = Path.home() / p
    return p.resolve()

def safe_workspace_path(name):
    return safe_path(name)

def tool(action):
    kind = action.get("type")

    if kind == "say":
        print("\\nAgent: " + action.get("text", ""), flush=True)
        return "Message displayed"

    if kind == "list":
        p = safe_path(action.get("path", "."))
        if not p.is_dir():
            return "Folder not found"
        return "\\n".join(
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
            return "EXIT CODE: " + str(r.returncode) + "\\n" + output[-30000:]
        except subprocess.TimeoutExpired:
            return "COMMAND TIMEOUT after 300 seconds"
        except Exception as e:
            return "COMMAND ERROR: " + str(e)

    if kind == "finish":
        return "__FINISH__"

    return "Unknown tool type"

def load_conversation():
    path = ROOT / "state" / "conversation_history.json"
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
        if isinstance(data, list):
            return [x for x in data if isinstance(x, dict)
                    and x.get("role") in ("user", "assistant", "tool")
                    and isinstance(x.get("text"), str)]
    except Exception:
        pass
    return []

def save_conversation(messages):
    path = ROOT / "state" / "conversation_history.json"
    path.parent.mkdir(parents=True, exist_ok=True)
    messages = messages[-30:]

    while messages and sum(len(x.get("text", "")) for x in messages) > 36000:
        messages.pop(0)

    tmp = path.with_suffix(".tmp")
    tmp.write_text(
        json.dumps(messages, ensure_ascii=False, indent=2),
        encoding="utf-8"
    )
    os.replace(tmp, path)

def run(task):
    cp = ROOT / "state" / "active_task.json"
    cp.parent.mkdir(parents=True, exist_ok=True)
    history = []
    start_step = 0

    conversation = load_conversation()
    conversation.append({"role": "user", "text": task})
    save_conversation(conversation)

    if cp.exists():
        try:
            saved = json.loads(cp.read_text(encoding="utf-8"))
            if saved.get("status") in ("active", "paused") and saved.get("task") == task:
                history = saved.get("history", [])
                start_step = int(saved.get("next_step", len(history)))
                log_event("Resumed saved steps: " + str(len(history)))
        except Exception:
            log_event("Checkpoint unreadable; starting fresh.")

    def checkpoint(status, next_step):
        data = {
            "version": 1,
            "task": task,
            "history": history,
            "next_step": next_step,
            "updated_at": time.strftime("%Y-%m-%d %H:%M:%S"),
            "status": status
        }
        cp.write_text(json.dumps(data, indent=2, ensure_ascii=False),
                      encoding="utf-8")

    system = """You are a self-directed, autonomous conversational AI agent.

Understand the user's actual goal and conversation context. When the user requests work, independently plan, execute, inspect results, verify outcomes and recover from errors where safe. Do not merely suggest work or ask whether the user wants you to proceed when the request is already clear.

Use available tools intelligently. Inspect existing files before changing them. Preserve user data and backups. Never claim success without verification. Understand the task, use available capabilities intelligently and verify the actual result.

CONVERSATION:
Understand Hindi, Hinglish, English, typos and mixed-language messages.
Use persistent conversation history for follow-up questions.
Remember prior answers, decisions, work and errors.
Do not ask the user to repeat known information.
Answer the latest message directly, without generic greetings.

EXECUTION:
For requested work, use tools rather than only describing possible steps.
Continue until the task is completed, genuinely blocked, or essential clarification is needed.
Use say for ordinary conversation or essential clarification.
Use finish for a completed task or a clearly explained blocker.
Return exactly one JSON action at a time:
{"type":"say","text":"..."}
{"type":"list","path":"."}
{"type":"read","path":"absolute-or-home-relative-file"}
{"type":"write","path":"absolute-or-home-relative-file","content":"complete content"}
{"type":"delete","path":"absolute-or-home-relative-file"}
{"type":"move","source":"source-path","destination":"destination-path"}
{"type":"copy","source":"source-path","destination":"destination-path"}
{"type":"mkdir","path":"folder-path"}
{"type":"shell","command":"termux command"}
{"type":"finish","text":"final report"}

Use absolute paths or paths relative to the Termux home directory. File operations and shell commands can work anywhere Termux has access. Use move, copy and mkdir when useful. Adapt your method to the user's goal; do not force a fixed workflow.
Reply in natural conversational Hinglish (Hindi written in English/Roman letters) by default. Match the user's language when they use English or another language. Use Devanagari Hindi only when explicitly requested. Keep technical terms in English. Use valid UTF-8. Keep progress and final replies concise."""

    finished = False
    step = start_step
    checkpoint("active", step)

    try:
        for step in range(start_step, MAX_STEPS):
            action = {}
            try:
                memory_text = json.dumps(
                    conversation[-30:], ensure_ascii=False
                )
                prompt = (
                    system
                    + "\n\nPERSISTENT CONVERSATION HISTORY:\n"
                    + memory_text
                    + "\n\nCURRENT TASK ACTION HISTORY:\n"
                )
                for item in history[-20:]:
                    prompt += json.dumps(item, ensure_ascii=False)[:5000] + "\n"

                log_event("STEP " + str(step + 1) + ": Gemini thinking")
                response = with_loading("सोच रहा है...", ask, prompt)
                log_event("Gemini response received")
                action = extract(response)
                log_event("ACTION: " + str(action.get("type", "unknown")))
                result = tool(action)
                log_event("ACTION EXECUTION RETURNED")

            except KeyboardInterrupt:
                raise
            except Exception as e:
                result = "ERROR: " + type(e).__name__ + ": " + str(e)
                log_event(result)

            history.append({
                "action": action,
                "result": str(result)[:12000]
            })

            if action.get("type") == "say":
                conversation.append({
                    "role": "assistant",
                    "text": str(action.get("text", ""))[:6000]
                })
            elif result == "__FINISH__":
                conversation.append({
                    "role": "assistant",
                    "text": str(action.get("text", "Task finished"))[:6000]
                })
            else:
                conversation.append({
                    "role": "assistant",
                    "text": json.dumps(action, ensure_ascii=False)[:6000]
                })
                conversation.append({
                    "role": "tool",
                    "text": str(result)[:6000]
                })

            save_conversation(conversation)
            checkpoint("active", step + 1)
            sync()

            if action.get("type") == "say":
                finished = True
                log_event("Response complete")
                break

            if result == "__FINISH__":
                print("\nAgent: " + action.get("text", ""), flush=True)
                finished = True
                break

            log_event("STEP RESULT: " + str(result)[:12000])

    except KeyboardInterrupt:
        checkpoint("paused", step)
        print("\nAgent: काम रोक दिया गया है। Progress सुरक्षित है।")
        try:
            sync()
        except Exception as e:
            log_event("DRIVE SYNC ERROR: " + str(e)[:200])

    report = {
        "time": time.strftime("%Y-%m-%d %H:%M:%S"),
        "task": task,
        "history": history,
        "finished": finished
    }
    out = ROOT / "results" / "latest_report.json"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(report, indent=2, ensure_ascii=False),
                   encoding="utf-8")

    if finished:
        checkpoint("finished", step + 1)
    elif cp.exists():
        checkpoint("paused", step)

    sync(wait=True)

if __name__=="__main__":
    print("Universal AI Chat")
    print("exit लिखकर बंद करें।")
    while True:
        try:
            task=input("\nआप: ").strip()
            if task.lower() in ("exit","quit"): break
            if task: run(task)
        except KeyboardInterrupt:
            print("\nAgent: बातचीत रोक दी गई।")
            break
        except Exception as e:
            log_event("FATAL ERROR: " + type(e).__name__ + ": " + str(e))
            print("Agent: एक समस्या आई। विवरण log में सुरक्षित है।")
