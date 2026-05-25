"""Main landing page and diagnostics routes."""

from __future__ import annotations

from flask import Blueprint, jsonify, render_template, request, redirect, url_for

from services.cache_store import cache_size
from services.config import settings
from services.runtime_state import snapshot_state
from services.utils_schedule import get_current_day_name, get_current_week
from services.version import get_version_status
from services.auth_service import verify_code
from services.gist_service import get_call_schedule, update_call_schedule, delete_call_schedule

bp_main = Blueprint("main", __name__)


@bp_main.route("/")
def index():
    """Render search page or redirect to last group."""
    last_group = request.cookies.get("last_group")
    # Если есть кука с последней группой и мы не нажимали "назад" к поиску специально
    if last_group and request.args.get("select") != "1":
        return redirect(url_for("group.group_page", group_name=last_group, lang=request.cookies.get("lang", "ru")))

    return render_template(
        "index.html",
        current_week=get_current_week(),
        current_day_name=get_current_day_name(),
    )


@bp_main.route("/health")
def health():
    """Return health diagnostic payload."""
    state = snapshot_state()
    version_info = get_version_status()
    return jsonify(
        {
            "application_version": settings.app_version,
            "last_successful_update": state.get("last_successful_update"),
            "last_error_message": state.get("last_error"),
            "cache_size": cache_size(),
            "uptime_started_at": state.get("started_at"),
            "version_status": version_info
        }
    )

@bp_main.route("/version")
def version():
    """Return version update info."""
    return jsonify(get_version_status())

@bp_main.route("/auth/verify", methods=["POST"])
def auth_verify():
    """Проверка кода администратора."""
    data = request.get_json()
    code = data.get("code")
    ok, message = verify_code(code)
    if ok:
        return jsonify({"ok": True})
    return jsonify({"ok": False, "message": message}), 403

@bp_main.route("/admin/schedule", methods=["GET"])
def get_admin_schedule():
    """Получение расписания звонков."""
    date = request.args.get("date")
    data = get_call_schedule()
    if date:
        return jsonify({"content": data.get(date, "")})
    return jsonify(data)

@bp_main.route("/admin/schedule", methods=["POST"])
def post_admin_schedule():
    """Обновление расписания звонков."""
    try:
        data = request.get_json()
        print(f"DEBUG POST /admin/schedule: {data}")
        date = data.get("date")
        content = data.get("content")
        delete_mode = data.get("delete", False)

        if not date:
            return jsonify({"ok": False, "message": "Не указана дата"}), 400

        if delete_mode:
            if delete_call_schedule(date):
                return jsonify({"ok": True})
            return jsonify({"ok": False, "message": "Ошибка удаления из Gist"}), 500

        if content is None:
            return jsonify({"ok": False, "message": "Неверные данные"}), 400

        if update_call_schedule(date, content):
            return jsonify({"ok": True})
        return jsonify({"ok": False, "message": "Ошибка обновления Gist"}), 500
    except Exception as e:
        print(f"DEBUG POST ERROR: {e}")
        return jsonify({"ok": False, "message": str(e)}), 500
