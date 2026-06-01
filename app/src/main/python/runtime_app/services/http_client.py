"""HTTP client with retries, timeouts and domain-level exception mapping."""

from __future__ import annotations

from typing import Any

import requests
from requests.adapters import HTTPAdapter
from urllib3.util.retry import Retry
import threading
from datetime import datetime, timedelta

from services.config import settings
from services.exceptions import ScheduleFetchError
from services.logging_config import get_logger

logger = get_logger(__name__)

# Глобальное состояние сети для быстрой проверки
_NETWORK_STATUS = {
    "is_offline": False,
    "offline_until": datetime.min,
    "lock": threading.Lock()
}

def mark_offline(seconds=30):
    with _NETWORK_STATUS["lock"]:
        _NETWORK_STATUS["is_offline"] = True
        _NETWORK_STATUS["offline_until"] = datetime.now() + timedelta(seconds=seconds)

def is_probably_offline():
    with _NETWORK_STATUS["lock"]:
        if not _NETWORK_STATUS["is_offline"]:
            return False
        if datetime.now() > _NETWORK_STATUS["offline_until"]:
            _NETWORK_STATUS["is_offline"] = False
            return False
        return True

class HttpClient:
    """Wrapper around requests.Session with retry policy and offline awareness."""

    def __init__(self) -> None:
        self.session = requests.Session()
        # Disable proxy lookup which can hang on Android when offline
        self.session.trust_env = False

        retries = Retry(
            total=settings.retry_total,
            connect=settings.retry_total,
            read=settings.retry_total,
            backoff_factor=settings.retry_backoff,
            status_forcelist=(429, 500, 502, 503, 504),
            allowed_methods=("GET", "HEAD"),
        )
        adapter = HTTPAdapter(max_retries=retries)
        self.session.mount("http://", adapter)
        self.session.mount("https://", adapter)

    def _check_offline(self, url: str):
        if is_probably_offline():
            logger.info("http_skip_offline url=%s", url)
            raise ScheduleFetchError(f"Skipping request due to probable offline status: {url}")

    def get_text(
        self,
        url: str,
        *,
        params: dict[str, Any] | None = None,
        headers: dict[str, str] | None = None,
        timeout: tuple[int, int] | None = None,
    ) -> str:
        """GET URL and return response text."""
        self._check_offline(url)
        try:
            response = self.session.get(
                url,
                params=params,
                headers=headers,
                timeout=timeout
                or (settings.connect_timeout_seconds, settings.read_timeout_seconds),
            )
            response.raise_for_status()
            response.encoding = "utf-8"
            logger.info("http_get_success url=%s status=%s", response.url, response.status_code)
            return str(response.text)
        except (requests.ConnectTimeout, requests.ConnectionError) as exc:
            mark_offline()
            logger.warning("http_get_conn_failed url=%s reason=%s", url, exc)
            raise ScheduleFetchError(f"Connection failed for {url}") from exc
        except requests.RequestException as exc:
            logger.warning("http_get_failed url=%s reason=%s", url, exc)
            raise ScheduleFetchError(f"Network request failed for {url}") from exc

    def get_json(
        self,
        url: str,
        *,
        params: dict[str, Any] | None = None,
        headers: dict[str, str] | None = None,
        timeout: tuple[int, int] | None = None,
    ) -> Any:
        """GET URL and return JSON payload."""
        self._check_offline(url)
        try:
            response = self.session.get(
                url,
                params=params,
                headers=headers,
                timeout=timeout
                or (settings.connect_timeout_seconds, settings.read_timeout_seconds),
            )
            response.raise_for_status()
            logger.info(
                "http_get_json_success url=%s status=%s", response.url, response.status_code
            )
            return response.json()
        except (requests.ConnectTimeout, requests.ConnectionError) as exc:
            mark_offline()
            raise ScheduleFetchError(f"Connection failed for {url}") from exc
        except requests.RequestException as exc:
            logger.warning("http_get_json_failed url=%s reason=%s", url, exc)
            raise ScheduleFetchError(f"Network request failed for {url}") from exc
        except ValueError as exc:
            logger.warning("http_json_decode_failed url=%s", url)
            raise ScheduleFetchError(f"Invalid JSON from {url}") from exc

    def get_json_with_meta(
        self,
        url: str,
        *,
        params: dict[str, Any] | None = None,
        headers: dict[str, str] | None = None,
        timeout: tuple[int, int] | None = None,
        allow_statuses: tuple[int, ...] = (304,),
    ) -> tuple[int, Any | None, dict[str, str]]:
        """GET URL and return (status, payload, headers), tolerating selected statuses."""
        self._check_offline(url)
        try:
            response = self.session.get(
                url,
                params=params,
                headers=headers,
                timeout=timeout
                or (settings.connect_timeout_seconds, settings.read_timeout_seconds),
            )
            status_code = response.status_code
            headers_out = dict(response.headers)

            if status_code in allow_statuses:
                logger.info(
                    "http_get_json_not_modified url=%s status=%s", response.url, status_code
                )
                return status_code, None, headers_out

            if status_code >= 400:
                logger.warning(
                    "http_get_json_error_status url=%s status=%s", response.url, status_code
                )
                return status_code, None, headers_out

            payload: Any | None = response.json()
            logger.info("http_get_json_meta_success url=%s status=%s", response.url, status_code)
            return status_code, payload, headers_out
        except (requests.ConnectTimeout, requests.ConnectionError) as exc:
            mark_offline()
            raise ScheduleFetchError(f"Connection failed for {url}") from exc
        except requests.RequestException as exc:
            logger.warning("http_get_json_meta_failed url=%s reason=%s", url, exc)
            raise ScheduleFetchError(f"Network request failed for {url}") from exc
        except ValueError as exc:
            logger.warning("http_json_meta_decode_failed url=%s", url)
            raise ScheduleFetchError(f"Invalid JSON from {url}") from exc


http_client = HttpClient()
