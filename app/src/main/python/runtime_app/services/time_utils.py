"""
Утилиты для работы со временем и механизмом симуляции (Time Mocking).
Позволяет приложению работать в "фиктивном" времени для тестирования расписаний.
"""

from __future__ import annotations

import datetime
from datetime import timezone, timedelta
from flask import request


def get_now() -> datetime.datetime:
    """
    Возвращает текущее время с учетом возможного смещения (time_offset).
    Если в URL передан параметр time_offset (в секундах), время будет смещено.
    """
    # Базовое время по МСК (UTC+3)
    now_msk = datetime.datetime.now(timezone(timedelta(hours=3)))

    # Пытаемся получить смещение из параметров запроса Flask
    try:
        # Мы используем request_stack или context, если вызываем внутри запроса
        offset = request.args.get("time_offset", type=int)
        if offset is not None:
            return now_msk + timedelta(seconds=offset)
    except Exception:
        # Если вызов вне контекста запроса (например, в тестах или при запуске)
        pass

    # Обратная совместимость со статичным test_time
    try:
        test_time = request.args.get("test_time")
        if test_time:
            h, m = map(int, test_time.split(":"))
            return now_msk.replace(hour=h, minute=m, second=0, microsecond=0)
    except Exception:
        pass

    return now_msk


def get_time_offset() -> int:
    """Возвращает текущее активное смещение времени в секундах."""
    try:
        return request.args.get("time_offset", 0, type=int)
    except Exception:
        return 0
