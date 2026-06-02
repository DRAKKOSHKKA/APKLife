package drakk.apklife.ru

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.bottomsheet.BottomSheetDialog
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import android.provider.Settings
import android.widget.EditText
import java.net.InetSocketAddress
import java.net.Socket
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.MaterialColors

/**
 * MainActivity — единственная Activity приложения APKLife для Android.
 */
class MainActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "APKLife"

        /** Адрес локального Flask-сервера */
        private const val SERVER_HOST = "127.0.0.1"
        private const val SERVER_PORT = 5000
        private const val SERVER_URL = "http://$SERVER_HOST:$SERVER_PORT"

        /** Сколько раз пытаемся подключиться к серверу (раз × задержка = макс. ожидание) */
        private const val SERVER_POLL_RETRIES = 120
        private const val SERVER_POLL_DELAY_MS = 500L

        /** Глобальный ID для GitHub Gist (общий для всех пользователей) */
        private const val GLOBAL_GIST_ID = "ВАШ_GIST_ID_ЗДЕСЬ"
    }

    // UI-элементы
    private lateinit var webView: WebView
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var fragmentContainer: View
    private lateinit var splashOverlay: RelativeLayout
    private lateinit var errorOverlay: LinearLayout
    private lateinit var errorMessage: TextView
    private lateinit var loadingText: TextView
    private lateinit var retryButton: MaterialButton
    private lateinit var pulseView: View

    // SharedPreferences для хранения настроек
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

    // Хэндлер для работы с UI-потоком из фоновых задач
    private val mainHandler = Handler(Looper.getMainLooper())

    // Флаг: сервер успешно стартовал и WebView загрузил страницу
    private var serverReady = false

    // Счётчик кликов для активации режима админа
    private var adminClickCount = 0
    private var lastAdminClickTime = 0L

    // -------------------------------------------------------------------------
    // Lifecycle
    // -------------------------------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        DynamicColors.applyToActivityIfAvailable(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Запрашиваем разрешение на уведомления для Android 13+
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                androidx.core.app.ActivityCompat.requestPermissions(this, arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }

        val swipeRefreshLayout = findViewById<SwipeRefreshLayout>(R.id.swipeRefresh)
        swipeRefreshLayout.isEnabled = false

        WindowCompat.setDecorFitsSystemWindows(window, true)

        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        // Привязываем все UI-элементы
        bindViews()

        // Настраиваем WebView (JavaScript, DOM Storage, User Agent)
        configureWebView()

        // Настраиваем pull-to-refresh
        configureSwipeRefresh()

        startPulseAnimation()

        // Проверка обновлений
        checkForUpdates()

        // Настраиваем кнопку "Повторить" на экране ошибки
        retryButton.setOnClickListener {
            // Bouncy click animation
            val scaleXAnim = SpringAnimation(retryButton, DynamicAnimation.SCALE_X, 0.9f).apply {
                spring.dampingRatio = SpringForce.DAMPING_RATIO_HIGH_BOUNCY
                spring.stiffness = SpringForce.STIFFNESS_VERY_LOW
            }
            val scaleYAnim = SpringAnimation(retryButton, DynamicAnimation.SCALE_Y, 0.9f).apply {
                spring.dampingRatio = SpringForce.DAMPING_RATIO_HIGH_BOUNCY
                spring.stiffness = SpringForce.STIFFNESS_VERY_LOW
            }
            
            scaleXAnim.addEndListener { _, _, _, _ ->
                SpringAnimation(retryButton, DynamicAnimation.SCALE_X, 1.0f).start()
                SpringAnimation(retryButton, DynamicAnimation.SCALE_Y, 1.0f).start()
                
                showSplash()
                startFlaskServer()
            }
            
            scaleXAnim.start()
            scaleYAnim.start()
        }

        // Запускаем Flask-сервер в фоне
        startFlaskServer()
    }

    private fun showNativeUi() {
        swipeRefresh.visibility = View.GONE
        fragmentContainer.visibility = View.VISIBLE
        
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragment_container, SearchV2Fragment())
            .commit()
    }

    internal fun showAdminMenu() {
        val options = arrayOf(
            getString(R.string.global_schedule),
            "Генератор кода доступа",
            "Настройка GitHub Gist",
            getString(R.string.dev_options)
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.admin_menu)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showGlobalScheduleDialog()
                    1 -> showTokenGeneratorDialog()
                    2 -> showGistSettingsDialog()
                    3 -> showDevOptionsDialog()
                }
            }
            .show()
    }

    private fun showDevOptionsDialog() {
        val experimentalUiKey = "experimental_ui"
        val isExperimentalUi = prefs.getBoolean(experimentalUiKey, false)
        
        val items = arrayOf(getString(R.string.experimental_ui))
        val checkedItems = booleanArrayOf(isExperimentalUi)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dev_options)
            .setMultiChoiceItems(items, checkedItems) { _, which, isChecked ->
                if (which == 0) {
                    prefs.edit().putBoolean(experimentalUiKey, isChecked).apply()
                    Toast.makeText(this, "Перезапустите приложение для применения изменений", Toast.LENGTH_LONG).show()
                }
            }
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showGistSettingsDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_gist_settings, null)
        val editGistId = view.findViewById<TextInputEditText>(R.id.editGistId)
        val editToken = view.findViewById<TextInputEditText>(R.id.editToken)
        val switchNotifications = view.findViewById<com.google.android.material.materialswitch.MaterialSwitch>(R.id.switchNotifications)

        editGistId?.setText(prefs.getString("gist_id", ""))
        editToken?.setText(prefs.getString("gist_token", ""))
        switchNotifications?.isChecked = prefs.getBoolean("notifications_enabled", true)

        MaterialAlertDialogBuilder(this)
            .setTitle("Настройки")
            .setView(view)
            .setPositiveButton("Сохранить") { _, _ ->
                val gistId = editGistId?.text.toString()
                val token = editToken?.text.toString()
                val notificationsEnabled = switchNotifications?.isChecked ?: true
                
                prefs.edit()
                    .putString("gist_id", gistId)
                    .putString("gist_token", token)
                    .putBoolean("notifications_enabled", notificationsEnabled)
                    .apply()
                
                // Обновляем в Python
                try {
                    val py = Python.getInstance()
                    val pyOs = py.getModule("os")
                    val environ = pyOs["environ"]
                    environ?.callAttr("__setitem__", "GITHUB_GIST_ID", gistId)
                    environ?.callAttr("__setitem__", "GITHUB_TOKEN", token)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to update Python environment", e)
                }
                
                // Сразу обновляем тему в вебе
                sendThemeToWeb()
                
                Toast.makeText(this, "Настройки сохранены", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun showTokenGeneratorDialog() {
        val py = Python.getInstance()
        val module = py.getModule("services.auth_service")
        val token = module.callAttr("generate_admin_token").toString()

        val editText = EditText(this)
        editText.setText(token)
        editText.isFocusable = false
        editText.setPadding(64, 32, 64, 32)

        MaterialAlertDialogBuilder(this)
            .setTitle("Текущий код доступа")
            .setMessage("Этот код действителен до конца текущего часа:")
            .setView(editText)
            .setPositiveButton("Копировать") { _, _ ->
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                val clip = android.content.ClipData.newPlainText("Admin Token", token)
                clipboard.setPrimaryClip(clip)
                Toast.makeText(this, "Код скопирован", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun authenticateAdmin() {
        val biometricManager = BiometricManager.from(this)
        when (biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)) {
            BiometricManager.BIOMETRIC_SUCCESS -> {
                showBiometricPrompt()
            }
            else -> {
                // Если биометрия не настроена, просто разрешаем (или можно требовать пароль)
                enableAdminMode()
            }
        }
    }

    private fun showBiometricPrompt() {
        val executor = ContextCompat.getMainExecutor(this)
        val biometricPrompt = BiometricPrompt(this, executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    enableAdminMode()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    Toast.makeText(this@MainActivity, "Ошибка аутентификации: $errString", Toast.LENGTH_SHORT).show()
                }
            })

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Подтверждение администратора")
            .setSubtitle("Используйте биометрию для входа в панель управления")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            .build()

        biometricPrompt.authenticate(promptInfo)
    }

    private fun enableAdminMode() {
        prefs.edit().putBoolean("is_admin", true).apply()
        Toast.makeText(this, getString(R.string.admin_mode_enabled), Toast.LENGTH_SHORT).show()
        // Уведомляем WebView, чтобы он обновил кнопку
        webView.evaluateJavascript("if(window.applyDevModeState) { localStorage.setItem('devMode', 'true'); applyDevModeState(); }", null)
    }

    private fun showGlobalScheduleDialog() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.dialog_admin_schedule, null)
        dialog.setContentView(view)

        val editDate = view.findViewById<TextInputEditText>(R.id.editDate)
        val btnSave = view.findViewById<MaterialButton>(R.id.btnSave)
        val btnClose = view.findViewById<MaterialButton>(R.id.btnClose)
        val container = view.findViewById<LinearLayout>(R.id.containerScheduleRows)
        val containerNewPairs = view.findViewById<android.widget.GridLayout>(R.id.containerNewPairs)
        val chipDefault = view.findViewById<com.google.android.material.chip.Chip>(R.id.chipPresetDefault)
        val chip1Hour = view.findViewById<com.google.android.material.chip.Chip>(R.id.chipPreset1Hour)
        val chip45Min = view.findViewById<com.google.android.material.chip.Chip>(R.id.chipPreset45Min)

        val sdf = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault())
        editDate?.setText(sdf.format(java.util.Date()))

        val defaultTimes = listOf(
            "08:00" to "09:20", "09:30" to "10:50", "11:20" to "12:40", "12:50" to "14:10",
            "14:25" to "15:45", "15:50" to "17:10", "17:20" to "18:40", "18:50" to "20:10"
        )
        
        val times1Hour = listOf(
            "08:00" to "09:00", "09:05" to "10:05", "10:20" to "11:20", "11:25" to "12:25",
            "12:30" to "13:30", "13:35" to "14:35", "14:35" to "14:35", "14:35" to "14:35"
        )
        
        val times45Min = listOf(
            "08:00" to "08:45", "08:55" to "09:40", "09:45" to "10:30", "11:00" to "11:45",
            "11:50" to "12:35", "12:40" to "13:25", "13:25" to "13:25", "13:25" to "13:25"
        )

        fun parseTimeString(timeStr: String): Pair<Int, Int>? {
            return try {
                val parts = timeStr.split(":")
                if (parts.size != 2) return null
                Pair(parts[0].trim().toInt(), parts[1].trim().toInt())
            } catch (e: Exception) {
                null
            }
        }

        fun calculateMinutes(time: Pair<Int, Int>): Int = time.first * 60 + time.second

        fun updateBreakInfo(rowView: View, nextRowView: View?) {
            val endEdit = rowView.findViewById<TextInputEditText>(R.id.editEndTime)
            val breakText = rowView.findViewById<TextView>(R.id.textBreakInfo)
            
            val currentEndStr = endEdit.text.toString()
            if (nextRowView != null) {
                val nextStartEdit = nextRowView.findViewById<TextInputEditText>(R.id.editStartTime)
                val nextStartStr = nextStartEdit.text.toString()
                
                val currentEnd = parseTimeString(currentEndStr)
                val nextStart = parseTimeString(nextStartStr)
                
                if (currentEnd != null && nextStart != null) {
                    val diff = calculateMinutes(nextStart) - calculateMinutes(currentEnd)
                    breakText.text = "Пер: ${diff}м"
                    breakText.visibility = View.VISIBLE
                    return
                }
            }
            breakText.visibility = View.GONE
        }

        // Setup New Entry Form
        val newPairViews = mutableListOf<View>()
        defaultTimes.forEachIndexed { index, pair ->
            val pairRow = layoutInflater.inflate(R.layout.item_pair_edit_row, containerNewPairs, false)
            pairRow.findViewById<TextView>(R.id.textPairLabel).text = "Пара ${index + 1}"
            pairRow.findViewById<TextInputEditText>(R.id.editStartTime).setText(pair.first)
            pairRow.findViewById<TextInputEditText>(R.id.editEndTime).setText(pair.second)
            containerNewPairs?.addView(pairRow)
            newPairViews.add(pairRow)
        }

        fun applyPreset(times: List<Pair<String, String>>) {
            newPairViews.forEachIndexed { index, rowView ->
                if (index < times.size) {
                    val pair = times[index]
                    rowView.findViewById<TextInputEditText>(R.id.editStartTime).setText(pair.first)
                    rowView.findViewById<TextInputEditText>(R.id.editEndTime).setText(pair.second)
                }
            }
        }

        chipDefault?.setOnClickListener { applyPreset(defaultTimes) }
        chip1Hour?.setOnClickListener { applyPreset(times1Hour) }
        chip45Min?.setOnClickListener { applyPreset(times45Min) }

        newPairViews.forEachIndexed { index, v ->
            val nextV = if (index < newPairViews.size - 1) newPairViews[index + 1] else null
            updateBreakInfo(v, nextV)
            val watcher = object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) {
                    updateBreakInfo(v, nextV)
                    if (index > 0) updateBreakInfo(newPairViews[index-1], v)
                }
            }
            v.findViewById<TextInputEditText>(R.id.editStartTime).addTextChangedListener(watcher)
            v.findViewById<TextInputEditText>(R.id.editEndTime).addTextChangedListener(watcher)
        }

        fun sendUpdate(date: String, content: String, isDelete: Boolean = false, onComplete: (Boolean) -> Unit) {
            Thread {
                try {
                    val url = java.net.URL("$SERVER_URL/admin/schedule")
                    val conn = url.openConnection() as java.net.HttpURLConnection
                    conn.requestMethod = "POST"
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.doOutput = true

                    val json = org.json.JSONObject()
                    json.put("date", date)
                    if (isDelete) {
                        json.put("delete", true)
                    } else {
                        json.put("content", content)
                    }

                    conn.outputStream.write(json.toString().toByteArray())
                    val success = conn.responseCode == 200
                    mainHandler.post { onComplete(success) }
                } catch (e: Exception) {
                    mainHandler.post { onComplete(false) }
                }
            }.start()
        }

        fun loadAllSchedules() {
            container?.removeAllViews()
            Thread {
                try {
                    val url = java.net.URL("$SERVER_URL/admin/schedule")
                    val response = url.readText()
                    val json = org.json.JSONObject(response)
                    val keys = json.keys()
                    val sortedKeys = mutableListOf<String>()
                    while(keys.hasNext()) sortedKeys.add(keys.next())
                    sortedKeys.sortDescending()

                    mainHandler.post {
                        sortedKeys.forEach { date ->
                            val content = json.getString(date)
                            val cardView = layoutInflater.inflate(R.layout.item_schedule_row, container, false)
                            cardView.findViewById<TextView>(R.id.textDate).text = date
                            val pairContainer = cardView.findViewById<android.widget.GridLayout>(R.id.containerPairs)
                            
                            val pairs = content.split("\n").filter { it.isNotBlank() }
                            val pairViews = mutableListOf<View>()

                            pairs.forEachIndexed { index, pairTime ->
                                val pairRow = layoutInflater.inflate(R.layout.item_pair_edit_row, pairContainer, false)
                                pairRow.findViewById<TextView>(R.id.textPairLabel).text = "Пара ${index + 1}"
                                
                                val editStart = pairRow.findViewById<TextInputEditText>(R.id.editStartTime)
                                val editEnd = pairRow.findViewById<TextInputEditText>(R.id.editEndTime)
                                
                                val times = pairTime.split("-")
                                if (times.size == 2) {
                                    editStart.setText(times[0].trim())
                                    editEnd.setText(times[1].trim())
                                } else {
                                    editStart.setText(pairTime.trim())
                                }

                                pairContainer.addView(pairRow)
                                pairViews.add(pairRow)
                            }

                            // Update breaks and add listeners
                            pairViews.forEachIndexed { index, view ->
                                val nextView = if (index < pairViews.size - 1) pairViews[index + 1] else null
                                updateBreakInfo(view, nextView)
                                
                                val editStart = view.findViewById<TextInputEditText>(R.id.editStartTime)
                                val editEnd = view.findViewById<TextInputEditText>(R.id.editEndTime)
                                
                                val watcher = object : android.text.TextWatcher {
                                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                                    override fun afterTextChanged(s: android.text.Editable?) {
                                        updateBreakInfo(view, nextView)
                                        if (index > 0) updateBreakInfo(pairViews[index-1], view)
                                    }
                                }
                                editStart.addTextChangedListener(watcher)
                                editEnd.addTextChangedListener(watcher)
                            }

                            cardView.findViewById<MaterialButton>(R.id.btnUpdateRow).setOnClickListener { btn ->
                                val newContent = pairViews.joinToString("\n") { v ->
                                    val s = v.findViewById<TextInputEditText>(R.id.editStartTime).text.toString()
                                    val e = v.findViewById<TextInputEditText>(R.id.editEndTime).text.toString()
                                    "$s - $e"
                                }
                                btn.isEnabled = false
                                sendUpdate(date, newContent) { success ->
                                    btn.isEnabled = true
                                    Toast.makeText(this, if(success) "Обновлено: $date" else "Ошибка", Toast.LENGTH_SHORT).show()
                                }
                            }

                            cardView.findViewById<MaterialButton>(R.id.btnDeleteRow).setOnClickListener { btn ->
                                MaterialAlertDialogBuilder(this)
                                    .setTitle("Удалить расписание?")
                                    .setMessage("Вы действительно хотите удалить кастомное расписание звонков для даты $date?")
                                    .setPositiveButton("Удалить") { _, _ ->
                                        btn.isEnabled = false
                                        sendUpdate(date, "", isDelete = true) { success ->
                                            if (success) {
                                                Toast.makeText(this, "Удалено", Toast.LENGTH_SHORT).show()
                                                loadAllSchedules()
                                            } else {
                                                btn.isEnabled = true
                                                Toast.makeText(this, "Ошибка удаления", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                    .setNegativeButton("Отмена", null)
                                    .show()
                            }
                            container?.addView(cardView)
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to load schedules", e)
                }
            }.start()
        }

        loadAllSchedules()

        btnClose?.setOnClickListener { dialog.dismiss() }

        btnSave?.setOnClickListener {
            val date = editDate?.text.toString()
            val schedule = newPairViews.joinToString("\n") { v ->
                val s = v.findViewById<TextInputEditText>(R.id.editStartTime).text.toString()
                val e = v.findViewById<TextInputEditText>(R.id.editEndTime).text.toString()
                "$s - $e"
            }
            
            if (date.isEmpty()) {
                Toast.makeText(this, "Введите дату", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            btnSave.isEnabled = false
            sendUpdate(date, schedule) { success ->
                btnSave.isEnabled = true
                if (success) {
                    Toast.makeText(this, "Добавлено", Toast.LENGTH_SHORT).show()
                    loadAllSchedules()
                } else {
                    Toast.makeText(this, "Ошибка сохранения", Toast.LENGTH_SHORT).show()
                }
            }
        }

        dialog.show()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // При смене системной темы (день/ночь) или обоев — обновляем веб-интерфейс
        mainHandler.postDelayed({
            sendThemeToWeb()
        }, 500)
    }

    private fun getThemeJson(): String {
        val isDark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        
        // Маппинг всех ключевых токенов Material 3
        val colorAttrMap = mapOf(
            "primary" to com.google.android.material.R.attr.colorPrimary,
            "onPrimary" to com.google.android.material.R.attr.colorOnPrimary,
            "primaryContainer" to com.google.android.material.R.attr.colorPrimaryContainer,
            "onPrimaryContainer" to com.google.android.material.R.attr.colorOnPrimaryContainer,
            "secondary" to com.google.android.material.R.attr.colorSecondary,
            "onSecondary" to com.google.android.material.R.attr.colorOnSecondary,
            "secondaryContainer" to com.google.android.material.R.attr.colorSecondaryContainer,
            "onSecondaryContainer" to com.google.android.material.R.attr.colorOnSecondaryContainer,
            "tertiary" to com.google.android.material.R.attr.colorTertiary,
            "onTertiary" to com.google.android.material.R.attr.colorOnTertiary,
            "tertiaryContainer" to com.google.android.material.R.attr.colorTertiaryContainer,
            "onTertiaryContainer" to com.google.android.material.R.attr.colorOnTertiaryContainer,
            "error" to com.google.android.material.R.attr.colorError,
            "onError" to com.google.android.material.R.attr.colorOnError,
            "errorContainer" to com.google.android.material.R.attr.colorErrorContainer,
            "onErrorContainer" to com.google.android.material.R.attr.colorOnErrorContainer,
            "outline" to com.google.android.material.R.attr.colorOutline,
            "outlineVariant" to com.google.android.material.R.attr.colorOutlineVariant,
            "surface" to com.google.android.material.R.attr.colorSurface,
            "onSurface" to com.google.android.material.R.attr.colorOnSurface,
            "surfaceVariant" to com.google.android.material.R.attr.colorSurfaceVariant,
            "onSurfaceVariant" to com.google.android.material.R.attr.colorOnSurfaceVariant,
            "surfaceContainerLowest" to com.google.android.material.R.attr.colorSurfaceContainerLowest,
            "surfaceContainerLow" to com.google.android.material.R.attr.colorSurfaceContainerLow,
            "surfaceContainer" to com.google.android.material.R.attr.colorSurfaceContainer,
            "surfaceContainerHigh" to com.google.android.material.R.attr.colorSurfaceContainerHigh,
            "surfaceContainerHighest" to com.google.android.material.R.attr.colorSurfaceContainerHighest
        )

        val jsonObj = org.json.JSONObject()
        colorAttrMap.forEach { (name, attr) ->
            try {
                // Пытаемся получить цвет из текущего контекста (с учетом Dynamic Colors)
                val color = MaterialColors.getColor(this, attr, Color.TRANSPARENT)
                if (color != Color.TRANSPARENT) {
                    jsonObj.put("--md3-$name", String.format("#%06X", (0xFFFFFF and color)))
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to resolve color attribute: $name")
            }
        }
        
        // Отдельно обрабатываем фон, так как он часто берется из android.R
        try {
            val bgColor = MaterialColors.getColor(this, android.R.attr.colorBackground, if (isDark) Color.BLACK else Color.WHITE)
            jsonObj.put("--md3-background", String.format("#%06X", (0xFFFFFF and bgColor)))
            jsonObj.put("--md3-on-background", String.format("#%06X", (0xFFFFFF and MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnBackground, Color.GRAY))))
        } catch (e: Exception) {}

        jsonObj.put("--is-dark", isDark)
        return jsonObj.toString()
    }

    private fun sendThemeToWeb() {
        if (!serverReady) return
        val json = getThemeJson()
        // Вводим стиль напрямую через тег <style> для максимальной надежности
        val js = """
            (function() {
                const theme = $json;
                if (window.applyTheme) {
                    window.applyTheme(theme);
                } else {
                    window.__PENDING_THEME__ = theme;
                }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    private fun bindViews() {
        webView = findViewById(R.id.webView)
        swipeRefresh = findViewById(R.id.swipeRefresh)
        fragmentContainer = findViewById(R.id.fragment_container)
        splashOverlay = findViewById(R.id.splashOverlay)
        errorOverlay = findViewById(R.id.errorOverlay)
        errorMessage = findViewById(R.id.errorMessage)
        loadingText = findViewById(R.id.loadingText)
        retryButton = findViewById(R.id.retryButton)
        pulseView = findViewById(R.id.pulseView)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            loadWithOverviewMode = true
            useWideViewPort = true
            allowContentAccess = true
            userAgentString = "$userAgentString APKLife-Android/1.0"
        }
        
        val webInterface = object {
            @JavascriptInterface
            fun getTheme(): String = getThemeJson()

            @JavascriptInterface
            fun getMemoryInfo(): String {
                val runtime = Runtime.getRuntime()
                val usedMem = (runtime.totalMemory() - runtime.freeMemory()) / 1024 / 1024
                val totalMem = runtime.maxMemory() / 1024 / 1024
                val percent = (usedMem.toDouble() / totalMem.toDouble() * 100).toInt()
                return "$usedMem / $totalMem MB ($percent%)"
            }

            @JavascriptInterface
            fun getAppVersion(): String = BuildConfig.VERSION_NAME

            @JavascriptInterface
            fun getAdminToken(): String {
                val py = Python.getInstance()
                val module = py.getModule("services.auth_service")
                return module.callAttr("generate_admin_token").toString()
            }

            @JavascriptInterface
            fun requestAdminAccess() {
                mainHandler.post {
                    this@MainActivity.authenticateAdmin()
                }
            }

            @JavascriptInterface
            fun showAdminMenu() {
                mainHandler.post {
                    this@MainActivity.showAdminMenu()
                }
            }
        }
        
        webView.addJavascriptInterface(webInterface, "AndroidTheme")
        webView.addJavascriptInterface(webInterface, "AndroidBridge")
        
        // Добавляем новый интерфейс для уведомлений
        val notificationInterface = object {
            @JavascriptInterface
            fun updateNotification(title: String, text: String) {
                if (prefs.getBoolean("notifications_enabled", true)) {
                    mainHandler.post {
                        showTimerNotification(title, text)
                    }
                } else {
                    mainHandler.post {
                        cancelTimerNotification()
                    }
                }
            }
            
            @JavascriptInterface
            fun clearNotification() {
                mainHandler.post {
                    cancelTimerNotification()
                }
            }
        }
        webView.addJavascriptInterface(notificationInterface, "AndroidNotification")

        webView.overScrollMode = View.OVER_SCROLL_NEVER

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (serverReady) swipeRefresh.isRefreshing = true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                swipeRefresh.isRefreshing = false
                
                // --- ГАРАНТИРОВАННОЕ ПРИМЕНЕНИЕ ТЕМЫ ---
                mainHandler.postDelayed({
                    sendThemeToWeb()
                }, 100)
                // --------------------------------------

                if (!serverReady) {
                    serverReady = true
                    hideSplashWithAnimation()
                }
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) Log.e(TAG, "WebView error: ${error?.description}")
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                if (url.startsWith(SERVER_URL)) return false
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to open external URL: $url", e)
                }
                return true
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                consoleMessage?.let {
                    Log.d(TAG, "JS [${it.messageLevel()}]: ${it.message()} (${it.sourceId()}:${it.lineNumber()})")
                }
                return true
            }
        }
    }

    private fun configureSwipeRefresh() {
        swipeRefresh.setColorSchemeResources(R.color.md3_primary)
        swipeRefresh.setProgressBackgroundColorSchemeResource(R.color.md3_surface_container)
        swipeRefresh.setOnRefreshListener {
            if (serverReady) webView.reload() else swipeRefresh.isRefreshing = false
        }
    }

    private fun startFlaskServer() {
        Thread {
            try {
                updateLoadingText("Инициализация Python…")
                if (!Python.isStarted()) Python.start(AndroidPlatform(this))
                val py = Python.getInstance()
                val module = py.getModule("android_entry")
                
                // Получаем уникальный ID устройства для безопасности
                val androidId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID)
                
                // Используем сохраненный Gist ID или глобальный по умолчанию
                val gistId = prefs.getString("gist_id", "")
                val finalGistId = if (gistId.isNullOrEmpty()) GLOBAL_GIST_ID else gistId
                
                val gistToken = prefs.getString("gist_token", "") ?: ""
                
                module.callAttr("start_server", 
                    BuildConfig.VERSION_NAME, 
                    androidId, 
                    finalGistId, 
                    gistToken,
                    filesDir.absolutePath
                )

                updateLoadingText("Ожидание сервера…")
                if (waitForServer(SERVER_HOST, SERVER_PORT, SERVER_POLL_RETRIES, SERVER_POLL_DELAY_MS)) {
                    mainHandler.post {
                        if (prefs.getBoolean("experimental_ui", false)) {
                            serverReady = true
                            hideSplashWithAnimation()
                            showNativeUi()
                        } else {
                            webView.loadUrl(SERVER_URL)
                        }
                    }
                } else {
                    mainHandler.post { showError("Сервер не запустился за 60 секунд.") }
                }
            } catch (e: Exception) {
                mainHandler.post { showError("Ошибка: ${e.localizedMessage ?: e.toString()}") }
            }
        }.start()
    }

    private fun waitForServer(host: String, port: Int, retries: Int, delayMs: Long): Boolean {
        repeat(retries) { attempt ->
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), 300)
                    return true
                }
            } catch (_: Exception) {
                Thread.sleep(delayMs)
            }
        }
        return false
    }

    private fun showSplash() {
        splashOverlay.visibility = View.VISIBLE
        errorOverlay.visibility = View.GONE
        webView.visibility = View.INVISIBLE
        startPulseAnimation()
    }

    private fun showError(message: String) {
        splashOverlay.visibility = View.GONE
        errorOverlay.visibility = View.VISIBLE
        errorMessage.text = message
        webView.visibility = View.INVISIBLE
    }

    private fun updateLoadingText(text: String) {
        mainHandler.post { loadingText.text = text }
    }

    private fun checkForUpdates() {
        val updateChecker = UpdateChecker(this)
        updateChecker.checkForUpdates(BuildConfig.VERSION_NAME, object : UpdateChecker.UpdateCallback {
            override fun onUpdateAvailable(latestVersion: String, downloadUrl: String) {
                mainHandler.post { updateChecker.showUpdateDialog(latestVersion, downloadUrl) }
            }
            override fun onNoUpdate() {}
            override fun onError(e: Exception) {}
        })
    }

    private fun startPulseAnimation() {
        if (splashOverlay.visibility != View.VISIBLE) return

        // Полностью заменяем SpringAnimation на стандартный Animator
        // Это гарантирует отсутствие ошибок "Final position cannot be greater than max value"
        pulseView.scaleX = 1f
        pulseView.scaleY = 1f
        pulseView.alpha = 0.5f

        pulseView.animate()
            .scaleX(1.8f)
            .scaleY(1.8f)
            .alpha(0f)
            .setDuration(2000)
            .setInterpolator(AccelerateDecelerateInterpolator())
            .withEndAction {
                if (splashOverlay.visibility == View.VISIBLE) {
                    startPulseAnimation()
                }
            }
            .start()
    }

    private fun hideSplashWithAnimation() {
        splashOverlay.animate()
            .alpha(0f)
            .scaleX(1.1f)
            .scaleY(1.1f)
            .setDuration(600)
            .setInterpolator(OvershootInterpolator())
            .withEndAction {
                splashOverlay.visibility = View.GONE
                splashOverlay.alpha = 1f
                splashOverlay.scaleX = 1f
                splashOverlay.scaleY = 1f
                webView.visibility = View.VISIBLE
                webView.alpha = 0f
                webView.animate().alpha(1f).setDuration(400).start()
            }
            .start()
    }

    private fun showTimerNotification(title: String, text: String) {
        val channelId = "lesson_timer"
        val notificationManager = getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(channelId, "Таймер пары", android.app.NotificationManager.IMPORTANCE_LOW).apply {
                description = "Показывает время до конца текущей пары или перемены"
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = android.app.PendingIntent.getActivity(this, 0, intent, android.app.PendingIntent.FLAG_IMMUTABLE)

        val notification = androidx.core.app.NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true) // Делает уведомление постоянным
            .setOnlyAlertOnce(true) // Не вибрировать при каждом обновлении текста
            .setContentIntent(pendingIntent)
            .setVisibility(androidx.core.app.NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        notificationManager.notify(1001, notification)
    }

    private fun cancelTimerNotification() {
        val notificationManager = getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        notificationManager.cancel(1001)
    }
}
