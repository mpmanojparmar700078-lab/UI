import os,sys,json,time,re,shutil,subprocess,threading,hashlib,random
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
    keys = get_keys()
    s = load_state()
    counts = s["successful_requests"]
    active = max(0, min(3, int(s.get("active_key", 1)) - 1))
    low = min(counts)
    if counts[active] - low > 100:
        active = counts.index(low)
    order = [active] + [i for i in sorted(range(4), key=lambda x: counts[x]) if i != active]
    
    max_retries = 3
    base_delay = 2.0
    
    for attempt in range(max_retries):
        last = None
        for idx in order:
            body = {
                "contents": [{"parts": [{"text": prompt}]}],
                "generationConfig": {
                    "temperature": 0.2,
                    "maxOutputTokens": 8192,
                    "responseMimeType": "application/json"
                }
            }
            req = Request(
                URL,
                data=json.dumps(body).encode(),
                headers={
                    "Content-Type": "application/json",
                    "x-goog-api-key": keys[idx]
                }
            )
            try:
                with urlopen(req, timeout=TIMEOUT) as r:
                    data = json.loads(r.read())
                reply = data["candidates"][0]["content"]["parts"]["text"]
                counts[idx] += 1
                s["active_key"] = idx + 1
                s["last_success"] = time.strftime("%Y-%m-%d %H:%M:%S")
                save_state(s)
                return reply
            except HTTPError as e:
                s["failed_requests"][idx] += 1
                last = f"HTTP {e.code}"
            except Exception as e:
                s["failed_requests"][idx] += 1
                last = type(e).__name__
            save_state(s)
            log_event("API key " + str(idx + 1) + " unavailable: " + str(last))
        
        if attempt < max_retries - 1:
            sleep_time = (base_delay * (2 ** attempt)) + random.uniform(0, 1)
            log_event(f"All keys failed on attempt {attempt + 1}. Retrying in {sleep_time:.2f} seconds...")
            time.sleep(sleep_time)

    raise RuntimeError("All four API keys failed after retries: " + str(last))

def extract(s):
    decoder = json.JSONDecoder()
    allowed = {"say", "list", "read", "write", "delete", "shell", "move", "copy", "mkdir", "finish"}

    if not isinstance(s, str):
        raise ValueError("Gemini response is not text")

    text = re.sub(r"(?:json)?|", "", s.strip(), flags=re.I)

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
    p = Path(str(name or ".")).expanduser()
    if not p.is_absolute():
        p = Path.home() / p
    return p.resolve()

def safe_workspace_path(name):
    return safe_path(name)

def tool(action):
    kind = action.get("type")

    if kind == "say":
        print("\nAgent: " + action.get("text", ""), flush=True)
        return "Message displayed"

    if kind == "list":
        p = safe_path(action.get("path", "."))
        if not
