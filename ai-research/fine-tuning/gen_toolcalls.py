"""Generate BUD's tool-call dataset from templates (no third-party model involved).

Each example: a random "current time", a user request, and the exact target JSON computed by code.
Templates, contact names and app names are split so the test set contains phrasings and values never
seen in training — the test measures understanding, not memorisation.

    python fine-tuning/gen_toolcalls.py --out datasets/processed/toolcalls --train 3000 --test 400
"""
from __future__ import annotations

import argparse
import json
import random
from datetime import datetime, timedelta
from pathlib import Path

from toolschema import system_prompt, validate

CONTACTS = ["Mom", "Dad", "Ravi", "Priya", "Anu", "Arjun", "Kavya", "Rahul", "Sneha", "Vikram", "Meera", "John",
            "Sarah", "Amma", "Appa", "Karthik", "Divya", "Suresh", "Lakshmi", "Aisha", "David", "Nisha"]
APPS = ["WhatsApp", "YouTube", "Instagram", "Spotify", "Gmail", "Google Maps", "Chrome", "Calculator", "Telegram",
        "Netflix", "Amazon", "Flipkart", "Swiggy", "Zomato", "Photos", "Files", "Calendar", "Clock", "Play Store",
        "Snapchat", "Facebook", "Uber", "Ola", "Hotstar", "Truecaller", "Drive", "Keep Notes", "Contacts"]
MESSAGES = ["I'm on my way", "running late", "call me when you're free", "see you at 6", "happy birthday!",
            "I reached home", "dinner is ready", "can you pick me up?", "meeting moved to tomorrow", "good night",
            "where are you?", "I'll be there in 10 minutes", "please send the photos", "thanks for today"]
TASKS = ["call the bank", "drink water", "take my medicine", "pay the electricity bill", "buy milk",
         "submit the assignment", "water the plants", "check the oven", "join the meeting", "stretch",
         "book the tickets", "charge the phone", "feed the cat", "send the report"]
NUMBERS = ["98765 43210", "9123456780", "+91 99887 76655", "080 2345 6789", "100", "+1 415 555 0134"]

SETTINGS = {
    "wifi": ["turn on wifi", "switch off the wi-fi", "open wifi settings", "wifi settings please"],
    "bluetooth": ["turn on bluetooth", "disable bluetooth", "open bluetooth settings"],
    "internet": ["turn on mobile data", "open internet settings", "switch off mobile data"],
    "airplane": ["turn on airplane mode", "enable flight mode"],
    "display": ["change the brightness", "open display settings", "turn on dark mode"],
    "location": ["turn on location", "open gps settings"],
    "battery": ["open battery saver", "show battery usage"],
    "sound": ["open sound settings", "change my ringtone"],
    "settings": ["open settings", "go to phone settings"],
    "security": ["open security settings", "change my screen lock"],
    "storage": ["open storage settings"],
    "apps": ["open app settings", "manage apps"],
    "accessibility": ["open accessibility settings"],
    "nfc": ["turn on nfc"],
    "date_time": ["open date and time settings"],
}

WEEKDAYS = ["monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"]


def h12(h: int) -> str:
    return f"{h % 12 or 12} {'am' if h < 12 else 'pm'}"


def h12m(h: int, m: int) -> str:
    return f"{h % 12 or 12}:{m:02d} {'am' if h < 12 else 'pm'}" if m else h12(h)


def time_phrase(rng: random.Random, now: datetime) -> tuple[str, datetime]:
    """A spoken time phrase and the exact moment it means (same rules as the app's TimeParser)."""
    kind = rng.choice(["at", "at", "tomorrow", "in_min", "in_hr", "tonight", "24h", "weekday"])
    today = now.replace(hour=0, minute=0, second=0, microsecond=0)
    if kind in ("in_min", "in_hr"):
        n = rng.choice([5, 10, 15, 20, 30, 45]) if kind == "in_min" else rng.choice([1, 2, 3])
        unit = "minutes" if kind == "in_min" else ("hour" if n == 1 else "hours")
        delta = timedelta(minutes=n) if kind == "in_min" else timedelta(hours=n)
        return f"in {n} {unit}", (now + delta).replace(second=0, microsecond=0)
    h = rng.randint(6, 22)
    m = rng.choice([0, 0, 0, 15, 30, 45])
    if kind == "tomorrow":
        return f"tomorrow at {h12m(h, m)}", today + timedelta(days=1, hours=h, minutes=m)
    if kind == "tonight":
        h = rng.randint(19, 23)
        t = today + timedelta(hours=h, minutes=m)
        if t <= now:
            t += timedelta(days=1)
        return f"tonight at {h12m(h, m)}", t
    if kind == "24h":
        h = rng.randint(13, 23)
        t = today + timedelta(hours=h, minutes=m)
        if t <= now:
            t += timedelta(days=1)
        return f"at {h:02d}:{m:02d}", t
    if kind == "weekday":
        wd = rng.randrange(7)
        ahead = (wd - now.weekday()) % 7
        t = today + timedelta(days=ahead, hours=h, minutes=m)
        if t <= now:
            t += timedelta(days=7)
        return f"on {WEEKDAYS[wd]} at {h12m(h, m)}", t
    t = today + timedelta(hours=h, minutes=m)
    if t <= now:
        t += timedelta(days=1)
    return f"at {h12m(h, m)}", t


def iso(t: datetime) -> str:
    return t.strftime("%Y-%m-%dT%H:%M")


def tool(tool_name, **args):
    return {"tool": tool_name, "args": {k: str(v) for k, v in args.items()}}


def reply(text):
    return {"reply": text}


# Each generator: (rng, now, split) -> (request, target, category). Templates are lists; index % 4 == 3
# templates are held out for the test split.
def pick(rng, items, split):
    """Training uses ~75% of the values; test uses the held-out 25% (plus some seen ones)."""
    cut = max(1, len(items) * 3 // 4)
    pool = items[:cut] if split == "train" else (items[cut:] + items[:2])
    return rng.choice(pool)


def tmpl(rng, templates, split):
    train = [t for i, t in enumerate(templates) if i % 4 != 3]
    test = [t for i, t in enumerate(templates) if i % 4 == 3] or templates
    return rng.choice(train if split == "train" else test)


def g_open_app(rng, now, split):
    app = pick(rng, APPS, split)
    t = tmpl(rng, ["open {a}", "launch {a}", "start {a}", "can you open {a}", "open the {a} app",
                   "please open {a}", "go to {a}", "take me to {a}"], split)
    return t.format(a=app), tool("open_app", name=app), "open_app"


def g_camera(rng, now, split):
    if rng.random() < 0.3:
        t = tmpl(rng, ["record a video", "open the camera for video", "start video recording", "i want to shoot a video"], split)
        return t, tool("open_camera", mode="video"), "open_camera"
    t = tmpl(rng, ["open the camera", "take a photo", "open camera", "i want to take a selfie"], split)
    return t, tool("open_camera"), "open_camera"


def g_call(rng, now, split):
    who = pick(rng, CONTACTS, split) if rng.random() < 0.8 else rng.choice(NUMBERS)
    t = tmpl(rng, ["call {w}", "dial {w}", "phone {w}", "please call {w}", "ring {w}", "make a call to {w}",
                   "can you call {w}", "i want to call {w}"], split)
    return t.format(w=who), tool("prepare_call", recipient=who), "prepare_call"


def g_message(rng, now, split):
    who = pick(rng, CONTACTS, split) if rng.random() < 0.85 else rng.choice(NUMBERS)
    msg = pick(rng, MESSAGES, split)
    wa = rng.random() < 0.45
    if wa:
        t = tmpl(rng, ["send a whatsapp message to {w} saying {m}", "whatsapp {w} that {m}",
                       "tell {w} on whatsapp that {m}", "message {w} on whatsapp saying {m}",
                       "send {w} a whatsapp: {m}", "whatsapp {w} saying {m}", "ping {w} on whatsapp saying {m}",
                       "on whatsapp tell {w} {m}"], split)
    else:
        t = tmpl(rng, ["text {w} saying {m}", "send a message to {w} saying {m}", "sms {w} that {m}",
                       "message {w} saying {m}", "send a text to {w}: {m}", "tell {w} that {m}",
                       "text {w} {m}", "send an sms to {w} saying {m}"], split)
    return t.format(w=who, m=msg), tool("prepare_message", recipient=who, message=msg, app="whatsapp" if wa else "sms"), "prepare_message"


def g_settings(rng, now, split):
    page = rng.choice(list(SETTINGS))
    phrases = SETTINGS[page]
    t = tmpl(rng, phrases, split) if len(phrases) >= 4 else rng.choice(phrases)
    return t, tool("open_settings", page=page), "open_settings"


def g_flashlight(rng, now, split):
    state = rng.choice(["on", "off", "toggle"])
    t = {
        "on": ["turn on the flashlight", "torch on", "switch on the torch", "flashlight on please"],
        "off": ["turn off the flashlight", "torch off", "switch off the torch", "kill the flashlight"],
        "toggle": ["toggle the flashlight", "toggle torch", "flip the flashlight", "toggle the torch please"],
    }[state]
    return tmpl(rng, t, split), tool("flashlight", state=state), "flashlight"


def g_volume(rng, now, split):
    r = rng.random()
    stream = rng.choice([None, None, "ring", "alarm"])
    sname = {None: "", "ring": "ringer ", "alarm": "alarm "}[stream]
    extra = {"stream": stream} if stream else {}
    if r < 0.4:
        lvl = rng.choice([0, 10, 20, 25, 30, 40, 50, 60, 70, 75, 80, 90, 100])
        t = tmpl(rng, ["set {s}volume to {n}%", "{s}volume {n} percent", "make the {s}volume {n}%",
                       "change {s}volume to {n} percent"], split)
        return t.format(s=sname, n=lvl), tool("set_volume", **extra, level=lvl), "set_volume"
    change = rng.choice(["up", "down", "mute", "unmute"])
    t = {
        "up": ["turn the {s}volume up", "{s}volume up", "increase {s}volume", "louder {s}volume please"],
        "down": ["turn the {s}volume down", "{s}volume down", "decrease {s}volume", "lower the {s}volume"],
        "mute": ["mute the {s}volume", "mute {s}volume", "silence the {s}volume", "mute {s}volume now"],
        "unmute": ["unmute the {s}volume", "unmute {s}volume", "turn the {s}volume back on", "unmute {s}volume now"],
    }[change]
    return tmpl(rng, t, split).format(s=sname), tool("set_volume", **extra, change=change), "set_volume"


def g_alarm(rng, now, split):
    h, m = rng.randint(4, 11), rng.choice([0, 0, 15, 30, 45])
    if rng.random() < 0.3:
        h += 12
    t = tmpl(rng, ["set an alarm for {t}", "wake me up at {t}", "alarm at {t}", "set alarm {t}",
                   "please set an alarm at {t}", "wake me at {t}", "i need an alarm for {t}", "create an alarm for {t}"], split)
    return t.format(t=h12m(h, m)), tool("set_alarm", hour=h, minute=m), "set_alarm"


def g_timer(rng, now, split):
    choice = rng.choice([(1, "1 minute"), (2, "2 minutes"), (5, "5 minutes"), (10, "10 minutes"), (15, "15 minutes"),
                         (20, "20 minutes"), (30, "30 minutes"), (45, "45 minutes"), (60, "1 hour"), (90, "90 minutes"),
                         (120, "2 hours")])
    mins, txt = choice
    t = tmpl(rng, ["set a timer for {t}", "timer {t}", "start a {t} timer", "countdown {t}",
                   "set timer for {t} please", "{t} timer", "start a timer for {t}", "put a timer on for {t}"], split)
    return t.format(t=txt), tool("set_timer", seconds=mins * 60), "set_timer"


def g_reminder(rng, now, split):
    task = pick(rng, TASKS, split)
    phrase, when = time_phrase(rng, now)
    t = tmpl(rng, ["remind me to {k} {p}", "remind me {p} to {k}", "set a reminder to {k} {p}",
                   "create a reminder {p} to {k}", "please remind me to {k} {p}", "add a reminder: {k} {p}",
                   "remind me {p} that i need to {k}", "can you remind me to {k} {p}"], split)
    return t.format(k=task, p=phrase), tool("create_reminder", title=task[0].upper() + task[1:], at=iso(when)), "create_reminder"


def g_info(rng, now, split):
    topic = rng.choice(["battery", "storage", "time", "date"])
    t = {
        "battery": ["battery status", "how much battery do i have", "what's my battery level", "is my phone charged"],
        "storage": ["how much storage is free", "storage status", "how much space is left", "check free space"],
        "time": ["what time is it", "tell me the time", "current time", "what's the time now"],
        "date": ["what's the date", "what day is it today", "today's date", "which date is it"],
    }[topic]
    return tmpl(rng, t, split), tool("device_info", topic=topic), "device_info"


def g_reply(rng, now, split):
    kind = rng.choice(["clarify_msg", "clarify_alarm", "clarify_timer", "clarify_reminder", "unsupported", "greeting"])
    if kind == "clarify_msg":
        w = pick(rng, CONTACTS, split)
        return rng.choice([f"message {w}", f"text {w}", f"send a whatsapp to {w}"]), reply(f"What should the message to {w} say?"), "reply"
    if kind == "clarify_alarm":
        return rng.choice(["set an alarm", "wake me up", "create an alarm"]), reply("What time should the alarm be?"), "reply"
    if kind == "clarify_timer":
        return rng.choice(["set a timer", "start a timer", "timer please"]), reply("How long should the timer be?"), "reply"
    if kind == "clarify_reminder":
        k = pick(rng, TASKS, split)
        return f"remind me to {k}", reply(f"When should I remind you to {k}?"), "reply"
    if kind == "greeting":
        return rng.choice(["hello", "hi bud", "good morning", "hey"]), reply("Hello! How can I help?"), "reply"
    return rng.choice(["write me a poem about the sea", "what's the capital of france", "order a pizza",
                       "pay 500 rupees to ravi", "delete all my photos", "book a flight to delhi",
                       "tell me a joke", "transfer money to dad"]), reply("I can't do that yet."), "reply"


GENERATORS = [(g_open_app, 3), (g_camera, 1), (g_call, 2), (g_message, 3), (g_settings, 2), (g_flashlight, 1),
              (g_volume, 2), (g_alarm, 2), (g_timer, 1), (g_reminder, 3), (g_info, 1), (g_reply, 2)]


def random_now(rng: random.Random) -> datetime:
    base = datetime(2026, 1, 1) + timedelta(days=rng.randrange(730))
    return base.replace(hour=rng.randint(6, 22), minute=rng.choice([0, 5, 10, 20, 30, 40, 50]))


def make(n: int, split: str, seed: int) -> list[dict]:
    rng = random.Random(f"{seed}-{split}")
    gens = [g for g, w in GENERATORS for _ in range(w)]
    out, seen = [], set()
    while len(out) < n:
        now = random_now(rng)
        request, target, cat = rng.choice(gens)(rng, now, split)
        if rng.random() < 0.3:
            request = request[0].upper() + request[1:]
        assert validate(target)[0], (request, target)
        key = (request.lower(), json.dumps(target, sort_keys=True), now.strftime("%H"))
        if key in seen:
            continue
        seen.add(key)
        out.append({"system": system_prompt(now), "user": request, "target": json.dumps(target, ensure_ascii=False),
                    "category": cat, "now": now.strftime("%Y-%m-%dT%H:%M")})
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--train", type=int, default=3000)
    ap.add_argument("--test", type=int, default=400)
    ap.add_argument("--seed", type=int, default=7)
    a = ap.parse_args()
    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)
    for split, n in (("train", a.train), ("test", a.test)):
        rows = make(n, split, a.seed)
        with open(out / f"{split}.jsonl", "w", encoding="utf-8") as f:
            for r in rows:
                f.write(json.dumps(r, ensure_ascii=False) + "\n")
        cats = {}
        for r in rows:
            cats[r["category"]] = cats.get(r["category"], 0) + 1
        print(split, len(rows), cats)
    test_requests = {json.loads(l)["user"].lower() for l in open(out / "test.jsonl", encoding="utf-8")}
    train_requests = {json.loads(l)["user"].lower() for l in open(out / "train.jsonl", encoding="utf-8")}
    print(f"test requests also in train: {len(test_requests & train_requests)} of {len(test_requests)}")


if __name__ == "__main__":
    main()
