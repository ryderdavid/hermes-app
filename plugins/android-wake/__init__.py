from __future__ import annotations

from datetime import datetime, timezone
import json
import os
from pathlib import Path
from typing import Any


def _hermes_home() -> Path:
    return Path(os.environ.get("HERMES_HOME", Path.home() / ".hermes"))


def _reviews_root() -> Path:
    custom = os.environ.get("HERMES_MOCK_REVIEWS_DIR")
    if custom:
        return Path(custom)
    return _hermes_home() / "workspace" / "mock-reviews"


def _state_file() -> Path:
    return _hermes_home() / "state" / "android-wake" / "state.json"


def _load_state() -> dict[str, Any]:
    path = _state_file()
    if path.exists():
        try:
            return json.loads(path.read_text(encoding="utf-8"))
        except (ValueError, OSError):
            pass
    return {"seen": {}}


def _save_state(state: dict[str, Any]) -> None:
    path = _state_file()
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(state, indent=2), encoding="utf-8")


def _scan_feedback(review_id_filter: str | None = None) -> list[dict[str, Any]]:
    root = _reviews_root()
    if not root.exists():
        return []
    found: list[dict[str, Any]] = []
    for review_dir in sorted(root.iterdir()):
        if not review_dir.is_dir():
            continue
        rid = review_dir.name
        if review_id_filter and rid != review_id_filter:
            continue
        rounds_dir = review_dir / "rounds"
        if not rounds_dir.is_dir():
            continue
        for round_dir in sorted(rounds_dir.iterdir()):
            if not round_dir.is_dir():
                continue
            fb_md = round_dir / "feedback.md"
            if not fb_md.is_file():
                continue
            stat = fb_md.stat()
            found.append(
                {
                    "review_id": rid,
                    "round": round_dir.name,
                    "feedback_path": str(fb_md),
                    "mtime": stat.st_mtime,
                    "updated_at": datetime.fromtimestamp(stat.st_mtime, tz=timezone.utc).isoformat(),
                }
            )
    found.sort(key=lambda item: item["mtime"], reverse=True)
    return found


def handle_status(args: dict[str, Any], **kw: Any) -> str:
    state = _load_state()
    items = _scan_feedback()
    seen = state.get("seen", {})
    unread = [
        item
        for item in items
        if seen.get(f"{item['review_id']}:r{item['round']}", 0) < item["mtime"]
    ]
    return json.dumps(
        {
            "ok": True,
            "plugin": "android-wake",
            "reviews_root": str(_reviews_root()),
            "total_feedback_files": len(items),
            "unread_count": len(unread),
            "unread": unread[:10],
        }
    )


def handle_poll(args: dict[str, Any], **kw: Any) -> str:
    review_id = (args or {}).get("review_id") or None
    mark_seen = bool((args or {}).get("mark_seen", True))
    state = _load_state()
    seen = state.setdefault("seen", {})
    items = _scan_feedback(review_id_filter=review_id)
    new_items = []
    for item in items:
        key = f"{item['review_id']}:r{item['round']}"
        if seen.get(key, 0) < item["mtime"]:
            try:
                content = Path(item["feedback_path"]).read_text(encoding="utf-8")
            except OSError:
                content = ""
            entry = dict(item)
            entry["markdown"] = content
            new_items.append(entry)
            if mark_seen:
                seen[key] = item["mtime"]
    if mark_seen and new_items:
        _save_state(state)
    return json.dumps({"ok": True, "count": len(new_items), "submissions": new_items})


STATUS_SCHEMA = {
    "description": "Report android-wake plugin status and count of unread mock-review feedback submissions.",
    "parameters": {
        "type": "object",
        "properties": {},
        "required": [],
    },
}

POLL_SCHEMA = {
    "description": "Poll for new mock-review feedback submissions (optionally filtered by review_id) and mark them seen.",
    "parameters": {
        "type": "object",
        "properties": {
            "review_id": {
                "type": "string",
                "description": "Optional mock-review id to filter by.",
            },
            "mark_seen": {
                "type": "boolean",
                "description": "Mark returned submissions as seen (default true).",
            },
        },
        "required": [],
    },
}


def register(ctx: Any) -> None:
    ctx.register_tool(
        name="android_wake_status",
        toolset="android-wake",
        schema=STATUS_SCHEMA,
        handler=handle_status,
        description=STATUS_SCHEMA["description"],
    )
    ctx.register_tool(
        name="android_wake_poll",
        toolset="android-wake",
        schema=POLL_SCHEMA,
        handler=handle_poll,
        description=POLL_SCHEMA["description"],
    )
