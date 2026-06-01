import requests
import json
import os
from pathlib import Path

from datetime import datetime, timedelta

import threading

FILENAME = "call_schedule.json"
CACHE_PATH = Path("cache") / "call_schedule_offline.json"

_MEM_CACHE = {
    "data": {},
    "expires_at": datetime.min,
    "is_updating": False,
    "lock": threading.Lock()
}
_CACHE_TTL = timedelta(minutes=15)

def _ensure_cache_dir():
    CACHE_PATH.parent.mkdir(parents=True, exist_ok=True)

def _read_local_cache() -> dict:
    if CACHE_PATH.exists():
        try:
            return json.loads(CACHE_PATH.read_text(encoding="utf-8"))
        except:
            pass
    return {}

def _write_local_cache(data: dict):
    _ensure_cache_dir()
    CACHE_PATH.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")

from services.http_client import http_client

def _bg_update_gist():
    """Background task to fetch gist without blocking."""
    gist_id = os.environ.get("GITHUB_GIST_ID", "")
    github_token = os.environ.get("GITHUB_TOKEN", "")
    if not gist_id:
        with _MEM_CACHE["lock"]:
            _MEM_CACHE["is_updating"] = False
        return

    url = f"https://api.github.com/gists/{gist_id}"
    headers = {"Accept": "application/vnd.github.v3+json"}
    if github_token:
        headers["Authorization"] = f"token {github_token}"

    try:
        # Используем http_client для учета оффлайн-статуса
        status, payload, _ = http_client.get_json_with_meta(url, headers=headers, timeout=(2, 5))

        if status == 200 and payload:
            file_data = payload.get("files", {}).get(FILENAME, {})
            content = file_data.get("content", "{}")
            remote_data = json.loads(content)

            _write_local_cache(remote_data)
            with _MEM_CACHE["lock"]:
                _MEM_CACHE["data"] = remote_data
                _MEM_CACHE["expires_at"] = datetime.now() + _CACHE_TTL
        else:
            with _MEM_CACHE["lock"]:
                _MEM_CACHE["expires_at"] = datetime.now() + timedelta(minutes=5)
    except Exception as e:
        print(f"Error fetching gist in background: {e}")
        with _MEM_CACHE["lock"]:
            _MEM_CACHE["expires_at"] = datetime.now() + timedelta(minutes=5)
    finally:
        with _MEM_CACHE["lock"]:
            _MEM_CACHE["is_updating"] = False

def get_call_schedule() -> dict:
    """Получает расписание звонков. Использует фоновое обновление для предотвращения фризов."""
    now = datetime.now()

    with _MEM_CACHE["lock"]:
        # Если данных вообще нет, пытаемся прочитать с диска (один раз)
        if not _MEM_CACHE["data"]:
            _MEM_CACHE["data"] = _read_local_cache()

        # Если данные просрочены и сейчас не обновляются - запускаем фон
        if now > _MEM_CACHE["expires_at"] and not _MEM_CACHE["is_updating"]:
            _MEM_CACHE["is_updating"] = True
            threading.Thread(target=_bg_update_gist, daemon=True).start()

        return _MEM_CACHE["data"]

def update_call_schedule(date_str: str, content: str) -> bool:
    """Обновляет или добавляет запись в расписание звонков в Gist."""
    gist_id = os.environ.get("GITHUB_GIST_ID", "")
    github_token = os.environ.get("GITHUB_TOKEN", "")

    # 1. Получаем текущие данные (из Gist или локально если оффлайн)
    current_data = get_call_schedule()

    # 2. Обновляем данные
    current_data[date_str] = content
    _write_local_cache(current_data)

    if not gist_id or not github_token:
        return False

    # 3. Отправляем обновление в Gist
    url = f"https://api.github.com/gists/{gist_id}"
    headers = {
        "Accept": "application/vnd.github.v3+json",
        "Authorization": f"token {github_token}",
        "Content-Type": "application/json"
    }

    payload = {
        "files": {
            FILENAME: {
                "content": json.dumps(current_data, ensure_ascii=False, indent=2)
            }
        }
    }

    try:
        response = requests.patch(url, headers=headers, json=payload, timeout=5)
        if response.status_code != 200:
            print(f"Gist update failed: {response.status_code} - {response.text}")
        return response.status_code == 200
    except Exception as e:
        print(f"Error updating gist: {e}")
        return False

def delete_call_schedule(date_str: str) -> bool:
    """Удаляет запись расписания звонков для конкретной даты."""
    gist_id = os.environ.get("GITHUB_GIST_ID", "")
    github_token = os.environ.get("GITHUB_TOKEN", "")

    current_data = get_call_schedule()
    if date_str in current_data:
        del current_data[date_str]
        _write_local_cache(current_data)
    else:
        return True

    if not gist_id or not github_token:
        return False

    url = f"https://api.github.com/gists/{gist_id}"
    headers = {
        "Accept": "application/vnd.github.v3+json",
        "Authorization": f"token {github_token}",
        "Content-Type": "application/json"
    }

    payload = {
        "files": {
            FILENAME: {
                "content": json.dumps(current_data, ensure_ascii=False, indent=2)
            }
        }
    }

    try:
        response = requests.patch(url, headers=headers, json=payload, timeout=5)
        return response.status_code == 200
    except Exception as e:
        print(f"Error deleting from gist: {e}")
        return False
