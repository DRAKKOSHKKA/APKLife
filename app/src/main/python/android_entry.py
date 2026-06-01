"""
Android entrypoint: запускает локальный Flask-сервер внутри Chaquopy.

Этот модуль вызывается из Kotlin через Chaquopy API:
    val module = py.getModule("android_entry")
    module.callAttr("start_server")

Flask-сервер запускается в отдельном daemon-потоке на 127.0.0.1:5000,
после чего MainActivity подключается к нему через WebView.
"""

from __future__ import annotations

import os
import sys
import threading
from pathlib import Path

# Флаг защиты от повторного запуска сервера
_SERVER_STARTED = False
_LOCK = threading.Lock()


def _runtime_root() -> Path:
    """Вычисляет путь к копии Flask-приложения внутри APK."""
    return Path(__file__).resolve().parent / "runtime_app"


def start_server(app_version: str = "0.1.0", android_id: str = "unknown", gist_id: str = "", gist_token: str = "", files_dir: str = "") -> None:
    """
    Запускает Flask-сервер один раз в фоновом daemon-потоке.
    """
    global _SERVER_STARTED  # noqa: PLW0603

    with _LOCK:
        if _SERVER_STARTED:
            return

        # Прокидываем настройки в окружение
        os.environ["APP_VERSION"] = app_version
        os.environ["DEVICE_ID"] = android_id
        os.environ["GITHUB_GIST_ID"] = gist_id
        os.environ["GITHUB_TOKEN"] = gist_token

        if files_dir:
            os.environ["CACHE_DIR"] = os.path.join(files_dir, "cache")
            os.environ["LOGS_DIR"] = os.path.join(files_dir, "logs")
            os.environ["DATA_DIR"] = os.path.join(files_dir, "data")
            os.environ["FAILED_HTML_DIR"] = os.path.join(files_dir, "failed_html")

        runtime_root = _runtime_root()

        # Добавляем путь к нашему Flask-приложению
        sys.path.insert(0, str(runtime_root))

        # Устанавливаем рабочую директорию — Flask ищет templates/ и static/ здесь
        os.chdir(str(runtime_root))

        from app import create_app

        def run_flask():
            try:
                print("Starting Flask server on 0.0.0.0:5000...")
                app = create_app()
                app.run(
                    host="0.0.0.0",
                    port=5000,
                    debug=False,
                    use_reloader=False,
                    threaded=True,
                )
            except Exception as e:
                import traceback
                print(f"FLASK CRASHED: {e}")
                traceback.print_exc()

        thread = threading.Thread(
            target=run_flask,
            daemon=True,
        )
        thread.start()
        _SERVER_STARTED = True
