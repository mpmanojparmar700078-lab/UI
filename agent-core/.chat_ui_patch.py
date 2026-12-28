from pathlib import Path
import shutil, time, py_compile, os

p = Path("universal.py")
src = p.read_text(encoding="utf-8")
original = src
old_mode = p.stat().st_mode & 0o777
backup = Path("backups") / ("chat_ui_" + str(int(time.time())))
backup.mkdir(parents=True, exist_ok=True)
shutil.copy2(p, backup / "universal.py")

def rep(a, b, name):
    global src
    if a not in src:
        raise RuntimeError("Target not found: " + name)
    src = src.replace(a, b, 1)

try:
    rep(
        "import os,sys,json,time,re,shutil,subprocess",
        "import os,sys,json,time,re,shutil,subprocess,threading",
        "imports"
    )

    helpers = r'''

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

'''
    rep("TIMEOUT=180\n", "TIMEOUT=180\n" + helpers, "loading helpers")

    rep('print("DRIVE SYNC ERROR:",r.stderr[-250:])',
        'log_event("DRIVE SYNC ERROR: " + r.stderr[-250:])', "sync error")
    rep('print("DRIVE SYNC: OK")',
        'log_event("DRIVE SYNC: OK")', "sync success")
    rep('print("DRIVE SYNC:",type(e).__name__)',
        'log_event("DRIVE SYNC: " + type(e).__name__)', "sync exception")

    rep('print("API key",idx+1,"unavailable:",last)',
        'log_event("API key " + str(idx+1) + " unavailable: " + str(last))',
        "API errors")

    rep('print("\\nAGENT:", action.get("text", ""), flush=True)',
        'print("\\nAgent: " + action.get("text", ""), flush=True)',
        "agent message")

    rep('print("\\n[SAFE ACTION] अनुमति की जरूरत नहीं:", cmd, flush=True)',
        'log_event("SAFE ACTION: " + cmd)', "safe action")

    rep('print("RESUMED:", len(history), "saved steps")',
        'log_event("Resumed saved steps: " + str(len(history)))', "resume")
    rep('print("Checkpoint unreadable; starting fresh.")',
        'log_event("Checkpoint unreadable; starting fresh.")', "checkpoint")

    rep('print(f"\\n[LIVE] STEP {step + 1}: GEMINI THINKING...", flush=True)',
        'log_event("STEP " + str(step + 1) + ": Gemini thinking")',
        "step start")
    rep('response = ask(prompt)',
        'response = with_loading("सोच रहा है...", ask, prompt)',
        "Gemini loading")
    rep('print("[LIVE] GEMINI RESPONSE RECEIVED", flush=True)',
        'log_event("Gemini response received")', "response received")
    rep('print("[LIVE] ACTION:", action.get("type", "unknown"), flush=True)',
        'log_event("ACTION: " + str(action.get("type", "unknown")))',
        "action log")
    rep('result = tool(action)\n                print("[LIVE] ACTION EXECUTION RETURNED", flush=True)',
        'result = tool(action)\n                log_event("ACTION EXECUTION RETURNED")',
        "tool log")

    rep('result = "ERROR: " + type(e).__name__ + ": " + str(e)',
        'result = "ERROR: " + type(e).__name__ + ": " + str(e)\n                log_event(result)',
        "execution error")

    rep('print("\\nRESPONSE COMPLETE. WAITING FOR NEXT TASK.", flush=True)',
        'log_event("Response complete")', "response complete")
    rep('print("\\nTASK FINISHED")\n                print(action.get("text", ""))',
        'print("\\nAgent: " + action.get("text", ""), flush=True)',
        "final answer")

    rep('print("\\nSTEP", step + 1, "RESULT:\\n", str(result)[:3000])',
        'log_event("STEP RESULT: " + str(result)[:12000])',
        "step result")

    rep('print("\\nINTERRUPTED: CHECKPOINT SAVED")',
        'print("\\nAgent: काम रोक दिया गया है। Progress सुरक्षित है।")',
        "interrupt")
    rep('print("DRIVE SYNC ERROR:", str(e)[:200])',
        'log_event("DRIVE SYNC ERROR: " + str(e)[:200])',
        "interrupt sync")

    rep('            sync()\n\n            if action.get("type") == "say":',
        '            with_loading("सेव कर रहा है...", sync)\n\n            if action.get("type") == "say":',
        "step sync")

    rep('    sync()\n\nif __name__=="__main__":',
        '    with_loading("सेव कर रहा है...", sync)\n\nif __name__=="__main__":',
        "final sync")

    rep('    print("SELF-DIRECTED UNIVERSAL AI AGENT")\n    print("Type a task. Type exit to quit.")',
        '    print("Universal AI Chat")\n    print("exit लिखकर बंद करें।")',
        "chat heading")
    rep('task=input("\\nYOUR TASK> ").strip()',
        'task=input("\\nआप: ").strip()', "chat input")
    rep('print("\\nPaused.")',
        'print("\\nAgent: बातचीत रोक दी गई।")', "pause")
    rep('print("ERROR:",type(e).__name__,str(e))',
        'log_event("FATAL ERROR: " + type(e).__name__ + ": " + str(e))\n            print("Agent: एक समस्या आई। विवरण log में सुरक्षित है।")',
        "fatal error")

    p.write_text(src, encoding="utf-8")
    py_compile.compile(str(p), doraise=True)
    os.chmod(p, 0o444)

    print("CHAT INTERFACE: INSTALLED")
    print("LOADING ANIMATION: ENABLED")
    print("TECHNICAL OUTPUT: LOGGED")
    print("PERMISSION SYSTEM: PRESERVED")
    print("MEMORY / GEMINI / EXECUTION: PRESERVED")
    print("SYNTAX: OK")
    print("CORE: READ ONLY")
    print("BACKUP:", backup)

except Exception as e:
    p.write_text(original, encoding="utf-8")
    os.chmod(p, old_mode)
    print("PATCH FAILED:", type(e).__name__, str(e))
    print("ORIGINAL FILE RESTORED")
    raise
