package dev.carfiles

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/** Главный экран: статус и четыре крупных действия. */
class MainActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var streamChip: TextView
    private lateinit var streamLine: TextView
    private lateinit var autoLine: TextView
    private lateinit var mediaCard: LinearLayout
    private val mediaPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { render() }

    private val tick = object : Runnable {
        override fun run() { render(); handler.postDelayed(this, 1000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(screen {
            header("CarFiles", "Плеер на экране машины, трансляция экрана, YouTube")
            card {
                addView(label("Состояние", 13f, Theme.muted))
                gap(context, 8)
                streamChip = chip("Трансляция выключена", Theme.muted)
                gap(context, 10)
                streamLine = label("", 14f, Theme.text).also { addView(it) }
                gap(context, 6)
                autoLine = label("", 13f, Theme.muted).also { addView(it) }
            }
            mediaCard = card(Theme.warn) {
                addView(label("Доступ к медиа", 13f, Theme.muted)); gap(context, 6)
                addView(label("Чтобы на экране машины были видео, фото и музыка с телефона, разрешите доступ к медиафайлам.", 14f))
                gap(context, 12)
                primaryButton("Разрешить доступ к медиа") { mediaPermissions.launch(MediaIndex.permissions()) }
            }
            card {
                addView(label("Как открыть в машине", 13f, Theme.muted)); gap(context, 6)
                addView(label("1. Android Auto → Настройки → 10 раз нажать «Версия» → ⋮ → Настройки для разработчиков → «Неизвестные источники».\n" +
                    "2. Подключите телефон к машине и откройте CarFiles в списке приложений Android Auto.\n" +
                    "3. Если CarFiles нет в списке — Android Auto → «Настроить меню запуска» → включить CarFiles.", 14f))
            }
            actionCard("📡", "Трансляция экрана", "Запуск, настройки, проверка потока", Theme.accent) { open(ProjectionActivity::class.java) }
            actionCard("▶", "YouTube", "Встроенный браузер, остановка при выходе", Theme.danger) { open(YouTubeActivity::class.java) }
            actionCard("🗂", "Медиатека", "Папки, аудио, видео и фото с телефона", Theme.warn) { open(LibraryActivity::class.java) }
            actionCard("🩺", "Диагностика Android Auto", "Версии, журнал подключений", Theme.ok) { open(DiagnosticsActivity::class.java) }
        })
    }

    private fun open(cls: Class<*>) = startActivity(Intent(this, cls))

    private fun render() {
        mediaCard.visibility = if (MediaIndex.granted(this, MediaIndex.VIDEO) && MediaIndex.granted(this, MediaIndex.AUDIO)) android.view.View.GONE else android.view.View.VISIBLE
        if (ProjectionState.running) {
            val f = ProjectionState.latest
            streamChip.text = "● Трансляция идёт"; streamChip.setTextColor(Theme.ok)
            streamLine.text = "${ProjectionState.frames} кадров · ${"%.1f".format(ProjectionState.fps)} к/с" +
                (f?.let { " · ${it.width}×${it.height}" } ?: " · ждём первый кадр")
        } else {
            streamChip.text = "Трансляция выключена"; streamChip.setTextColor(Theme.muted)
            streamLine.text = "Откройте «Трансляцию экрана» и нажмите «Начать»"
        }
        val aa = runCatching { packageManager.getPackageInfo("com.google.android.projection.gearhead", 0).versionName }.getOrNull()
        autoLine.text = if (aa == null) "Android Auto не найден на телефоне" else "Android Auto $aa"
    }

    override fun onStart() { super.onStart(); handler.post(tick) }
    override fun onStop() { handler.removeCallbacks(tick); super.onStop() }
}
