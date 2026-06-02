"""Flask application entrypoint with global context and error handlers."""

from __future__ import annotations

from datetime import datetime, timezone, timedelta
from flask import Flask, render_template, request
from werkzeug.exceptions import HTTPException

from routes.group import bp_group
from routes.main import bp_main
from services.config import settings
from services.i18n import current_lang, resolve_lang, tr
from services.logger import setup_logger
from services.metrics import snapshot
from services.version import get_version_status
from services.calls import get_calls_context
from services.time_utils import get_now, get_time_offset

logger = setup_logger(__name__)


def create_app() -> Flask:
    """Build Flask app instance and register routes/middleware."""
    app = Flask(__name__)
    app.jinja_env.add_extension('jinja2.ext.do')

    app.register_blueprint(bp_main)
    app.register_blueprint(bp_group, url_prefix="/group")

    @app.before_request
    def set_request_language() -> None:
        resolve_lang()

    @app.after_request
    def persist_language(response):
        lang = current_lang()
        if request.cookies.get("lang") != lang:
            response.set_cookie("lang", lang, max_age=60 * 60 * 24 * 365)
        return response

    @app.context_processor
    def inject_global_data():
        """Inject global status into all templates."""
        test_time = request.args.get("test_time")
        time_offset = get_time_offset()
        mock_data = request.args.get("mock_data")
        now_msk = get_now()
        ru_days = ["Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"]
        ru_days_full = ["Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье"]
        today_short = ru_days[now_msk.weekday()]
        today_full = ru_days_full[now_msk.weekday()]

        from services.http_client import is_probably_offline
        from services.utils_schedule import get_current_week
        version_info = get_version_status()
        is_offline = is_probably_offline()
        current_week_id = get_current_week()

        return {
            "version_status": version_info,
            "offline": is_offline,
            "cache_state": "unknown",
            "metrics": snapshot(),
            "t": tr,
            "lang": current_lang(),
            "supported_langs": ("ru",),
            "call_schedule": get_calls_context(test_time),
            "test_time": test_time,
            "time_offset": time_offset,
            "mock_data": mock_data,
            "today_short": today_short,
            "today_full": today_full,
            "now_msk": now_msk,
            "current_week_id": current_week_id
        }

    @app.errorhandler(Exception)
    def handle_exception(error):
        """Render user-friendly error pages for both HTTP and unexpected errors."""
        logger.exception("Unhandled exception: %s", error)

        if isinstance(error, HTTPException):
            return (
                render_template(
                    "errors/error.html",
                    code=error.code,
                    name=error.name,
                    description=error.description,
                ),
                error.code,
            )

        return (
            render_template(
                "errors/error.html",
                code=500,
                name="Internal Server Error",
                description=tr("unexpected_error"),
            ),
            500,
        )

    return app


if __name__ == "__main__":
    app = create_app()
    app.run(host=settings.host, port=settings.port, debug=settings.debug)
