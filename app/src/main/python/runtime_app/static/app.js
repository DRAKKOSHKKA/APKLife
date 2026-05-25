/**
 * Глобальный обработчик темы Material 3 (Monet)
 * Принимает объект с CSS переменными и применяет их к body
 */
window.applyTheme = function(theme) {
    if (!theme) return;
    console.log("Applying theme data:", theme);
    if (typeof theme === 'string') {
        try { theme = JSON.parse(theme); } catch(e) { console.error("JSON Parse error in applyTheme:", e); return; }
    }

    const body = document.body;
    const isDark = theme['--is-dark'] === true;

    body.classList.toggle('dark-mode', isDark);
    localStorage.setItem('darkMode', String(isDark));

    // Применяем переменные напрямую к body, чтобы они имели приоритет над любыми CSS-правилами
    for (const [key, value] of Object.entries(theme)) {
        if (key !== '--is-dark') {
            body.style.setProperty(key, value, 'important');
        }
    }

    // Форсируем фон документа и тела
    const bgColor = theme['--md3-background'];
    if (bgColor) {
        body.style.backgroundColor = bgColor;
        document.documentElement.style.backgroundColor = bgColor;
    }

    console.log("Theme applied successfully to body with !important");
};

// Функция для получения темы из Android
window.getAndroidTheme = function() {
    try {
        if (window.AndroidTheme && window.AndroidTheme.getTheme) {
            const themeJson = window.AndroidTheme.getTheme();
            window.applyTheme(themeJson);
        }
    } catch(e) {
        console.warn("Native theme interface not available:", e);
    }
};

// Периодическая проверка темы (для надежности)
setInterval(window.getAndroidTheme, 2000);

// Применяем тему при загрузке
window.addEventListener('DOMContentLoaded', () => {
    if (window.__PENDING_THEME__) {
        window.applyTheme(window.__PENDING_THEME__);
    }
    window.getAndroidTheme();
});
