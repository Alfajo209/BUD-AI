"""BUD tool schema for model training and evaluation.

Mirrors the Android registry (`android/android-tools/.../device/*.kt`). The model must output exactly one
JSON object: either a tool request `{"tool": name, "args": {...}}` or a reply `{"reply": text}`.
`validate()` applies the same rules as Kotlin `ToolRegistry.validate`, so "valid" here means the phone's
validation layer would accept the request.
"""
from __future__ import annotations

import json
from datetime import datetime

SETTINGS_PAGES = ["settings", "wifi", "bluetooth", "internet", "volume", "airplane", "display", "sound", "battery",
                  "location", "apps", "storage", "date_time", "security", "accessibility", "nfc"]

# name -> {param: (type, required, extra)}; type in text | int | choice | datetime
TOOLS: dict[str, dict[str, tuple]] = {
    "open_app": {"name": ("text", True, None), "package": ("text", False, None)},
    "open_camera": {"mode": ("choice", False, ["photo", "video"])},
    "prepare_call": {"recipient": ("text", True, None), "name": ("text", False, None)},
    "prepare_message": {"recipient": ("text", True, None), "message": ("text", True, None),
                        "app": ("choice", False, ["sms", "whatsapp"]), "name": ("text", False, None)},
    "open_settings": {"page": ("choice", True, SETTINGS_PAGES)},
    "flashlight": {"state": ("choice", True, ["on", "off", "toggle"])},
    "set_volume": {"stream": ("choice", False, ["media", "ring", "alarm"]), "level": ("int", False, (0, 100)),
                   "change": ("choice", False, ["up", "down", "mute", "unmute"])},
    "set_alarm": {"hour": ("int", True, (0, 23)), "minute": ("int", True, (0, 59)), "label": ("text", False, None)},
    "set_timer": {"seconds": ("int", True, (1, 86400)), "label": ("text", False, None)},
    "create_reminder": {"title": ("text", True, None), "at": ("datetime", True, None)},
    "device_info": {"topic": ("choice", True, ["battery", "storage", "time", "date"])},
}


def schema_prompt() -> str:
    parts = []
    for name, params in TOOLS.items():
        ps = []
        for p, (t, req, extra) in params.items():
            if p in ("package", "name") and name != "open_app" or p == "package":
                continue  # internal/display-only parameters are not advertised to the model
            if t == "choice":
                desc = "|".join(extra)
            elif t == "int":
                desc = f"{extra[0]}-{extra[1]}"
            elif t == "datetime":
                desc = "YYYY-MM-DDTHH:MM"
            else:
                desc = "text"
            ps.append(f"{p}{'' if req else '?'}:{desc}")
        parts.append(f"{name}({', '.join(ps)})")
    return "; ".join(parts)


def system_prompt(now: datetime) -> str:
    return (
        "You are BUD, an Android assistant. Current time: "
        f"{now.strftime('%Y-%m-%dT%H:%M')} ({now.strftime('%A')}). "
        "Answer with one JSON object only. Tools: " + schema_prompt() + ". "
        'Use {"tool": name, "args": {...}}. If information is missing or no tool fits, use {"reply": "..."}.'
    )


def parse(text: str) -> dict | None:
    """First JSON object in the model output, or None."""
    text = text.strip()
    start = text.find("{")
    if start < 0:
        return None
    depth = 0
    for i, ch in enumerate(text[start:], start):
        if ch == "{":
            depth += 1
        elif ch == "}":
            depth -= 1
            if depth == 0:
                try:
                    obj = json.loads(text[start:i + 1])
                    return obj if isinstance(obj, dict) else None
                except json.JSONDecodeError:
                    return None
    return None


def validate(obj: dict | None) -> tuple[bool, str]:
    """Same checks as the app's ToolRegistry.validate. Returns (ok, reason)."""
    if obj is None:
        return False, "not JSON"
    if set(obj) == {"reply"}:
        return (isinstance(obj["reply"], str) and obj["reply"].strip() != ""), "reply"
    if set(obj) != {"tool", "args"} or not isinstance(obj.get("args"), dict):
        return False, "wrong shape"
    tool, args = obj["tool"], obj["args"]
    if tool not in TOOLS:
        return False, f"unknown tool {tool}"
    spec = TOOLS[tool]
    for k in args:
        if k not in spec:
            return False, f"unknown arg {k}"
    for p, (t, req, extra) in spec.items():
        v = args.get(p)
        if v is None or (isinstance(v, str) and not v.strip()):
            if req:
                return False, f"missing {p}"
            continue
        v = str(v).strip()
        if t == "int":
            try:
                n = int(v)
            except ValueError:
                return False, f"{p} not int"
            if not extra[0] <= n <= extra[1]:
                return False, f"{p} out of range"
        elif t == "choice" and v.lower() not in extra:
            return False, f"{p} not allowed"
        elif t == "datetime":
            try:
                datetime.fromisoformat(v)
            except ValueError:
                return False, f"{p} not datetime"
        elif t == "text" and len(v) > 1000:
            return False, f"{p} too long"
    return True, "ok"


def normalise(obj: dict) -> dict:
    """Canonical form for comparing predictions with targets."""
    if "reply" in obj:
        return {"reply": True}
    args = {k: str(v).strip() for k, v in obj["args"].items() if v is not None and str(v).strip() != ""}
    for k, v in list(args.items()):
        t = TOOLS[obj["tool"]].get(k, ("text",))[0]
        if t == "choice":
            args[k] = v.lower()
        elif t == "int":
            args[k] = str(int(v))
        elif t == "datetime":
            args[k] = datetime.fromisoformat(v).strftime("%Y-%m-%dT%H:%M")
        else:
            args[k] = v.lower()
    return {"tool": obj["tool"], "args": args}
