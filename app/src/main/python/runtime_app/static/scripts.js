/**
 * APKLife Frontend interactions:
 * Этот файл управляет всеми интерактивными элементами на стороне клиента:
 * 1. Открытие/закрытие модальных диалогов (Settings, Info).
 * 2. Переключение темной/светлой темы с сохранением в localStorage.
 * 3. Автодополнение (Suggestions) при поиске группы.
 * 4. PWA Service Worker для оффлайн режима.
 * 5. Асинхронное фоновое обновление и предзагрузка расписания.
 *
 * Специально для Junior: все функции подробно документированы!
 */

// Получаем ссылки на HTML-элементы диалоговых окон
const modalInfo = document.getElementById("modalInfo");
const modalSettings = document.getElementById("modalSettings");
const modalStatus = document.getElementById("modalStatus");
const modalUpdate = document.getElementById("modalUpdate");
const modalCalls = document.getElementById("modalCalls");
const modalDevAuth = document.getElementById("modalDevAuth");
const modalDevOptions = document.getElementById("modalDevOptions");

// Получаем кнопки для открытия/закрытия диалоговых окон
const openInfoBtn = document.getElementById("openModalInfo");
const closeInfoBtn = document.getElementById("closeModalInfo");
const openSettingsBtn = document.getElementById("openModalSettings");
const closeSettingsBtn = document.getElementById("closeModalSettings");
const openStatusBtn = document.getElementById("openModalStatus");
const closeStatusBtn = document.getElementById("closeModalStatus");
const closeUpdateBtn = document.getElementById("closeModalUpdate");
const openCallsBtns = document.querySelectorAll("#openModalCalls");
const closeModalCalls = document.getElementById("closeModalCalls");
const btnHideCalls = document.getElementById("btnHideCalls");
const offlineIndicator = document.getElementById("offline-indicator");

// DEV кнопки и поля
const openDevOptionsBtn = document.getElementById("openModalDevOptions");
const closeDevOptionsBtn = document.getElementById("closeModalDevOptions");
const btnVerifyDevCode = document.getElementById("btnVerifyDevCode");
const closeDevAuthBtn = document.getElementById("closeModalDevAuth");
const devCodeInput = document.getElementById("dev-code-input");
const btnDisableDevMode = document.getElementById("btnDisableDevMode");
const snackbar = document.getElementById("md3-snackbar");

// Ключ для хранения статуса режима разработчика в LocalStorage браузера
const DEV_KEY = "devMode";

/**
 * Функция обновления языка интерфейса.
 * Заменяет параметр "lang" в URL адресе страницы и перезагружает ее.
 */
function updateLanguage(lang) {
	localStorage.setItem("lang", lang);
	const url = new URL(window.location.href);
	url.searchParams.set("lang", lang);
	window.location.href = url.toString();
}

/**
 * Показывает компактное уведомление (Toast) в стиле Material Design 3.
 */
let toastTimeout = null;
function showToast(message, type = "default", iconClass = "bi-info-circle") {
    if (!snackbar) return;

    const textEl = snackbar.querySelector(".md3-snackbar-text");
    const iconEl = snackbar.querySelector(".md3-snackbar-icon i");

    if (textEl) textEl.textContent = message;
    if (iconEl) {
        iconEl.className = `bi ${iconClass}`;
    }

    // Снимаем старые типы
    snackbar.classList.remove("type-warning", "type-info");
    if (type !== "default") {
        snackbar.classList.add(`type-${type}`);
    }

    snackbar.classList.add("show");

    if (toastTimeout) clearTimeout(toastTimeout);

    // Автоматическое скрытие через 5 секунд (кроме критических ошибок)
    if (type !== "warning") {
        toastTimeout = setTimeout(() => {
            hideToast();
        }, 5000);
    }
}

function hideToast() {
    if (snackbar) snackbar.classList.remove("show");
}

/**
 * Показывает или скрывает плашку "Вы работаете без интернета" вверху страницы.
 * Теперь учитывает переключатель имитации оффлайна (Mock Offline Switch).
 */
let lastOfflineStatus = null;
function setOfflineIndicator(isOffline) {
	const mockOffline = document.getElementById("mockOfflineSwitch")?.checked;
    const finalOffline = !!(isOffline || mockOffline);

    if (finalOffline !== lastOfflineStatus) {
        if (finalOffline) {
            showToast("Вы работаете в оффлайн-режиме", "warning", "bi-wifi-off");
        } else if (lastOfflineStatus !== null) {
            // Если интернет появился - просто скрываем тост оффлайна или показываем успех
            if (snackbar && snackbar.classList.contains("type-warning")) {
                hideToast();
            }
            showToast("Соединение восстановлено", "default", "bi-wifi");
        }
        lastOfflineStatus = finalOffline;
    }

    // Обновляем текст в Bento-модалке, если она открыта
    const statusText = document.getElementById("status-network-text");
    const statusPulse = document.getElementById("status-network-pulse");
    if (statusText) statusText.textContent = finalOffline ? "Оффлайн" : "Онлайн";
    if (statusPulse) {
        statusPulse.className = finalOffline ? "status-pulse" : "status-pulse pulse-online";
        if (finalOffline) statusPulse.style.background = "var(--md3-error)";
    }
}

/**
 * Применяет режим разработчика.
 * Если режим активен: показывает пункт меню "DEV Опции".
 */
function applyDevModeState() {
	const enabled = localStorage.getItem(DEV_KEY) === "true";
    const devMenuItem = document.getElementById("dev-menu-item");

    if (devMenuItem) {
        devMenuItem.classList.toggle("d-none", !enabled);
    }

    // Интеграция панели администратора для Android
    updateAdminButton();

	return enabled;
}

/**
 * Интеграция кнопки администратора (для Android).
 * Появляется рядом с 3 точками, если включен режим разработчика.
 */
function updateAdminButton() {
    const enabled = localStorage.getItem(DEV_KEY) === "true";
    const actions = document.querySelector(".app-bar-actions");
    if (!actions) return;

    let adminBtn = document.getElementById("admin-panel-btn");

    if (enabled) {
        if (!adminBtn) {
            adminBtn = document.createElement("a");
            adminBtn.id = "admin-panel-btn";
            adminBtn.href = "#";
            adminBtn.className = "app-bar-action me-2";
            adminBtn.innerHTML = '<i class="bi bi-shield-lock"></i>';
            adminBtn.title = "Админ-панель";
            adminBtn.onclick = (e) => {
                e.preventDefault();
                if (window.AndroidBridge && window.AndroidBridge.showAdminMenu) {
                    window.AndroidBridge.showAdminMenu();
                } else {
                    console.log("Admin Panel clicked (Web/Debug)");
                }
            };
            // Вставляем перед 3 точками (dropdown)
            const dropdown = actions.querySelector(".dropdown");
            if (dropdown) {
                actions.insertBefore(adminBtn, dropdown);
            } else {
                actions.appendChild(adminBtn);
            }
        }
    } else {
        if (adminBtn) adminBtn.remove();
    }
}

/**
 * Активирует режим разработчика в LocalStorage.
 */
function enableDevMode() {
	localStorage.setItem(DEV_KEY, "true");
	applyDevModeState();
    alert("Режим разработчика активирован!");
}

/**
 * Отключает режим разработчика.
 */
function disableDevMode() {
    localStorage.removeItem(DEV_KEY);
    applyDevModeState();
    hideModal(modalDevOptions);
    alert("Режим разработчика отключен.");
}

/**
 * Загружает технические данные о состоянии сервера в DEV-панель.
 */
async function loadDevData() {
	if (localStorage.getItem(DEV_KEY) !== "true") return;
	const status = document.getElementById("dev-status");
	if (status) {
        try {
            const response = await fetch("/group/metrics");
            const metrics = await response.json();
            const state = {
                client: window.__SERVER_STATE__ || {},
                server_metrics: metrics,
                device: {
                    userAgent: navigator.userAgent,
                    platform: navigator.platform,
                    language: navigator.language,
                    cookiesEnabled: navigator.cookieEnabled
                }
            };
            status.textContent = JSON.stringify(state, null, 2);
        } catch (e) {
            status.textContent = "Error loading metrics: " + e.message;
        }
	}
}

/**
 * Подгружает системные логи с сервера для удобного дебага прямо в интерфейсе!
 */
async function loadLogs() {
	const logsEl = document.getElementById("dev-logs");
	if (!logsEl) return;
	try {
		const response = await fetch("/group/logs");
		const payload = await response.json();
		logsEl.textContent = (payload.lines || []).join("\n") || "no logs";
	} catch (error) {
		logsEl.textContent = `log error: ${error}`;
	}
}

/**
 * Универсальные функции для открытия и закрытия модальных диалогов (MD3 Dialogs).
 * Они также управляют классом 'active', чтобы подсветить активную вкладку в меню (активные пилюли).
 */
function showModal(modal, btnMobile) {
	if (!modal) return;
	modal.style.display = "block";
	if (btnMobile) btnMobile.classList.add("active");
    document.body.dataset.isModalOpen = "true";
}

/**
 * Закрывает модальное окно.
 */
function hideModal(modal, btnMobile) {
	if (!modal) return;
	modal.style.display = "none";
	if (btnMobile) btnMobile.classList.remove("active");
    document.body.dataset.isModalOpen = "false";
}

// Привязываем обработчики клика для открытия/закрытия диалога "О проекте"
if (openInfoBtn && modalInfo) {
	openInfoBtn.onclick = (event) => {
		event.preventDefault();
		showModal(modalInfo, openInfoBtn);
	};
}

if (closeInfoBtn && modalInfo) {
	closeInfoBtn.onclick = () => {
		hideModal(modalInfo, openInfoBtn);
	};
}

// Привязываем обработчики клика для открытия/закрытия диалога "Настройки"
if (openSettingsBtn && modalSettings) {
	openSettingsBtn.onclick = async (event) => {
		event.preventDefault();
		showModal(modalSettings, openSettingsBtn);
		await loadDevData();
	};
}

if (closeSettingsBtn && modalSettings) {
	closeSettingsBtn.onclick = () => {
		hideModal(modalSettings, openSettingsBtn);
	};
}

// Привязываем обработчики клика для открытия/закрытия диалога "Статус"
if (openStatusBtn && modalStatus) {
    openStatusBtn.onclick = (event) => {
        event.preventDefault();
        showModal(modalStatus, openStatusBtn);
    };
}

if (closeStatusBtn && modalStatus) {
    closeStatusBtn.onclick = () => {
        hideModal(modalStatus, openStatusBtn);
    };
}

if (closeUpdateBtn && modalUpdate) {
    closeUpdateBtn.onclick = () => {
        hideModal(modalUpdate);
    };
}

// Привязываем обработчики клика для открытия/закрытия диалога "Расписание звонков"
if (openCallsBtns && modalCalls) {
    openCallsBtns.forEach(btn => {
        btn.onclick = (event) => {
            event.preventDefault();
            showModal(modalCalls, btn);
        };
    });
}

if (closeModalCalls && modalCalls) {
    closeModalCalls.onclick = () => {
        hideModal(modalCalls);
    };
}

if (btnHideCalls && modalCalls) {
    btnHideCalls.onclick = () => {
        hideModal(modalCalls);
    };
}

// Привязываем DEV модалки
if (openDevOptionsBtn && modalDevOptions) {
    openDevOptionsBtn.onclick = async (event) => {
        event.preventDefault();
        showModal(modalDevOptions, openDevOptionsBtn);
        await loadDevData();
    };
}

if (closeDevOptionsBtn && modalDevOptions) {
    closeDevOptionsBtn.onclick = () => {
        hideModal(modalDevOptions, openDevOptionsBtn);
    };
}

if (btnVerifyDevCode && modalDevAuth && devCodeInput) {
    btnVerifyDevCode.onclick = async () => {
        const input = devCodeInput.value.trim();

        try {
            const response = await fetch("/auth/verify", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ code: input })
            });
            const result = await response.json();

            if (result.ok) {
                // Вместо немедленной активации запрашиваем биометрию у Android
                if (window.AndroidBridge && window.AndroidBridge.requestAdminAccess) {
                    window.AndroidBridge.requestAdminAccess();
                } else {
                    enableDevMode(); // Fallback для веба
                }
                hideModal(modalDevAuth);
                devCodeInput.value = "";
            } else {
                alert(result.message || "Неверный код доступа!");
                devCodeInput.classList.add("is-invalid");
                setTimeout(() => devCodeInput.classList.remove("is-invalid"), 500);
            }
        } catch (e) {
            alert("Ошибка связи с сервером проверки");
        }
    };
}

if (closeDevAuthBtn && modalDevAuth) {
    closeDevAuthBtn.onclick = () => {
        hideModal(modalDevAuth);
    };
}

if (btnDisableDevMode) {
    btnDisableDevMode.onclick = () => {
        if (confirm("Вы уверены, что хотите выйти из DEV режима?")) {
            disableDevMode();
        }
    };
}

// Закрытие модалок при клике на полупрозрачный фон снаружи диалога
window.addEventListener("click", (event) => {
	if (modalInfo && event.target === modalInfo) {
		hideModal(modalInfo, openInfoBtn);
	}
	if (modalSettings && event.target === modalSettings) {
		hideModal(modalSettings, openSettingsBtn);
	}
    if (modalStatus && event.target === modalStatus) {
        hideModal(modalStatus, openStatusBtn);
    }
    if (modalUpdate && event.target === modalUpdate) {
        hideModal(modalUpdate);
    }
    if (modalCalls && event.target === modalCalls) {
        hideModal(modalCalls);
    }
    if (modalDevOptions && event.target === modalDevOptions) {
        hideModal(modalDevOptions);
    }
});

/**
 * Проверка обновлений через GitHub API (через наш прокси-роут)
 */
async function checkUpdates() {
    try {
        const response = await fetch("/version");
        const data = await response.json();

        if (data.is_update_available) {
            const statusText = document.getElementById("update-status-text");
            if (statusText) statusText.textContent = data.status_text;
            showModal(modalUpdate);
        }
    } catch (error) {
        console.warn("Update check failed:", error);
    }
}

/**
 * Асинхронное фоновое обновление расписания.
 * Запрашивает актуальные данные у сервера в фоновом режиме, не мешая пользователю,
 * и мягко обновляет HTML-контент страницы, если данные изменились.
 */
async function refreshScheduleInBackground() {
	const scheduleContent = document.getElementById("schedule-content");
	if (!scheduleContent) return;

	const refreshUrl = scheduleContent.dataset.refreshUrl;
	if (!refreshUrl) return;

	try {
		const response = await fetch(refreshUrl, { method: "GET" });
		const payload = await response.json();
		if (payload?.ok && payload?.html) {
			// Обновляем разметку расписания без перезагрузки всей страницы!
			scheduleContent.innerHTML = payload.html;

			// Синхронизируем глобальные переменные состояния сервера
			window.__SERVER_STATE__ = {
				...(window.__SERVER_STATE__ || {}),
				offline: !!payload.offline,
				cacheState: payload.cache_state,
				metrics: payload.metrics,
                nextItemStartIso: payload.next_item_start_iso
			};
			setOfflineIndicator(!!payload.offline || !navigator.onLine);

            // Если пришло сервисное сообщение об актуальности - показываем его
            if (payload.message) {
                showToast(payload.message, "info", "bi-info-circle");
            }

            // Re-initialize timer if active item changed
            initCountdownTimer();
		}
	} catch (error) {
		console.warn("Background refresh skipped:", error);
	}
}

/**
 * Возвращает текущее время с учетом смещения (Mock Time).
 */
function getNow() {
    const realNow = new Date();
    const offset = (window.__SERVER_STATE__ && window.__SERVER_STATE__.timeOffset) || 0;
    if (offset === 0) return realNow;
    return new Date(realNow.getTime() + offset * 1000);
}

/**
 * Автоматический таймер обратного отсчета до конца пары или перемены.
 * Обновляется каждую секунду и отображает оставшееся время в MD3 стиле.
 */
let countdownInterval = null;

function initCountdownTimer() {
    if (countdownInterval) {
        clearInterval(countdownInterval);
        countdownInterval = null;
    }

    const mainTimerContainer = document.getElementById("countdown-timer");
    const mainDisplay = document.getElementById("timer-display");
    const modalDisplays = document.querySelectorAll(".modal-timer-display");

    // Получаем время окончания из любого доступного элемента
    let endIso = null;
    if (mainTimerContainer) endIso = mainTimerContainer.dataset.end;
    if (!endIso) {
        for (const d of modalDisplays) {
            if (d.dataset.end) {
                endIso = d.dataset.end;
                break;
            }
        }
    }

    // Если нет активного таймера, но есть время следующего события - ждем его
    if (!endIso) {
        const nextStartIso = window.__SERVER_STATE__ && window.__SERVER_STATE__.nextItemStartIso;
        if (nextStartIso) {
            const nextDate = new Date(nextStartIso);
            const checkNext = () => {
                const now = getNow();
                if (nextDate - now <= 0) {
                    clearInterval(countdownInterval);
                    refreshScheduleInBackground();
                }
            };
            countdownInterval = setInterval(checkNext, 1000);
        }
        return;
    }

    const endDate = new Date(endIso);

    const update = () => {
        const now = getNow();
        const diff = endDate - now;

        if (diff <= 0) {
            if (mainDisplay) mainDisplay.textContent = "00:00";
            modalDisplays.forEach(d => d.textContent = "Завершено");

            if (window.AndroidNotification) {
                window.AndroidNotification.clearNotification();
            }

            clearInterval(countdownInterval);
            // Когда таймер истек — инициируем фоновое обновление расписания
            // Уменьшаем задержку до 500мс для более быстрой реакции
            setTimeout(() => refreshScheduleInBackground(), 500);
            return;
        }

        const minutes = Math.floor(diff / 1000 / 60);
        const seconds = Math.floor((diff / 1000) % 60);

        const mStr = String(minutes).padStart(2, '0');
        const sStr = String(seconds).padStart(2, '0');
        const timeStr = `${mStr}:${sStr}`;

        if (mainDisplay) mainDisplay.textContent = timeStr;

        // --- УВЕДОМЛЕНИЕ ДЛЯ ANDROID ---
        if (window.AndroidNotification) {
            const badge = document.querySelector(".md3-timer-badge");
            if (badge) {
                let label = "Пара идет";
                if (badge.classList.contains("break-timer")) {
                    label = "Перемена";
                } else {
                    const currentLessonTitle = document.querySelector(".current-lesson .subject")?.textContent;
                    if (currentLessonTitle) label = currentLessonTitle.trim();
                }
                window.AndroidNotification.updateNotification(label, `Осталось ${timeStr}`);
            } else {
                // Если бейджа на странице нет - значит пары закончились или еще не начались
                window.AndroidNotification.clearNotification();
            }
        }
        // ------------------------------

        // Добавляем проверку, если нужно обновить имя пары
        const lessonNameEl = document.getElementById("lesson-name");
        if (lessonNameEl && window.__CURRENT_LESSON_NAME__) {
            lessonNameEl.textContent = window.__CURRENT_LESSON_NAME__;
        }

        modalDisplays.forEach(d => {
            d.textContent = `Осталось ${timeStr}`;
        });
    };

    update();
    countdownInterval = setInterval(update, 1000);
}

/**
 * Умный механизм предзагрузки соседних недель (Prefetching).
 * Когда пользователь заходит на текущую неделю, скрипт с задержкой в 1.2 секунды
 * отправляет фоновые запросы на предзагрузку предыдущей и следующей недель.
 * Сервер кэширует эти данные, поэтому при клике на стрелки переключение происходит МГНОВЕННО!
 */
async function prefetchNeighborWeeks() {
	const urlParams = new URLSearchParams(window.location.search);
	const groupName = urlParams.get("group_name");
	if (!groupName) return;

	let weekId = parseInt(urlParams.get("week_id"));
	if (isNaN(weekId)) {
		return;
	}

	const lang = urlParams.get("lang") || "ru";

	// Вычисляем URL соседних недель
	const prevUrl = `/group/refresh?group_name=${encodeURIComponent(groupName)}&week_id=${weekId - 1}&lang=${lang}`;
	const nextUrl = `/group/refresh?group_name=${encodeURIComponent(groupName)}&week_id=${weekId + 1}&lang=${lang}`;

	// Запускаем предзагрузку с задержкой, чтобы не нагружать канал при старте
	setTimeout(() => {
		void fetch(prevUrl).catch(() => {});
		void fetch(nextUrl).catch(() => {});
	}, 1200);
}

/**
 * Регистрация Service Worker для PWA-функционала.
 * Позволяет приложению открываться оффлайн, сохраняя структуру в кэш браузера.
 */
function registerServiceWorker() {
	if (!("serviceWorker" in navigator)) return;
	navigator.serviceWorker.register("/static/sw.js").catch((error) => {
		console.warn("Service worker registration failed:", error);
	});
}

/**
 * Секретная функция ("Пасхалка"): активация режима разработчика.
 * Если быстро кликнуть 10 раз по надписи внизу страницы Info, откроется DEV-режим!
 */
function setupDevModeUnlock() {
	const target = document.getElementById("dev-tap-target");
	if (!target) return;

	let taps = [];

	target.addEventListener("click", () => {
		const now = Date.now();
		taps = taps.filter((t) => now - t < 10000);
		taps.push(now);

		if (taps.length >= 10) {
            if (localStorage.getItem(DEV_KEY) === "true") {
                showModal(modalDevOptions);
            } else {
			    showModal(modalDevAuth);
            }
			taps = [];
		}
	});
}

/**
 * Обновляет индикатор активных режимов разработчика.
 */
function updateDevStatusIndicator() {
    const container = document.getElementById("dev-active-modes");
    const chipsWrap = document.getElementById("dev-mode-chips");
    if (!container || !chipsWrap) return;

    const urlParams = new URLSearchParams(window.location.search);
    const activeModes = [];

    // 1. Проверка DEV режима
    if (localStorage.getItem(DEV_KEY) === "true") {
        activeModes.push({ label: "DEV", icon: "bi-cpu-fill", class: "" });
    }

    // 2. Проверка смещения времени
    if (urlParams.has("time_offset") || urlParams.has("test_time")) {
        activeModes.push({ label: "MOCK TIME", icon: "bi-clock-history", class: "chip-info" });
    }

    // 3. Проверка MOCK данных
    if (urlParams.has("mock_data") && urlParams.get("mock_data") !== "none") {
        activeModes.push({ label: "MOCK DATA", icon: "bi-database-fill-exclamation", class: "chip-warning" });
    }

    // 4. Проверка внедрения предмета
    if (urlParams.has("inject_subject")) {
        activeModes.push({ label: "INJECTED", icon: "bi-plus-circle-fill", class: "chip-warning" });
    }

    // 5. Проверка флагов (через LocalStorage, так как они в debug.js)
    const flags = JSON.parse(localStorage.getItem("debug_flags") || "{}");
    if (flags.debugAnimations) {
        activeModes.push({ label: "SLOW-MO", icon: "bi-hourglass-split", class: "chip-info" });
    }
    if (flags.newUI) {
        activeModes.push({ label: "NEW UI", icon: "bi-palette", class: "chip-info" });
    }

    // 6. Проверка оверлея
    if (localStorage.getItem("debug_overlay") === "true") {
        activeModes.push({ label: "OVERLAY", icon: "bi-layers-half", class: "chip-info" });
    }

    if (activeModes.length > 0) {
        container.classList.remove("d-none");
        chipsWrap.innerHTML = activeModes.map(m => `
            <div class="dev-mode-chip ${m.class}">
                <i class="bi ${m.icon}"></i> ${m.label}
            </div>
        `).join("");
    } else {
        container.classList.add("d-none");
    }
}

/**
 * Главный инициализатор страницы. Запускается, когда DOM полностью загружен.
 */
document.addEventListener("DOMContentLoaded", () => {
    updateDevStatusIndicator();
	const groupInput = document.getElementById("group-input");
	const suggestionsContainer = document.getElementById("suggestions-container");
	const searchForm = document.getElementById("searchForm");
	const darkModeSwitch = document.getElementById("darkModeSwitch");
	const devModeSwitch = document.getElementById("devModeSwitch");
	const loadLogsBtn = document.getElementById("loadLogsBtn");
	const languageSelect = document.getElementById("languageSelect");
	
	// DEV-инструменты
	const clearDevCacheBtn = document.getElementById("clearDevCacheBtn");
	const mockOfflineSwitch = document.getElementById("mockOfflineSwitch");
	const pingDevServerBtn = document.getElementById("pingDevServerBtn");
	const pingResult = document.getElementById("ping-result");
	const pingDownloadServerBtn = document.getElementById("pingDownloadServerBtn");
	const downloadResult = document.getElementById("download-result");

	// Feature 5.1/5.2: Dev tools
	const testHighlightBtn = document.getElementById("testHighlightBtn");
	const testHighlightTime = document.getElementById("testHighlightTime");
	const advancedUpdateCheckBtn = document.getElementById("advancedUpdateCheckBtn");
	const advancedUpdateResult = document.getElementById("advanced-update-result");

	const body = document.body;
	let suggestions = [];

	// Проверяем и восстанавливаем сохраненный статус темной темы из LocalStorage
	const isDarkMode = localStorage.getItem("darkMode") === "true";
	body.classList.toggle("dark-mode", isDarkMode);
	if (darkModeSwitch) darkModeSwitch.checked = isDarkMode;

	// Слушатель переключения темной темы
	if (darkModeSwitch) {
		darkModeSwitch.addEventListener("change", function () {
			body.classList.toggle("dark-mode", this.checked);
			localStorage.setItem("darkMode", String(this.checked));
		});
	}

	// Слушатель включения DEV-режима
	if (devModeSwitch) {
		devModeSwitch.addEventListener("change", function () {
			localStorage.setItem(DEV_KEY, String(this.checked));
			applyDevModeState();
		});
	}

	// Кнопка подгрузки логов
	if (loadLogsBtn) {
		loadLogsBtn.addEventListener("click", () => {
            const logsEl = document.getElementById("dev-logs");
            logsEl.classList.remove("d-none");
			void loadLogs();
		});
	}

	// Выбор языка интерфейса
	if (languageSelect) {
		languageSelect.addEventListener("change", function () {
			updateLanguage(this.value);
		});
	}

	// 1. Очистка кэша
	if (clearDevCacheBtn) {
		clearDevCacheBtn.addEventListener("click", async () => {
			if (!confirm("Это очистит и локальный кэш браузера, и кэш на сервере. Продолжить?")) return;

            try {
                // Очистка на сервере
                const response = await fetch("/group/clear_cache", { method: "POST" });
                const result = await response.json();

                // Очистка локально
                localStorage.clear();

                alert("Кэш успешно очищен везде! Приложение будет перезагружено.");
                window.location.reload();
            } catch (error) {
                alert("Ошибка при очистке кэша: " + error.message);
            }
		});
	}

	// 2. Имитация оффлайн режима
	if (mockOfflineSwitch) {
		mockOfflineSwitch.addEventListener("change", function () {
			setOfflineIndicator(this.checked || (window.__SERVER_STATE__ && window.__SERVER_STATE__.offline) || !navigator.onLine);
		});
	}

	// 3. Замер пинга до сервера
	if (pingDevServerBtn) {
		pingDevServerBtn.addEventListener("click", async () => {
            const networkLog = document.getElementById("dev-network-log");
            networkLog.classList.remove("d-none");
			networkLog.textContent = "Замеряем пинг...";
			const start = Date.now();
			try {
				await fetch("/?ping=1");
				const latency = Date.now() - start;
				networkLog.textContent = `Связь с сервером установлена! Пинг: ${latency}мс`;
			} catch (error) {
				networkLog.textContent = `Ошибка пинга: ${error.message}`;
			}
		});
	}

	// 4. Замер скачивания расписания
	if (pingDownloadServerBtn) {
		pingDownloadServerBtn.addEventListener("click", async () => {
            const networkLog = document.getElementById("dev-network-log");
            networkLog.classList.remove("d-none");
			networkLog.textContent = "Скачивание расписания...";
			const start = Date.now();
			try {
				const urlParams = new URLSearchParams(window.location.search);
				const groupName = urlParams.get("group_name") || "11 нмо";
				const weekId = urlParams.get("week_id") || "";
				const lang = urlParams.get("lang") || "ru";
				
				const response = await fetch(`/group/refresh?group_name=${encodeURIComponent(groupName)}&week_id=${weekId}&lang=${lang}`);
				const payload = await response.json();
				const latency = Date.now() - start;
				
				const size = JSON.stringify(payload).length;
				let sizeStr = size + " B";
				if (size > 1024) {
					sizeStr = (size / 1024).toFixed(1) + " KB";
				}
				networkLog.textContent = `Успешно! Размер: ${sizeStr}, Задержка: ${latency}мс`;
			} catch (error) {
				networkLog.textContent = `Ошибка скачивания: ${error.message}`;
			}
		});
	}

	// 5. Тестирование подсветки урока
	if (testHighlightBtn && testHighlightTime) {
		testHighlightBtn.addEventListener("click", () => {
			const time = testHighlightTime.value;
			if (!/^\d{1,2}:\d{2}$/.test(time)) {
				alert("Введите время в формате ЧЧ:ММ (напр. 08:30)");
				return;
			}

            // Расчет смещения для реалистичной симуляции
            const [h, m] = time.split(":").map(Number);
            const now = new Date();
            const target = new Date(now);
            target.setHours(h, m, 0, 0);

            const offset = Math.floor((target.getTime() - now.getTime()) / 1000);

			const url = new URL(window.location.href);
			url.searchParams.set("time_offset", offset);
            url.searchParams.delete("test_time"); // Заменяем старый метод новым

            // Сохраняем mock data если выбрано
            const mockData = document.getElementById("mock-data-select")?.value;
            if (mockData && mockData !== "none") {
                url.searchParams.set("mock_data", mockData);
            } else {
                url.searchParams.delete("mock_data");
            }

			window.location.href = url.toString();
		});
	}

    // При загрузке страницы восстанавливаем значения в DEV панели
    const urlParams = new URLSearchParams(window.location.search);
    const hasMockTime = urlParams.has("test_time") || urlParams.has("time_offset");

    if (testHighlightTime && hasMockTime) {
        if (urlParams.has("test_time")) {
            testHighlightTime.value = urlParams.get("test_time");
        } else if (urlParams.has("time_offset")) {
            // Реверс-инжиниринг времени из оффсета для отображения в поле
            const now = getNow();
            const h = String(now.getHours()).padStart(2, '0');
            const m = String(now.getMinutes()).padStart(2, '0');
            testHighlightTime.value = `${h}:${m}`;
        }
        localStorage.setItem("mock_time_active", "true");
    } else {
        localStorage.setItem("mock_time_active", "false");
    }

    const mockSelect = document.getElementById("mock-data-select");
    if (mockSelect && urlParams.has("mock_data")) {
        mockSelect.value = urlParams.get("mock_data");
    }

    const overlaySwitch = document.getElementById("debugOverlaySwitch");
    if (overlaySwitch) {
        overlaySwitch.checked = localStorage.getItem("debug_overlay") === "true";
    }

    // Восстанавливаем данные внедрения
    if (urlParams.has("inject_period")) document.getElementById("inject-period").value = urlParams.get("inject_period");
    if (urlParams.has("inject_subject")) document.getElementById("inject-subject").value = urlParams.get("inject_subject");
    if (urlParams.has("inject_teacher")) document.getElementById("inject-teacher").value = urlParams.get("inject_teacher");
    if (urlParams.has("inject_room")) document.getElementById("inject-room").value = urlParams.get("inject_room");

    // Flags UI init
    if (DebugModule && DebugModule.flags) {
        Object.keys(DebugModule.flags).forEach(f => {
            const el = document.getElementById(`flag-${f}`);
            if (el) el.checked = DebugModule.flags[f];
        });
    }

	// 6. Расширенная проверка обновлений
	if (advancedUpdateCheckBtn && advancedUpdateResult) {
		advancedUpdateCheckBtn.addEventListener("click", async () => {
			advancedUpdateResult.textContent = "Запрос к GitHub API...";
			try {
				const response = await fetch("/version");
				const data = await response.json();

				const info = [
					`GitHub v: ${data.latest_release || "Not found"}`,
					`Current v: ${data.local_version}`,
					`Type: ${data.update_type || "Unknown"}`,
					`Latency: ${data.latency_ms}ms`,
					`Update available: ${data.is_update_available ? "YES" : "NO"}`
				].join("\n");

				advancedUpdateResult.textContent = info;
			} catch (error) {
				advancedUpdateResult.textContent = `Error: ${error.message}`;
			}
		});
	}

    // 7. Внедрение кастомного предмета
    const btnApplyInjection = document.getElementById("btnApplyInjection");
    if (btnApplyInjection) {
        btnApplyInjection.addEventListener("click", () => {
            const period = document.getElementById("inject-period").value;
            const subject = document.getElementById("inject-subject").value;
            const teacher = document.getElementById("inject-teacher").value;
            const room = document.getElementById("inject-room").value;

            if (!period || !subject) {
                alert("Номер пары и название предмета обязательны!");
                return;
            }

            const url = new URL(window.location.href);
            url.searchParams.set("inject_period", period);
            url.searchParams.set("inject_subject", subject);
            if (teacher) url.searchParams.set("inject_teacher", teacher);
            else url.searchParams.delete("inject_teacher");
            if (room) url.searchParams.set("inject_room", room);
            else url.searchParams.delete("inject_room");

            window.location.href = url.toString();
        });
    }

	// Инициализируем системные вспомогательные утилиты
	applyDevModeState();
	setupDevModeUnlock();
	registerServiceWorker();

	// Устанавливаем статус оффлайна при первой загрузке
	setOfflineIndicator((window.__SERVER_STATE__ && window.__SERVER_STATE__.offline) || !navigator.onLine);

	// Слушаем события изменения статуса сети браузера
	window.addEventListener("online", () => setOfflineIndicator(false));
	window.addEventListener("offline", () => setOfflineIndicator(true));

	// Запускаем фоновые оптимизации
	void refreshScheduleInBackground();
	void prefetchNeighborWeeks();
    void checkUpdates();
    initCountdownTimer();

	// Загружаем список групп для автодополнения (поисковые предложения)
	fetch("/static/suggestions.json")
		.then((response) => response.json())
		.then((data) => {
			suggestions = data;
		})
		.catch((error) => console.error("Suggestions loading error:", error));

	// Если мы не на главной странице, а на странице расписания (где нет строки поиска) - выходим
	if (!groupInput || !suggestionsContainer || !searchForm) return;

	// Подставляем последний успешный поисковый запрос пользователя для удобства
	const lastInput = localStorage.getItem("lastInput");
	if (lastInput) groupInput.value = lastInput;

	// Логика фильтрации и показа подсказок при вводе в текстовое поле
	groupInput.addEventListener("input", function () {
		const inputValue = this.value.toLowerCase();
		localStorage.setItem("lastInput", this.value);

		if (!inputValue) {
			suggestionsContainer.style.display = "none";
			return;
		}

		// Фильтруем массив подсказок
		const filtered = suggestions
			.filter((item) => item.name.toLowerCase().includes(inputValue))
			.slice(0, 10);

		if (!filtered.length) {
			suggestionsContainer.style.display = "none";
			return;
		}

		suggestionsContainer.innerHTML = "";
		filtered.forEach((suggestion) => {
			const item = document.createElement("a");
			item.className = "suggestion-item";
            item.href = "#";

			// Иконка в зависимости от типа
			let icon = "bi-people";
			if (suggestion.type === "Teacher") icon = "bi-person-badge";
			else if (suggestion.type === "Classroom") icon = "bi-geo-alt";

            item.innerHTML = `
                <div class="suggestion-icon"><i class="bi ${icon}"></i></div>
                <div class="suggestion-content">
                    <span class="suggestion-name">${suggestion.name}</span>
                    <span class="suggestion-type">${suggestion.type === 'Student' ? 'Группа' : (suggestion.type === 'Teacher' ? 'Преподаватель' : 'Кабинет')}</span>
                </div>
            `;

			// При клике на подсказку — подставляем текст и сразу отправляем форму!
			item.addEventListener("click", (event) => {
				event.preventDefault();
				groupInput.value = suggestion.name;
				suggestionsContainer.style.display = "none";
				localStorage.setItem("lastInput", suggestion.name);
				localStorage.setItem("lastGroup", suggestion.name);
				searchForm.submit();
			});
			suggestionsContainer.appendChild(item);
		});

		suggestionsContainer.style.display = "block";
	});

	// Скрываем подсказки при потере фокуса (с небольшой задержкой, чтобы успел пройти клик)
	groupInput.addEventListener("blur", () => {
		setTimeout(() => {
			suggestionsContainer.style.display = "none";
		}, 200);
	});

	// Показываем подсказки при фокусе, если там уже есть текст
	groupInput.addEventListener("focus", () => {
		if (groupInput.value.length > 0 && suggestionsContainer.children.length > 0) {
			suggestionsContainer.style.display = "block";
		}
	});

	// Скрываем подсказки при клике в любое свободное место экрана
	document.addEventListener("click", (event) => {
		if (!suggestionsContainer.contains(event.target) && event.target !== groupInput) {
			suggestionsContainer.style.display = "none";
		}
	});
});
