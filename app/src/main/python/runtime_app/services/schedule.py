"""
Модуль для построения контекста расписания для шаблонов UI и API-эндпоинтов.

Этот модуль отвечает за подготовку и форматирование данных, которые передаются
в HTML-шаблоны или возвращаются в формате JSON при асинхронных запросах.
Он координирует работу с кэшем, проверку интернет-соединения и поиск информации о группах.
Подходит для Junior: здесь реализована простая и понятная логика построения контекста.
"""

from __future__ import annotations

import datetime
from datetime import timezone, timedelta
from typing import Any

from services.cache_store import build_cache_key, get_schedule_cache
from services.exceptions import ScheduleError
from services.i18n import tr
from services.metrics import snapshot
from services.runtime_state import mark_error, mark_success
from services.calls import WEEKDAY_SCHEDULE, SATURDAY_SCHEDULE
from services.utils_schedule import (
    cache_state_for,
    fetch_network_schedule,
    get_academic_week_number,
    get_cached_entity_info,
    get_current_week,
    get_group_info,
    get_schedule,
    internet_available,
)
from services.mock_service import get_mock_schedule
from services.time_utils import get_now
from services.gist_service import get_call_schedule


def build_base_context() -> dict[str, Any]:
    """
    Создает базовый словарь контекста с дефолтными значениями.

    Зачем это нужно?
    В Flask и Jinja2 очень легко получить ошибку KeyError (когда шаблон пытается обратиться
    к переменной, которой нет в контексте). Чтобы этого не происходило, мы заранее объявляем
    все возможные переменные со значением None или пустыми структурами.
    Это гарантирует надежность рендеринга страниц.
    """
    return {
        "group_info": None,  # Метаданные выбранной группы (ID, имя, тип)
        "schedule": {},  # Расписание занятий по дням недели
        "days_list": [],  # Список доступных дней в текущей неделе
        "prev_week_id": None,  # ID предыдущей недели для пагинации
        "next_week_id": None,  # ID следующей недели для пагинации
        "active_day": None,  # Активный (выбранный) день для отображения
        "week_id": None,  # ID текущей недели
        "week_number_display": None,  # Отображаемый учебный номер недели (например, 19)
        "error": None,  # Описание возникшей ошибки (если есть)
        "corrected_name": None,  # Исправленное имя группы при автодополнении
        "no_lessons_week": True,  # Флаг: пустая ли неделя (нет ли вообще занятий)
        "schedule_source": None,  # Источник расписания: 'cache' или 'network'
        "schedule_message": None,  # Статусное сообщение для пользователя
        "cache_updated_at": None,  # Время последнего обновления кэша
        "offline": False,  # Флаг: находится ли приложение в оффлайне
        "cache_state": "missing",  # Статус кэша для DEV-панели ('hot' или 'empty')
        "cache_history": [],  # История кэширования группы для отладки
        "warning": None,  # Предупреждения (например, устаревший кэш при ошибке сети)
        "error_type": None,  # Тип технической ошибки для логов
        "metrics": {},  # Системные метрики для DEV-панели
        "global_notice": None, # Глобальное объявление (из Gist)
    }


def detect_active_day(schedule: dict[str, Any], day_param: str | None) -> str | None:
    """
    Автоматически определяет активный день недели для отображения.

    Как работает алгоритм:
    1. Если пользователь явно передал день во входных параметрах (day_param), мы ищем
       день в расписании, который начинается с этой строки (например, "Вт").
    2. Если параметр не передан, мы берем сегодняшний системный день недели с помощью
       datetime.datetime.now().weekday() и преобразуем его в короткий русский формат ("Пн", "Вт").
    3. Если сегодняшний день есть в расписании, мы делаем его активным.
    4. Если сегодня воскресенье или дня нет в расписании, мы просто возвращаем первый доступный
       день из расписания (например, Понедельник).
    """
    if not schedule:
        return None

    # Шаг 1: Проверяем явный запрос дня от пользователя
    if day_param:
        for day in schedule.keys():
            if day.startswith(day_param):
                return day

    # Шаг 2: Вычисляем текущий день недели на сервере
    now_msk = get_now()
    weekday = now_msk.weekday()
    ru_days = ["Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"]
    ru_days_full = ["Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье"]
    today = ru_days[weekday]
    today_full = ru_days_full[weekday]

    # Шаг 3: Проверяем, есть ли сегодня занятия
    for day in schedule.keys():
        # Очищаем от лишних пробелов и скрытых символов
        clean_day = day.strip().replace('\xa0', ' ')
        if clean_day.startswith(today) or clean_day.startswith(today_full):
            return day

    # Шаг 3.1: Если сегодня выходной (Воскресенье) или занятий на сегодня нет,
    # ищем ближайший следующий день в списке ключей.
    if weekday == 6: # Воскресенье
        for day in schedule.keys():
            if day.startswith("Пн") or day.startswith("Понедельник"):
                return day

    # Шаг 4: Возвращаем первый день из списка (обычно Понедельник)
    return next(iter(schedule))


def mark_current_lessons(schedule: dict[str, Any], active_day: str | None, week_id: int | None = None, test_time: str | None = None):
    """
    Помечает уроки, которые идут в данный момент (МСК).
    Поддерживает параметр test_time в формате 'ЧЧ:ММ' для отладки.
    """
    if not active_day or not schedule.get(active_day):
        return

    # MSK is UTC+3 (with Mock support)
    now_msk = get_now()

    current_time_minutes = now_msk.hour * 60 + now_msk.minute

    # Проверяем, совпадает ли активный день с сегодняшним (по МСК)
    weekday = now_msk.weekday()
    ru_days = ["Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"]
    ru_days_full = ["Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье"]
    today_short = ru_days[weekday]
    today_full = ru_days_full[weekday]

    # Если мы не в режиме тестирования, то подсвечиваем только на текущей неделе и только сегодня
    current_week = get_current_week()
    if not test_time and (week_id != current_week or not (active_day.startswith(today_short) or active_day.startswith(today_full))):
        return

    is_sat = "Суббота" in active_day or "Сб" in active_day

    # --- ИНТЕГРАЦИЯ КАСТОМНЫХ ЗВОНКОВ ---
    # Пытаемся получить переопределенное расписание из Gist для даты этого дня
    custom_calls = None
    try:
        # Извлекаем дату из строки дня (например "Пн 25.05.2026" или "25.05.2026")
        # Формат даты в ключе Gist: "ДД.ММ.ГГГГ"
        parts = active_day.split(" ")
        date_str = parts[-1] if len(parts) > 1 else active_day

        global_schedules = get_call_schedule()
        custom_content = global_schedules.get(date_str)

        if custom_content:
            new_schedule = []
            lines = [l.strip() for l in custom_content.split("\n") if l.strip()]
            for i, line in enumerate(lines):
                p = line.split("-")
                if len(p) == 2:
                    new_schedule.append(('lesson', i + 1, p[0].strip(), p[1].strip()))
            if new_schedule:
                custom_calls = new_schedule
    except Exception as e:
        print(f"Error integrating custom calls into lessons: {e}")

    current_calls = custom_calls if custom_calls else (SATURDAY_SCHEDULE if is_sat else WEEKDAY_SCHEDULE)
    # ----------------------------------

    # Извлекаем только уроки
    lesson_calls = [c for c in current_calls if c[0] == 'lesson']

    for idx, lesson_list in enumerate(schedule[active_day]):
        # Получаем время для текущей пары по индексу
        if idx < len(lesson_calls):
            _, _, start, end = lesson_calls[idx]
            sh, sm = map(int, start.split(":"))
            eh, em = map(int, end.split(":"))
            start_m = sh * 60 + sm
            end_m = eh * 60 + em

            is_current_period = start_m <= current_time_minutes < end_m

            for lesson in lesson_list:
                if is_current_period:
                    lesson["is_current"] = True
                # Обновляем время в самом объекте урока, чтобы в шаблоне было проще
                lesson["time"] = f"{start}-{end}"


def _resolve_entity(group_name: str):
    """
    Вспомогательная функция для разрешения имени группы в метаданные.

    Сначала мы ищем подходящую группу в локальном кэше (Cache-first!).
    Это позволяет приложению открывать расписание МГНОВЕННО без ожидания сети.
    Если в кэше ничего нет, тогда идем в интернет через get_group_info.
    """
    # 1. Сначала проверяем локальный кэш
    cached_entity = get_cached_entity_info(group_name)
    if cached_entity:
        return cached_entity, cached_entity.get("SearchString")

    # 2. Только если в кэше пусто — идем в сеть (может занять время)
    entity_info, corrected_name = get_group_info(group_name)
    if entity_info:
        return entity_info, corrected_name

    return None, None


def _with_cache_state(context: dict[str, Any], week_id: int, entity_info: dict[str, object] | None):
    """
    Обогащает контекст данными о состоянии кэша для DEV-панели.

    Показывает Junior-разработчикам и администраторам, загружено ли расписание из горячего кэша
    и выводит историю последних обновлений (до 5 последних записей).
    """
    if not entity_info:
        return context
    key = build_cache_key(entity_info["SearchId"], week_id)
    cache_entry = get_schedule_cache(key)
    if cache_entry:
        context["cache_state"] = cache_state_for(entity_info, week_id)
        context["cache_history"] = list(reversed(cache_entry.get("history", [])[-5:]))
    else:
        context["cache_state"] = "missing"
        context["cache_history"] = []
    return context


def _inject_custom_lesson(schedule: dict[str, Any], active_day: str | None, args: dict[str, Any]):
    """
    Внедряет кастомный урок в расписание для тестирования UI.
    Параметры из args: inject_period, inject_subject, inject_teacher, inject_room
    """
    try:
        period_idx = args.get("inject_period", type=int)
        subject = args.get("inject_subject")

        if not period_idx or not subject or not active_day:
            return

        teacher = args.get("inject_teacher", "")
        room = args.get("inject_room", "")

        is_sat = "Суббота" in active_day or "Сб" in active_day
        current_calls = SATURDAY_SCHEDULE if is_sat else WEEKDAY_SCHEDULE
        lesson_calls = [c for c in current_calls if c[0] == 'lesson']

        if period_idx > len(lesson_calls):
            # Если номер пары больше, чем есть в звонках, используем последний доступный слот или дефолт
            start, end = "00:00", "00:00"
        else:
            _, _, start, end = lesson_calls[period_idx - 1]

        custom_lesson = {
            "time": f"{start}-{end}",
            "subject": subject,
            "teacher": teacher,
            "room": room,
            "group": "DEV_GROUP",
            "is_custom": True # Флаг для выделения в UI если нужно
        }

        # Инициализируем день если он пустой
        if active_day not in schedule:
            schedule[active_day] = []

        day_lessons = schedule[active_day]

        # Расширяем список пар до нужного индекса
        while len(day_lessons) < period_idx:
            day_lessons.append([{"time": None, "subject": None, "teacher": None, "room": None, "group": None}])

        # Вставляем урок (заменяем или добавляем в список если там уже что-то есть)
        # Если в слоте пустой урок, заменяем его. Если реальный - добавляем в список (multiple lesson)
        target_slot = day_lessons[period_idx - 1]
        if len(target_slot) == 1 and not target_slot[0].get("subject"):
            day_lessons[period_idx - 1] = [custom_lesson]
        else:
            day_lessons[period_idx - 1].append(custom_lesson)

    except Exception as e:
        mark_error(f"Injection failed: {str(e)}")


def load_schedule_context(args):
    """
    Основная функция загрузки контекста расписания (Cache-first стратегия).

    Этот метод используется при обычном посещении страницы группы:
    1. Парсит входные параметры (имя группы, ID недели, день).
    2. Разрешает группу в метаданные.
    3. Запрашивает расписание: сначала из локального кэша, и только если кэша нет — идет в сеть.
    4. Фильтрует расписание под один активный день (если день выбран).
    5. Заполняет контекст метриками и оффлайн-статусом.
    """
    context = build_base_context()

    group_name = (args.get("group_name") or "").strip()
    week_id = args.get("week_id", type=int)
    day = args.get("day")

    active_week_id = week_id or get_current_week()
    context["week_id"] = active_week_id
    context["week_number_display"] = get_academic_week_number(active_week_id)

    # Проверяем обязательность имени группы
    if not group_name:
        context["error"] = tr("group_required")
        return context

    # Разрешаем группу в метаданные
    entity_info, corrected_name = _resolve_entity(group_name)

    # MOCK DATA INJECTION
    mock_mode = args.get("mock_data")
    if mock_mode and mock_mode != "none":
        mock_schedule = get_mock_schedule(mock_mode)
        if isinstance(mock_schedule, str):  # Broken JSON test
             context["error"] = "MOCK_ERROR: Broken JSON detected"
             return context

        schedule = {day_name: [mock_schedule["days"][0]["Lessons"]] for day_name in ["Пн", "Вт", "Ср", "Чт", "Пт", "Сб"]}
        active_day = detect_active_day(schedule, day)
        mark_current_lessons(schedule, active_day, active_week_id, args.get("test_time"))

        # Внедрение кастомного урока (Feature: Dev Injection)
        if args.get("inject_subject"):
            _inject_custom_lesson(schedule, active_day, args)

        if active_day:
            schedule = {active_day: schedule[active_day]}

        context.update({
            "group_info": {"SearchString": mock_schedule["group_name"], "SearchId": "MOCK_ID", "Type": "Student"},
            "schedule": schedule,
            "days_list": ["Пн 01.01", "Вт 02.01", "Ср 03.01", "Чт 04.01", "Пт 05.01", "Сб 06.01"],
            "prev_week_id": active_week_id - 1,
            "next_week_id": active_week_id + 1,
            "active_day": active_day,
            "schedule_source": "mock",
            "schedule_message": f"MOCK MODE: {mock_mode}",
            "metrics": snapshot(),
            "test_time": args.get("test_time"),
        })
        return context

    if not entity_info:
        context["error"] = tr("group_not_found", name=group_name)
        return context

    # Запрашиваем расписание по Cache-first стратегии
    force_refresh = args.get("force_refresh") == "1"
    schedule, days_list, prev_week, next_week, source_meta = get_schedule(
        week_id or get_current_week(),
        entity_info,
        prefer_cache=not force_refresh,
    )

    # Определяем активный день и оставляем в расписании только его (для чистой верстки)
    active_day = detect_active_day(schedule, day)

    # Помечаем текущие уроки (Feature: Lesson Highlighting)
    mark_current_lessons(schedule, active_day, week_id, args.get("test_time"))

    # Внедрение кастомного урока (Feature: Dev Injection)
    if args.get("inject_subject"):
        _inject_custom_lesson(schedule, active_day, args)

    if active_day:
        schedule = {active_day: schedule[active_day]}

    # Группировка пустых пар
    if schedule and active_day and schedule.get(active_day):
        raw_lessons = schedule[active_day]
        grouped_lessons = []
        current_empty_group = None

        for idx, lesson_list in enumerate(raw_lessons):
            period_index = idx + 1
            is_empty = not (lesson_list and lesson_list[0].get("subject"))

            if is_empty:
                if current_empty_group is None:
                    current_empty_group = {
                        "type": "empty_group",
                        "start_index": period_index,
                        "end_index": period_index,
                        "lessons": lesson_list
                    }
                else:
                    current_empty_group["end_index"] = period_index
            else:
                if current_empty_group:
                    grouped_lessons.append(current_empty_group)
                    current_empty_group = None
                grouped_lessons.append({
                    "type": "lesson",
                    "index": period_index,
                    "lessons": lesson_list
                })

        if current_empty_group:
            grouped_lessons.append(current_empty_group)

        schedule[active_day] = grouped_lessons

    # Заполняем контекст результатами
    context.update(
        {
            "group_info": entity_info,
            "schedule": schedule,
            "days_list": days_list,
            "prev_week_id": prev_week,
            "next_week_id": next_week,
            "active_day": active_day,
            "corrected_name": corrected_name,
            "no_lessons_week": not bool(schedule),
            "schedule_source": source_meta.get("source"),
            "schedule_message": source_meta.get("message"),
            "cache_updated_at": source_meta.get("cache_updated_at"),
            "offline": source_meta.get("source") == "cache", # Отключена активная проверка интернета при загрузке кэша
            "warning": source_meta.get("warning"),
            "error_type": source_meta.get("error_type"),
            "metrics": snapshot(),
            "test_time": args.get("test_time"),
        }
    )

    # Внедряем глобальное объявление если оно есть для этой даты
    if active_day:
        # Извлекаем дату из строки дня (например "Пн 25.05" -> "25.05.2026")
        try:
            date_part = active_day.split(" ")[1] # "25.05"
            full_date = f"{date_part}.{get_now().year}" # Упрощенно
            global_data = get_call_schedule()
            context["global_notice"] = global_data.get(full_date)
        except:
            pass

    context = _with_cache_state(context, week_id or get_current_week(), entity_info)

    # Логируем успешность выполнения операции для метрик рантайма
    if not schedule:
        context["error"] = source_meta.get("message")
        mark_error(str(source_meta.get("message")))
    else:
        mark_success()
    return context



def force_refresh_context(args):
    """
    Принудительное обновление контекста расписания из сети (Network-only стратегия).

    Вызывается при клике на кнопку 'Обновить расписание' или при фоновом обновлении:
    1. Игнорирует кэш и напрямую запрашивает свежие данные с сайта колледжа.
    2. В случае успеха — обновляет локальный кэш.
    3. Если сеть лежит — плавно откатывается на имеющийся кэш, сообщая пользователю предупреждение.
    """
    group_name = (args.get("group_name") or "").strip()
    week_id = args.get("week_id", type=int) or get_current_week()

    if not group_name:
        return build_base_context() | {"error": tr("group_required")}

    entity_info, corrected_name = _resolve_entity(group_name)
    if not entity_info:
        return build_base_context() | {"error": tr("group_not_found", name=group_name)}

    try:
        # Пытаемся получить свежие данные напрямую из сети
        schedule, days_list, prev_week, next_week, source_meta = fetch_network_schedule(
            week_id, entity_info
        )
    except ScheduleError:
        # Сеть лежит — плавно откатываемся на кэш
        schedule, days_list, prev_week, next_week, source_meta = get_schedule(
            week_id, entity_info, prefer_cache=True
        )

    active_day = detect_active_day(schedule, args.get("day"))

    # Помечаем текущие уроки (Feature: Lesson Highlighting)
    mark_current_lessons(schedule, active_day, week_id, args.get("test_time"))

    # Внедрение кастомного урока (Feature: Dev Injection)
    if args.get("inject_subject"):
        _inject_custom_lesson(schedule, active_day, args)

    if active_day:
        schedule = {active_day: schedule[active_day]}

    # Группировка пустых пар
    if schedule and active_day and schedule.get(active_day):
        raw_lessons = schedule[active_day]
        grouped_lessons = []
        current_empty_group = None

        for idx, lesson_list in enumerate(raw_lessons):
            period_index = idx + 1
            is_empty = not (lesson_list and lesson_list[0].get("subject"))

            if is_empty:
                if current_empty_group is None:
                    current_empty_group = {
                        "type": "empty_group",
                        "start_index": period_index,
                        "end_index": period_index,
                        "lessons": lesson_list
                    }
                else:
                    current_empty_group["end_index"] = period_index
            else:
                if current_empty_group:
                    grouped_lessons.append(current_empty_group)
                    current_empty_group = None
                grouped_lessons.append({
                    "type": "lesson",
                    "index": period_index,
                    "lessons": lesson_list
                })

        if current_empty_group:
            grouped_lessons.append(current_empty_group)

        schedule[active_day] = grouped_lessons

    context = build_base_context()
    context.update(
        {
            "group_info": entity_info,
            "schedule": schedule,
            "days_list": days_list,
            "prev_week_id": prev_week,
            "next_week_id": next_week,
            "active_day": active_day,
            "corrected_name": corrected_name,
            "no_lessons_week": not bool(schedule),
            "week_id": week_id,
            "week_number_display": get_academic_week_number(week_id),
            "schedule_source": source_meta.get("source"),
            "schedule_message": source_meta.get("message"),
            "cache_updated_at": source_meta.get("cache_updated_at"),
            "warning": source_meta.get("warning"),
            "error_type": source_meta.get("error_type"),
            "error": source_meta.get("message") if not schedule else None,
            "offline": False, # Не проверяем сеть при загрузке из кэша
            "metrics": snapshot(),
            "test_time": args.get("test_time"),
        }
    )
    context = _with_cache_state(context, week_id, entity_info)
    if schedule:
        mark_success()
    else:
        mark_error(str(context.get("error")))
    return context
