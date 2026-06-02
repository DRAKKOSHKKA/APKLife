"""Routes for schedule page and background refresh endpoints."""

from pathlib import Path

from flask import Blueprint, jsonify, render_template, request, make_response

from services.metrics import snapshot
from services.schedule import force_refresh_context, load_schedule_context

bp_group = Blueprint("group", __name__)
LOG_PATH = Path("logs/app.log")


@bp_group.route("/")
def group_page():
    """Render group schedule page."""
    context = load_schedule_context(request.args)
    response = make_response(render_template("group.html", **context))

    # Сохраняем последнюю выбранную группу в куки на год
    if context.get("group_info"):
        group_name = context["group_info"].get("SearchString")
        if group_name:
            response.set_cookie("last_group", group_name, max_age=60 * 60 * 24 * 365)

    return response


@bp_group.route("/api/schedule", methods=["GET"])
def schedule_api():
    """Return raw schedule data as JSON."""
    context = load_schedule_context(request.args)
    # Schedule might be a complex object, we might need to serialize it
    # For now, let's just try returning the context
    return jsonify({
        "ok": bool(context.get("schedule")),
        "group_info": context.get("group_info"),
        "schedule": context.get("schedule"),
        "current_week": context.get("current_week"),
        "selected_week": context.get("selected_week"),
        "weeks": context.get("weeks")
    })


@bp_group.route("/api/calls", methods=["GET"])
def calls_api():
    """Return call schedule as JSON."""
    from services.calls import get_calls_context
    return jsonify(get_calls_context(request.args.get("test_time")))


@bp_group.route("/refresh", methods=["GET"])
def refresh_page():
    """Force refresh schedule from network and return rendered fragment for UI update."""
    context = force_refresh_context(request.args)
    html = render_template("partials/schedule_content.html", **context)

    # Получаем актуальное расписание звонков для JS
    from services.calls import get_calls_context
    calls = get_calls_context(request.args.get("test_time"))

    return jsonify(
        {
            "ok": bool(context.get("schedule")),
            "html": html,
            "message": context.get("schedule_message"),
            "source": context.get("schedule_source"),
            "cache_updated_at": context.get("cache_updated_at"),
            "error": context.get("error"),
            "offline": context.get("offline"),
            "cache_state": context.get("cache_state"),
            "metrics": context.get("metrics"),
            "next_item_start_iso": calls.get("next_item", {}).get("start_iso") if calls.get("next_item") else None
        }
    )


@bp_group.route("/metrics", methods=["GET"])
def metrics_page():
    """Return current in-memory metrics for DEV mode."""
    return jsonify(snapshot())


@bp_group.route("/logs", methods=["GET"])
def logs_page():
    """Return tail of application logs for DEV mode."""
    if not LOG_PATH.exists():
        return jsonify({"lines": []})

    lines = LOG_PATH.read_text(encoding="utf-8", errors="ignore").splitlines()[-200:]
    return jsonify({"lines": lines})


@bp_group.route("/clear_cache", methods=["POST"])
def clear_cache_endpoint():
    """Purge server-side schedule cache."""
    from services.cache_store import clear_all_cache
    clear_all_cache()
    return jsonify({"ok": True, "message": "Cache purged successfully"})


@bp_group.route("/reset_metrics", methods=["POST"])
def reset_metrics_endpoint():
    """Reset in-memory server metrics."""
    from services.metrics import reset_metrics
    reset_metrics()
    return jsonify({"ok": True, "message": "Metrics reset successfully"})


@bp_group.route("/cache_raw", methods=["GET"])
def get_cache_raw():
    """Return raw cache data for debugging."""
    from services.cache_store import read_cache_data
    return jsonify(read_cache_data())
