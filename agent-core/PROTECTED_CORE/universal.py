import os,sys,json,time,re,shutil,subprocess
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

def sync():
    try:
        r=subprocess.run(
            ["rclone","copy",str(ROOT),"gdrive:UNIVERSAL_AI",
             "--quiet"],
            capture_output=True,text=True,timeout=120
        )
        if r.returncode:
            print("DRIVE SYNC ERROR:",r.stderr[-250:])
        else:
            print("DRIVE SYNC: OK")
    except Exception as e:
        print("DRIVE SYNC:",type(e).__name__)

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
        print("API key",idx+1,"unavailable:",last)
    raise RuntimeError("All four API keys failed: "+str(last))

def extract(s):
    decoder = json.JSONDecoder()
    allowed = {"say", "list", "read", "write", "shell", "finish"}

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
    base = (ROOT / "workspace").resolve()
    raw = Path(str(name or "."))
    if raw.is_absolute():
        raise ValueError("Absolute paths are not allowed")
    p = (base / raw).resolve()
    if p != base and base not in p.parents:
        raise ValueError("Path outside workspace rejected")
    return p

def tool(action):
    import shlex

    kind = action.get("type")

    def approval(title, purpose, impact, risk, command="", details=""):
        import select

        print("\\n" + "=" * 45)
        print("PERMISSION REQUEST")
        print("कार्य:", title)

        if details:
            print("\\nAGENT का विवरण:")
            print(details)

        if purpose:
            print("\\nक्यों:", purpose)
        if impact:
            print("प्रभाव:", impact)
        if risk:
            print("जोखिम:", risk)
        if command:
            print("COMMAND:", command)

        print("=" * 45)
        print("10 सेकंड में जवाब दें: y = अनुमति, n = मना")

        try:
            ready, _, _ = select.select([sys.stdin], [], [], 10)
            if not ready:
                print("\\nTIMEOUT: अनुमति नहीं मिली; कार्रवाई रोकी गई।")
                return False
            answer = sys.stdin.readline().strip().lower()
            return answer == "y"
        except Exception:
            print("INPUT ERROR: कार्रवाई सुरक्षित रूप से रोकी गई।")
            return False

    if kind == "say":
        print("\nAGENT:", action.get("text", ""), flush=True)
        return "Message displayed"

    if kind == "list":
        p = safe_path(action.get("path", "."))
        if not p.exists():
            return "Folder not found"
        if not p.is_dir():
            return "Not a folder"
        return "\n".join(
            str(x.relative_to(ROOT / "workspace")) + ("/" if x.is_dir() else "")
            for x in sorted(p.iterdir())[:150]
        )

    if kind == "read":
        p = safe_path(action["path"])
        if not p.is_file():
            return "File not found"
        if p.stat().st_size > 500000:
            return "File too large; inspect in parts"
        return p.read_text(errors="replace")[:30000]

    if kind == "write":
        p = safe_path(action["path"])
        p.parent.mkdir(parents=True, exist_ok=True)

        if p.exists():
            if not p.is_file():
                return "BLOCKED: target is not a regular file"
            backup = ROOT / "backups" / (
                str(int(time.time())) + "_" + p.name
            )
            backup.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(p, backup)

            if not approval(
                "मौजूदा फाइल बदलना",
                "Agent इस फाइल में नया Content लिखना चाहता है।",
                "पुराना Content बदलेगा। Backup यहां सुरक्षित है: " + str(backup),
                "मध्यम",
                "WRITE " + str(p),
                action.get("permission_details", "")
            ):
                return "User declined overwrite; backup retained"

        p.write_text(action.get("content", ""), encoding="utf-8")
        return "Saved " + str(p.relative_to(ROOT))

    if kind == "delete":
        p = safe_path(action.get("path", ""))
        if not p.exists():
            return "Path not found"

        is_dir = p.is_dir()
        if not approval(
            "फाइल/Folder हटाना",
            "Agent चुने गए Path को हटाना चाहता है।",
            "Folder होने पर उसके अंदर की सभी चीजें हट सकती हैं।",
            "उच्च",
            "DELETE " + str(p),
            action.get("permission_details", "")
        ):
            return "User declined deletion"

        if is_dir:
            shutil.rmtree(p)
        else:
            p.unlink()
        return "Deleted: " + str(p.relative_to(ROOT))

    if kind == "shell":
        cmd = action.get("command", "").strip()
        if not cmd:
            return "Empty command"

        # Only narrowly defined, non-destructive commands run without approval.
        safe_auto = False
        try:
            parts = shlex.split(cmd)
            if parts and not re.search(r'[;&|<>$`\\\n]', cmd):
                name = parts[0]
                if name in ("pwd", "ls", "cat", "head", "tail",
                            "wc", "file", "stat"):
                    safe_auto = True
                elif name == "mkdir" and len(parts) >= 3 and parts[1] == "-p":
                    safe_auto = True
        except Exception:
            parts = []

        if safe_auto:
            print("\n[SAFE ACTION] अनुमति की जरूरत नहीं:", cmd, flush=True)
            result = subprocess.run(
                parts, cwd=ROOT / "workspace",
                capture_output=True, text=True, timeout=300
            )
        else:
            purpose = "यह Shell command चलाने का अनुरोध है।"
            impact = "Command के अनुसार Workspace या सिस्टम पर बदलाव हो सकता है।"
            risk = "उच्च" if re.search(
                r'\b(rm|del|format|mkfs|dd|sudo|su|reboot|shutdown|'
                r'apt|pkg|pip|chmod|chown|mv|rclone)\b', cmd, re.I
            ) else "मध्यम"

            if re.search(r'\b(rm\s+-rf|mkfs|dd\s+if=|shutdown|reboot|'
                         r'su\b|sudo\b)|rclone\s+(purge|delete)|git\s+clean\s+-fd',
                         cmd, re.I):
                return "BLOCKED: potentially destructive command"

            if not approval(
                "Shell command चलाना",
                purpose,
                impact,
                risk,
                cmd,
                action.get("permission_details", "")
            ):
                return "User declined command"

            result = subprocess.run(
                cmd, shell=True, cwd=ROOT / "workspace",
                capture_output=True, text=True, timeout=300
            )

        out = (result.stdout + "\n" + result.stderr)[-12000:]
        return "Exit code: " + str(result.returncode) + "\n" + out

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
                print("RESUMED:", len(history), "saved steps")
        except Exception:
            print("Checkpoint unreadable; starting fresh.")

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

Use available tools intelligently. Inspect existing files before changing them. Preserve user data and backups. Never claim success without verification. Never expose secrets or bypass security protections.

PERMISSION JUDGMENT:
Understand each proposed action in its actual context. Decide yourself whether permission is necessary.
When permission is necessary, explain the actual action in natural language. Make the explanation specific to the real target, purpose, expected effect and meaningful risks. Mention reversibility or backup status when relevant. Do not invent risks, hide important effects, or use generic explanations.
Put this contextual explanation in the optional "permission_details" field of the action. The explanation must be based on inspected information and the actual proposed action, not assumptions.
Respect the permission result. If permission is declined or times out, do not perform that action. Consider a safe alternative or continue other independent parts of the task when possible.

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
{"type":"read","path":"relative-file"}
{"type":"write","path":"relative-file","content":"complete content","permission_details":"contextual explanation when permission is needed"}
{"type":"shell","command":"command","permission_details":"contextual explanation when permission is needed"}
{"type":"finish","text":"final report"}

Use workspace-relative paths. Adapt your method to the user's goal; do not force a fixed workflow.
Reply in simple natural Hindi unless the user uses another language. Use valid UTF-8. Keep progress and final replies concise."""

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

                print(f"\n[LIVE] STEP {step + 1}: GEMINI THINKING...", flush=True)
                response = ask(prompt)
                print("[LIVE] GEMINI RESPONSE RECEIVED", flush=True)
                action = extract(response)
                print("[LIVE] ACTION:", action.get("type", "unknown"), flush=True)
                result = tool(action)
                print("[LIVE] ACTION EXECUTION RETURNED", flush=True)

            except KeyboardInterrupt:
                raise
            except Exception as e:
                result = "ERROR: " + type(e).__name__ + ": " + str(e)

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
                print("\nRESPONSE COMPLETE. WAITING FOR NEXT TASK.", flush=True)
                break

            if result == "__FINISH__":
                print("\nTASK FINISHED")
                print(action.get("text", ""))
                finished = True
                break

            print("\nSTEP", step + 1, "RESULT:\n", str(result)[:3000])

    except KeyboardInterrupt:
        checkpoint("paused", step)
        print("\nINTERRUPTED: CHECKPOINT SAVED")
        try:
            sync()
        except Exception as e:
            print("DRIVE SYNC ERROR:", str(e)[:200])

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

    sync()

if __name__=="__main__":
    print("SELF-DIRECTED UNIVERSAL AI AGENT")
    print("Type a task. Type exit to quit.")
    while True:
        try:
            task=input("\nYOUR TASK> ").strip()
            if task.lower() in ("exit","quit"): break
            if task: run(task)
        except KeyboardInterrupt:
            print("\nPaused.")
            break
        except Exception as e:
            print("ERROR:",type(e).__name__,str(e))
