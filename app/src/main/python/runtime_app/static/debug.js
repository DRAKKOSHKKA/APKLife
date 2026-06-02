/**
 * APKLife Debug & Stress Test Module
 * Изолированный модуль для отладки и тестирования производительности.
 */

const DebugModule = {
    logs: [],
    maxLogs: 100,
    overlayActive: false,
    startTime: Date.now(),
    fps: 0,
    frameCount: 0,
    lastFpsUpdate: Date.now(),
    bordersActive: false,

    init() {
        console.log("🐞 DebugModule initialized");
        this.loadFlags();
        this.applyFlags();
        this.setupOverlay();
        this.setupConsole();
        this.startStatsLoop();

        // Restore custom color if any
        const savedColor = localStorage.getItem("debug_primary_color");
        if (savedColor) this.setPrimaryColor(savedColor, false);

        // Restore font scale
        const savedScale = localStorage.getItem("debug_font_scale");
        if (savedScale) this.setFontScale(savedScale, false);

        // Restore font family
        const savedFont = localStorage.getItem("debug_font_family");
        if (savedFont) this.setFontFamily(savedFont, false);
    },

    loadFlags() {
        this.flags = JSON.parse(localStorage.getItem("debug_flags") || '{"newUI": false, "debugAnimations": false}');
    },

    saveFlags() {
        localStorage.setItem("debug_flags", JSON.stringify(this.flags));
        this.applyFlags();
        this.log("info", "Feature flags updated: " + JSON.stringify(this.flags));
        if (typeof updateDevStatusIndicator === "function") updateDevStatusIndicator();
    },

    applyFlags() {
        Object.keys(this.flags).forEach(flag => {
            document.body.classList.toggle(`flag-${flag}`, this.flags[flag]);
        });
    },

    log(type, message) {
        const entry = {
            time: new Date().toLocaleTimeString(),
            type: type,
            message: message
        };
        this.logs.unshift(entry);
        if (this.logs.length > this.maxLogs) this.logs.pop();
        this.renderLogs();
    },

    setupOverlay() {
        const overlay = document.createElement("div");
        overlay.id = "debug-overlay";
        overlay.style.cssText = "position:fixed; top:10px; left:10px; background:rgba(0,0,0,0.7); color:#0f0; font-family:monospace; font-size:10px; padding:5px; border-radius:4px; z-index:9999; pointer-events:none; display:none;";
        document.body.appendChild(overlay);
        this.overlayElement = overlay;
    },

    setupConsole() {
        const container = document.createElement("div");
        container.id = "debug-console-modal";
        container.className = "cn-modal";
        container.innerHTML = `
            <div class="cn-modal-content bento-modal" style="max-width:800px; height:80vh; display:flex; flex-direction:column;">
                <div class="d-flex justify-content-between align-items-center mb-2">
                    <h6 class="m-0 fw-bold text-primary">DEBUG CONSOLE</h6>
                    <div>
                        <button class="btn btn-sm btn-outline-danger me-2" onclick="DebugModule.clearLogs()">Clear</button>
                        <button class="btn btn-sm btn-outline-secondary" onclick="DebugModule.hideConsole()">Close</button>
                    </div>
                </div>
                <div id="debug-logs-container" style="flex-grow:1; overflow-y:auto; background:#111; color:#eee; padding:10px; font-size:12px; border-radius:8px;"></div>
                <div class="mt-2">
                    <input type="text" id="debug-log-filter" class="form-control form-control-sm" placeholder="Filter logs..." oninput="DebugModule.renderLogs()">
                </div>
            </div>
        `;
        document.body.appendChild(container);
        this.consoleElement = container;
    },

    startStatsLoop() {
        const update = () => {
            this.frameCount++;
            const now = Date.now();
            if (now - this.lastFpsUpdate >= 1000) {
                this.fps = Math.round((this.frameCount * 1000) / (now - this.lastFpsUpdate));
                this.frameCount = 0;
                this.lastFpsUpdate = now;
            }

            if (this.overlayActive && this.overlayElement) {
                let memInfo = "N/A";
                const route = window.location.pathname + window.location.search;
                const netStatus = navigator.onLine ? "Online" : "Offline";
                const isMock = (window.__SERVER_STATE__ && window.__SERVER_STATE__.timeOffset !== 0);
                const mockTime = isMock ? " (MOCK)" : "";
                const nowDisplay = typeof getNow === "function" ? getNow() : new Date();

                this.overlayElement.innerHTML = `
                    FPS: ${this.fps}<br>
                    NET: ${netStatus}<br>
                    TIME: ${nowDisplay.toLocaleTimeString()}${mockTime}<br>
                    ROUTE: ${route}<br>
                    D-BORDERS: ${this.bordersActive ? "ON" : "OFF"}
                `;
            }
            requestAnimationFrame(update);
        };
        requestAnimationFrame(update);
    },

    toggleOverlay(active) {
        this.overlayActive = active;
        this.overlayElement.style.display = active ? "block" : "none";
        localStorage.setItem("debug_overlay", active);
    },

    showConsole() { this.consoleElement.style.display = "block"; },
    hideConsole() { this.consoleElement.style.display = "none"; },
    clearLogs() { this.logs = []; this.renderLogs(); },

    renderLogs() {
        const container = document.getElementById("debug-logs-container");
        const filter = document.getElementById("debug-log-filter")?.value.toLowerCase() || "";
        if (!container) return;

        container.innerHTML = this.logs
            .filter(l => l.message.toLowerCase().includes(filter) || l.type.toLowerCase().includes(filter))
            .map(l => {
                let color = "#eee";
                if (l.type === "error") color = "#f55";
                if (l.type === "warn") color = "#fa0";
                return `<div style="margin-bottom:4px; border-bottom:1px solid #333; padding-bottom:2px; font-family: 'Fira Code', monospace; font-size: 11px;">
                    <span style="color:#888;">[${l.time}]</span>
                    <span style="color:${color}; font-weight:bold;">${l.type.toUpperCase()}:</span>
                    ${l.message}
                </div>`;
            }).join("");
    },

    // NEW FUNCTIONAL TOOLS
    simulate500() {
        this.log("error", "Simulating Critical 500 Error...");
        const errorContainer = document.getElementById('error-container');
        const errorMessage = document.getElementById('error-message');
        if (errorContainer && errorMessage) {
            errorContainer.classList.remove('d-none');
            errorMessage.textContent = 'SIMULATED CRITICAL ERROR 500: The server failed to respond to your debug request. This is a test of the emergency alert system.';
            window.scrollTo({top: 0, behavior: 'smooth'});
        } else {
            alert("Error container not found in DOM");
        }
    },

    triggerPwaUpdate() {
        this.log("warn", "Triggering Mock PWA Update Modal...");
        const modal = document.getElementById("modalUpdate");
        if (modal) {
            modal.style.display = "block";
            document.body.dataset.isModalOpen = "true";
        } else {
            alert("Update modal not found");
        }
    },

    toggleBorders() {
        this.bordersActive = !this.bordersActive;
        const styleId = "debug-borders-style";
        let styleTag = document.getElementById(styleId);

        if (this.bordersActive) {
            if (!styleTag) {
                styleTag = document.createElement("style");
                styleTag.id = styleId;
                styleTag.innerHTML = "* { outline: 1px solid rgba(255,0,0,0.3) !important; }";
                document.head.appendChild(styleTag);
            }
            this.log("info", "Layout borders activated");
        } else {
            if (styleTag) styleTag.remove();
            this.log("info", "Layout borders deactivated");
        }
    },

    setPrimaryColor(color, save = true) {
        document.documentElement.style.setProperty('--md3-primary', color);
        // Calculate container color (lighter)
        document.documentElement.style.setProperty('--md3-primary-container', color + "33");
        if (save) {
            localStorage.setItem("debug_primary_color", color);
            this.log("info", "Primary color changed to: " + color);
        }
        const picker = document.getElementById("primary-color-picker");
        if (picker) picker.value = color;
    },

    setFontScale(scale, save = true) {
        document.documentElement.style.fontSize = scale + "%";
        const valDisp = document.getElementById("font-scale-val");
        if (valDisp) valDisp.textContent = scale + "%";
        if (save) {
            localStorage.setItem("debug_font_scale", scale);
        }
        const range = document.querySelector('input[oninput*="setFontScale"]');
        if (range) range.value = scale;
    },

    setFontFamily(font, save = true) {
        const families = {
            'standard': 'var(--font-standard)',
            'manrope': 'var(--font-manrope)',
            'google': 'var(--font-google)',
            'apple': 'var(--font-apple)',
            'jetbrains': 'var(--font-jetbrains)',
            'fira': 'var(--font-fira)',
            'system': 'var(--font-system)'
        };

        const value = families[font] || families['standard'];
        document.documentElement.style.setProperty('--app-font-family', value);

        if (save) {
            localStorage.setItem("debug_font_family", font);
            this.log("info", "Font family changed to: " + font);
        }

        const select = document.getElementById("font-family-select");
        if (select) select.value = font;
    },

    async inspectCache() {
        this.log("info", "Fetching raw cache data...");
        try {
            const response = await fetch("/group/cache_raw");
            const data = await response.json();
            const jsonStr = JSON.stringify(data, null, 2);

            this.showConsole();
            const container = document.getElementById("debug-logs-container");
            container.innerHTML = `<h6>RAW CACHE DATA</h6><pre style="color:#0f0; font-size:10px;">${jsonStr}</pre>`;
        } catch (e) {
            this.log("error", "Failed to fetch cache: " + e.message);
        }
    },

    freezeUI() {
        this.log("warn", "Freezing UI for 3 seconds (Blocking main thread)...");
        setTimeout(() => {
            const start = Date.now();
            while (Date.now() - start < 3000) {
                // Busy wait
            }
            this.log("info", "UI Unfrozen");
        }, 100);
    },

    // STRESS TESTS
    stressTestUI() {
        this.log("warn", "Starting UI Stress Test: Generating 500 items...");
        const content = document.getElementById("schedule-content") || document.querySelector("main");
        if (!content) return;

        const originalHTML = content.innerHTML;
        let stressHTML = '<div class="alert alert-danger shadow-lg border-3 border-danger expressive-entrance"><h4>STRESS TEST ACTIVE</h4><p>Rendering 500 complex items to test DOM performance and memory pressure.</p></div>';
        for(let i=0; i<500; i++) {
            stressHTML += `
                <div class="card mb-3 md3-card shadow-sm" style="animation: none;">
                    <div class="card-header d-flex justify-content-between">
                        <span class="fw-bold text-primary">STRESS ITEM #${i}</span>
                        <span class="badge bg-secondary">LOAD TEST</span>
                    </div>
                    <div class="card-body">
                        <div class="lesson mb-2" style="animation: none;">
                            <div class="time">08:00 - 20:00</div>
                            <div class="subject">Stress Test Performance Check - DOM Node #${i}</div>
                            <div class="teacher"><i class="bi bi-cpu"></i> System Stressor</div>
                        </div>
                    </div>
                </div>
            `;
        }
        stressHTML += '<div class="d-grid gap-2 sticky-bottom bg-white p-3 border-top"><button class="btn btn-danger btn-lg shadow" onclick="location.reload()">STOP TEST & RELOAD</button></div>';
        content.innerHTML = stressHTML;
        window.scrollTo(0, 0);
    }
};

// Auto-init based on storage
document.addEventListener("DOMContentLoaded", () => {
    DebugModule.init();
    if (localStorage.getItem("debug_overlay") === "true") DebugModule.toggleOverlay(true);

    // Intercept console.log
    const oldLog = console.log;
    console.log = function(...args) {
        DebugModule.log("info", args.join(" "));
        oldLog.apply(console, args);
    };

    const oldError = console.error;
    console.error = function(...args) {
        DebugModule.log("error", args.join(" "));
        oldError.apply(console, args);
    };
});
