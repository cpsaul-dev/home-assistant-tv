"""Opt-in Sentry error reports for Home Assistant inside Casa Server.

Sends only the exception type and the stack frames (module, function, file, line) of errors that
Home Assistant logs with a traceback. Never sends messages, log text, variables, source lines,
paths outside the Python packages, host names or request data. Casa Server writes STATE only while
the user allows reporting, and it is read again before every report, so turning reporting off in
Casa Server stops it at once without restarting Home Assistant.
"""
import json
import logging
import os
import queue
import re
import sys
import threading
import time
import traceback
import urllib.request
import uuid
from pathlib import Path
from urllib.parse import urlsplit

STATE = Path("/casa-reports/state.json")
MAX_FRAMES = 60
MAX_CHAIN = 5
MIN_INTERVAL = 60
MAX_PER_RUN = 20
IN_APP = ("homeassistant", "custom_components", "casa_")
MAX_BREADCRUMBS = 50
CODE = re.compile(r"^[A-Za-z0-9_.:=-]{1,60}$")
DOMAIN = re.compile(r"^[a-z0-9_]{1,50}$")

_queue = queue.Queue(maxsize=4)
_seen = set()
_sent = 0
_last = 0.0
_lock = threading.Lock()
_local = threading.local()
_breadcrumbs = []
_started = time.time()


def _state():
    try:
        data = json.loads(STATE.read_text(encoding="utf-8"))
        parts = urlsplit(data["dsn"])
        project = parts.path.strip("/")
        if parts.scheme != "https" or not parts.hostname or not parts.username or not project.isdigit():
            return None
        port = f":{parts.port}" if parts.port else ""
        tags = data.get("tags") if isinstance(data.get("tags"), dict) else {}
        contexts = data.get("contexts") if isinstance(data.get("contexts"), dict) else {}
        return {
            "url": f"https://{parts.hostname}{port}/api/{project}/envelope/",
            "key": parts.username,
            "release": str(data.get("release", "casa-server")),
            # Written by Casa Server itself (device model, Android version), never by Home Assistant.
            "tags": {str(k): str(v) for k, v in tags.items() if CODE.match(str(k)) and CODE.match(str(v))},
            "contexts": contexts,
        }
    except (OSError, ValueError, KeyError, TypeError):
        return None


def _filename(path):
    """Keep only the part of a path that names code, never folders of the installation."""
    path = path.replace("\\", "/")
    for marker in ("/site-packages/", "/custom_components/", "/lib/python"):
        index = path.rfind(marker)
        if index >= 0:
            rest = path[index + len(marker):]
            if marker == "/custom_components/":
                return "custom_components/" + rest
            if marker == "/lib/python":
                return rest.split("/", 1)[-1]
            return rest
    return os.path.basename(path)


def _frames(tb):
    frames = []
    for frame, lineno in traceback.walk_tb(tb):
        module = frame.f_globals.get("__name__")
        entry = {
            "function": frame.f_code.co_name,
            "filename": _filename(frame.f_code.co_filename),
            "lineno": lineno,
        }
        if isinstance(module, str):
            entry["module"] = module
            entry["in_app"] = module.startswith(IN_APP)
        frames.append(entry)
    return frames[-MAX_FRAMES:]  # Python already lists the caller first, as Sentry expects.


def _exceptions(error):
    chain = []
    while error is not None and len(chain) < MAX_CHAIN and error not in chain:
        chain.append(error)
        error = error.__cause__ or (None if error.__suppress_context__ else error.__context__)
    values = []
    for item in reversed(chain):  # Root cause first, outermost last.
        kind = type(item)
        # The type only: exception messages can contain addresses, names or tokens.
        values.append({
            "type": f"{kind.__module__}.{kind.__qualname__}",
            "stacktrace": {"frames": _frames(item.__traceback__)},
        })
    return values


def _integration(logger_name):
    """The integration domain from a logger name such as homeassistant.components.mqtt.sensor."""
    if not logger_name:
        return None
    parts = logger_name.split(".")
    for prefix in (["homeassistant", "components"], ["custom_components"]):
        if parts[:len(prefix)] == prefix and len(parts) > len(prefix) and DOMAIN.match(parts[len(prefix)]):
            return parts[len(prefix)]
    return None


def breadcrumb(record):
    """Remember that a logger warned or failed: logger name and level only, never the text."""
    name = record.name if CODE.match(record.name or "") else None
    if not name:
        return
    with _lock:
        _breadcrumbs.append({
            "timestamp": record.created,
            "category": name,
            "level": record.levelname.lower() if record.levelname in ("WARNING", "ERROR", "CRITICAL") else "info",
        })
        del _breadcrumbs[:-MAX_BREADCRUMBS]


def _limited(key):
    global _sent, _last
    now = time.monotonic()
    with _lock:
        if key in _seen or _sent >= MAX_PER_RUN or now - _last < MIN_INTERVAL:
            return True
        if _state() is None:
            return True
        _seen.add(key)
        _sent += 1
        _last = now
    return False


def _tags(logger_name):
    tags = {"python": "%d.%d" % sys.version_info[:2]}
    try:
        from homeassistant.const import __version__ as ha_version
        tags["home_assistant"] = ha_version
    except Exception:  # pragma: no cover - only before Core is importable.
        pass
    if logger_name and logger_name.startswith(IN_APP) and CODE.match(logger_name[:60]):
        tags["logger"] = logger_name[:60]
    domain = _integration(logger_name)
    if domain:
        tags["integration"] = domain
    return tags


def _enqueue(event):
    with _lock:
        event["breadcrumbs"] = {"values": list(_breadcrumbs)}
    event["extra"] = {"core_minutes": int((time.time() - _started) / 60)}
    try:
        _queue.put_nowait(event)
    except queue.Full:
        pass


def setup_failed(record):
    """An integration that did not load, reported by its domain only (no message)."""
    domain = None
    if record.args and isinstance(record.args, tuple) and isinstance(record.args[0], str):
        match = re.fullmatch(r"(?:custom integration )?'?([a-z0-9_]{1,50})'?", record.args[0])
        if match:
            domain = match.group(1)
    if domain is None or _limited(("SERVER_INTEGRATION", domain)):
        return
    _enqueue({
        "level": "error",
        "platform": "python",
        "message": "SERVER_INTEGRATION",
        "fingerprint": ["SERVER_INTEGRATION", domain],
        "tags": dict(_tags(None), integration=domain, component="core"),
    })


def capture(error, logger_name=None):
    global _sent, _last
    if getattr(_local, "busy", False) or error is None:
        return
    try:
        values = _exceptions(error)
        last = values[-1]
        top = next((f for f in reversed(last["stacktrace"]["frames"]) if f.get("in_app")), None)
        key = (last["type"], top and (top.get("module"), top.get("function"), top.get("lineno")))
        if _limited(key):
            return
        tags = _tags(logger_name)
        tags["component"] = "core"
        _enqueue({
            "level": "error",
            "platform": "python",
            "tags": tags,
            "exception": {"values": values},
        })
    except Exception:
        pass


def _send(event):
    state = _state()
    if state is None:
        return
    event_id = uuid.uuid4().hex
    event.update(event_id=event_id, timestamp=time.time(), release=state["release"], environment="production")
    event["tags"] = dict(state["tags"], **event.get("tags", {}))
    if state["contexts"]:
        event["contexts"] = state["contexts"]
    body = (json.dumps({"event_id": event_id}) + "\n" + json.dumps({"type": "event"}) + "\n"
            + json.dumps(event) + "\n").encode("utf-8")
    request = urllib.request.Request(state["url"], data=body, method="POST", headers={
        "Content-Type": "application/x-sentry-envelope",
        "User-Agent": "Casa/1",
        "X-Sentry-Auth": "Sentry sentry_version=7, sentry_key=" + state["key"],
    })

    class NoRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self, *args, **kwargs):
            return None

    urllib.request.build_opener(NoRedirect).open(request, timeout=5).close()


def _worker():
    _local.busy = True
    while True:
        event = _queue.get()
        try:
            _send(event)
        except Exception:
            pass  # Offline or rejected: dropped, Home Assistant keeps logging it locally.


_call_handlers = logging.Logger.callHandlers


def _call_handlers_and_report(self, record):
    _call_handlers(self, record)
    if record.levelno < logging.WARNING or getattr(_local, "busy", False):
        return
    try:
        if record.levelno >= logging.ERROR and record.exc_info and record.exc_info[1] is not None:
            capture(record.exc_info[1], record.name)
        elif record.levelno >= logging.ERROR and record.name == "homeassistant.setup":
            setup_failed(record)
        breadcrumb(record)
    except Exception:
        pass


def _excepthook(kind, error, tb):
    capture(error)
    _previous_excepthook(kind, error, tb)


def _thread_excepthook(args):
    capture(args.exc_value)
    _previous_thread_excepthook(args)


_previous_excepthook = sys.excepthook
_previous_thread_excepthook = threading.excepthook


def install():
    # Wrapping callHandlers instead of adding a root handler leaves Home Assistant's own logging setup untouched.
    logging.Logger.callHandlers = _call_handlers_and_report
    sys.excepthook = _excepthook
    threading.excepthook = _thread_excepthook
    threading.Thread(target=_worker, name="casa-reports", daemon=True).start()


install()
