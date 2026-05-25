import hashlib
import os
import time
from .time_utils import get_now

# Секретная соль
SECRET_SALT = "6TL45AMU"

# Путь к файлу блокировки (будет лежать в папке приложения)
LOCK_FILE = "admin_lock.dat"
MAX_ATTEMPTS = 3
LOCKOUT_DURATION = 86400  # 24 часа в секундах

def get_failed_attempts():
    if not os.path.exists(LOCK_FILE):
        return 0, 0
    try:
        with open(LOCK_FILE, "r") as f:
            data = f.read().split(":")
            return int(data[0]), float(data[1])
    except:
        return 0, 0

def record_failure():
    attempts, last_time = get_failed_attempts()
    attempts += 1
    with open(LOCK_FILE, "w") as f:
        f.write(f"{attempts}:{time.time()}")

def reset_failures():
    if os.path.exists(LOCK_FILE):
        os.remove(LOCK_FILE)

def is_locked_out():
    attempts, last_time = get_failed_attempts()
    if attempts >= MAX_ATTEMPTS:
        if time.time() - last_time < LOCKOUT_DURATION:
            return True
        else:
            reset_failures()
    return False

def generate_admin_token() -> str:
    """
    Генерирует код на основе:
    1. Текущего часа
    2. SECRET_SALT
    """
    now = get_now()
    time_str = now.strftime("%Y-%m-%d-%H")

    # Формируем супер-хеш
    raw_str = f"{time_str}:{SECRET_SALT}"
    secure_hash = hashlib.sha256(raw_str.encode()).hexdigest()

    return secure_hash[:8].upper()

def verify_code(user_code: str) -> (bool, str):
    if is_locked_out():
        return False, "Система заблокирована на 24 часа. Слишком много попыток."

    if not user_code:
        return False, "Код не введен."

    expected = generate_admin_token()
    if user_code.upper() == expected:
        reset_failures()
        return True, "Успешно"

    record_failure()
    attempts, _ = get_failed_attempts()
    return False, f"Неверный код! Осталось попыток: {MAX_ATTEMPTS - attempts}"
