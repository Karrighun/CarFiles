package dev.carfiles

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.Surface
import androidx.car.app.AppManager
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.validation.HostValidator
import androidx.car.app.versioning.CarAppApiLevels
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Вывод экрана телефона на Android Auto через Car App Library.
 *
 * Старый путь (aauto SDK, CarActivityService) современный Android Auto не вызывает вообще: в журнале
 * тестировщика на AA 17.9 не было ни одной записи от него, а в машине открывался только аудио-браузер.
 * Здесь используется поддерживаемый механизм: приложение получает от host-а Surface на весь экран машины
 * и рисует на нём кадры из [ProjectionState].
 *
 * Два сервиса-двойника с разной категорией: включён всегда ровно один (см. [CarCategory]).
 *  • NAVIGATION — NavigationTemplate, поверхность на весь экран;
 *  • WEATHER — не занимает единственный слот навигации (Яндекс/Google Карты остаются на месте).
 *    NavigationTemplate этой категории запрещён, поэтому используется MapWithContentTemplate (Car API 7+).
 */
abstract class BaseMirrorService : CarAppService() {
    protected abstract val weather: Boolean
    override fun onCreate() {
        super.onCreate()
        CarLog.mark(this, "car_service_created")
        CarLog.add(this, "Car App: сервис создан host-ом Android Auto (${javaClass.simpleName})")
    }
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    override fun onCreateSession(): Session = MirrorSession(weather)
}
class MirrorCarAppService : BaseMirrorService() { override val weather = false }
class MirrorWeatherCarAppService : BaseMirrorService() { override val weather = true }

/** Какая категория сейчас объявлена host-у. Меняется переключением компонента, нужен переподключение к машине. */
object CarCategory {
    const val NAVIGATION = "navigation"
    const val WEATHER = "weather"
    fun current(context: Context): String {
        val pm = context.packageManager
        val nav = ComponentName(context, MirrorCarAppService::class.java)
        return if (pm.getComponentEnabledSetting(nav) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) WEATHER else NAVIGATION
    }
    fun set(context: Context, category: String) {
        val pm = context.packageManager
        fun toggle(cls: Class<*>, on: Boolean) = pm.setComponentEnabledSetting(ComponentName(context, cls),
            if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        toggle(MirrorCarAppService::class.java, category == NAVIGATION)
        toggle(MirrorWeatherCarAppService::class.java, category == WEATHER)
        CarLog.add(context, "Категория в Android Auto: $category")
    }
}

/** Уведомление «Подключено к машине — запустить трансляцию»: один тап вместо поиска приложения. */
object CarConnectNotice {
    private const val ID = 43
    private const val CHANNEL = "car-connect"
    fun show(context: Context) {
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Подключение к машине", NotificationManager.IMPORTANCE_HIGH))
            val open = PendingIntent.getActivity(context, 2,
                Intent(context, ProjectionActivity::class.java).putExtra(ProjectionActivity.EXTRA_AUTOSTART, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(ID, android.app.Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("CarFiles: машина подключена")
                .setContentText("Нажмите, чтобы начать трансляцию экрана на машину")
                .setContentIntent(open).setAutoCancel(true).build())
        }
    }
    fun cancel(context: Context) { runCatching { context.getSystemService(NotificationManager::class.java).cancel(ID) } }
}

class MirrorSession(private val weather: Boolean) : Session() {
    override fun onCreateScreen(intent: Intent): Screen {
        val ctx = carContext
        CarLog.mark(ctx, "car_session")
        CarLog.add(ctx, "Car App: сессия Android Auto открыта (API хоста ${ctx.carAppApiLevel}, ${if (weather) "погода" else "навигация"})")
        val car = CarPlayer(ctx)
        val surface = CarSurface(ctx, car)
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                try { ctx.getCarService(AppManager::class.java).setSurfaceCallback(surface); CarLog.add(ctx, "Car App: поверхность запрошена") }
                catch (e: Exception) { CarLog.add(ctx, "Car App: не удалось запросить поверхность: ${e.javaClass.simpleName}: ${e.message}") }
            }
            override fun onDestroy(owner: LifecycleOwner) {
                surface.release(); car.release()
                CarLog.add(ctx, "Car App: сессия закрыта")
            }
        })
        return MirrorScreen(ctx, weather, car)
    }
}

/**
 * Главный экран на машине: поверхность на весь экран (видео / трансляция) и кнопки управления.
 * Кнопки меняются по состоянию: «Файлы», пауза/воспроизведение, перемотка, переключение плеер ↔ экран телефона.
 */
class MirrorScreen(ctx: CarContext, private val weather: Boolean, private val car: CarPlayer) : Screen(ctx) {
    private val onChange: () -> Unit = { invalidate() }

    init {
        car.addListener(onChange)
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) { car.removeListener(onChange) }
        })
    }

    private fun action(title: String, block: () -> Unit) = Action.Builder().setTitle(title).setOnClickListener { block() }.build()

    override fun onGetTemplate(): Template {
        val actions = mutableListOf(action("Файлы") { screenManager.push(CarLibraryScreen(carContext, car, null, "Файлы")) })
        if (car.mode == CarPlayer.Mode.MEDIA && car.hasMedia) {
            actions += action(if (car.player.isPlaying) "Пауза" else "Играть") { car.togglePlay() }
            actions += action("+30 с") { car.seekBy(30_000) }
            actions += action("Экран телефона") { car.showMirror() }
        } else {
            if (car.hasMedia) actions += action(if (car.player.isPlaying) "Пауза" else "Играть") { car.togglePlay() }
            if (car.hasMedia) actions += action("Плеер") { car.showPlayer() }
            if (ProjectionState.running) actions += action("Стоп трансляции") {
                carContext.startService(Intent(carContext, ProjectionService::class.java).setAction(ProjectionService.ACTION_STOP))
            }
        }
        val strip = ActionStrip.Builder().apply { actions.take(4).forEach { addAction(it) } }.build()
        if (!weather) return NavigationTemplate.Builder().setActionStrip(strip).build()

        // Категория «Погода»: NavigationTemplate запрещён, поверхность выдаётся только через MapWithContentTemplate.
        if (carContext.carAppApiLevel < CarAppApiLevels.LEVEL_7) {
            return MessageTemplate.Builder("Эта версия Android Auto не поддерживает вывод экрана в категории «Погода». " +
                "Переключите категорию на «Навигация» на телефоне (экран «Трансляция») и переподключитесь.")
                .setTitle("CarFiles").build()
        }
        val content = MessageTemplate.Builder("CarFiles · трансляция экрана телефона").build()
        return MapWithContentTemplate.Builder().setContentTemplate(content).setActionStrip(strip).build()
    }
}

/**
 * Рисует последний кадр трансляции на поверхности машины с учётом видимой области (интерфейс Android Auto
 * перекрывает края).
 *
 * Поток отрисовки один на сессию и никогда не прерывается через interrupt(): в 0.5.0 interrupt() выбрасывал
 * необработанный InterruptedException из ожидания кадра, и Android убивал весь процесс (вместе с трансляцией и
 * аудио) при каждом пересоздании/потере поверхности. Теперь остановка кооперативная, а доступ к поверхности
 * защищён [drawLock]: onSurfaceDestroyed ждёт завершения текущего кадра, после чего поверхность не трогается.
 *
 * Запасной путь VirtualDisplay + Presentation удалён: после lockCanvas поверхность уже подключена к CPU-производителю,
 * и второй производитель (VirtualDisplay) к ней подключиться не может — путь не работал.
 */
class MirrorRenderer(private val ctx: CarContext) : SurfaceCallback {
    private val drawLock = ReentrantLock()
    private var surface: Surface? = null          // под drawLock
    private var width = 0                         // под drawLock
    private var height = 0                        // под drawLock
    @Volatile private var visible: Rect? = null
    @Volatile private var needsRedraw = true
    @Volatile private var alive = true
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(142, 160, 188); textAlign = Paint.Align.CENTER }
    private val bg = Color.rgb(11, 18, 32)
    private val thread = Thread({ loop() }, "CarFiles-car-render").apply { isDaemon = true; start() }

    override fun onSurfaceAvailable(container: SurfaceContainer) {
        drawLock.withLock { surface = container.surface; width = container.width; height = container.height }
        needsRedraw = true
        ProjectionState.wake()
        CarLog.mark(ctx, "car_surface")
        CarLog.add(ctx, "Car App: поверхность получена ${container.width}×${container.height}, dpi ${container.dpi}")
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        visible = Rect(visibleArea); needsRedraw = true; ProjectionState.wake()
        CarLog.add(ctx, "Car App: видимая область $visibleArea")
    }

    override fun onStableAreaChanged(stableArea: Rect) { needsRedraw = true; ProjectionState.wake() }

    override fun onSurfaceDestroyed(container: SurfaceContainer) {
        drawLock.withLock { surface = null }       // дождётся конца текущего кадра — дальше поверхность не используется
        CarLog.add(ctx, "Car App: поверхность потеряна")
    }

    /** Завершает поток без interrupt(): он сам выйдет из ожидания кадра не позже чем через 250 мс. */
    fun release() {
        alive = false
        drawLock.withLock { surface = null }
        ProjectionState.wake()
    }

    private fun area(w: Int, h: Int): RectF {
        val v = visible
        return if (v != null && v.width() > 0 && v.height() > 0) RectF(v) else RectF(0f, 0f, w.toFloat(), h.toFloat())
    }

    private fun loop() {
        var seq = 0L
        var bitmap: Bitmap? = null
        var drawn = 0L
        var lastStamp = 0L
        var lastError = 0L
        var lastRunning = false
        while (alive) {
            try {
                // После перезапуска трансляции нумерация кадров начинается заново — не ждём «кадр новее старого».
                if ((ProjectionState.latest?.seq ?: 0L) < seq) seq = 0L
                val frame = ProjectionState.awaitNewer(seq, 250)
                if (!alive) break
                if (frame != null) {
                    seq = frame.seq
                    BitmapFactory.decodeByteArray(frame.jpeg, 0, frame.jpeg.size)?.let { bitmap = it }
                }
                val running = ProjectionState.running
                if (!running) bitmap = null
                val redraw = frame != null || needsRedraw || running != lastRunning
                if (!redraw) continue
                lastRunning = running
                val b = bitmap?.takeIf { running }
                drawLock.withLock {
                    val s = surface
                    if (s == null || !s.isValid) return@withLock      // поверхности пока нет — ждём onSurfaceAvailable
                    needsRedraw = false
                    val canvas: Canvas = s.lockCanvas(null)
                    try { draw(canvas, b, area(width, height)) } finally { s.unlockCanvasAndPost(canvas) }
                    if (b != null) {
                        drawn++
                        if (drawn == 1L) CarLog.add(ctx, "Car App: первый кадр выведен на экран машины")
                        val now = System.currentTimeMillis()
                        if (now - lastStamp > 1000) { lastStamp = now; CarLog.mark(ctx, "car_last_frame") }
                    }
                }
            } catch (_: InterruptedException) {
                if (!alive) break
            } catch (t: Throwable) {
                // Любая ошибка отрисовки не должна ронять процесс: пишем в журнал (не чаще раза в 10 с) и пробуем снова.
                needsRedraw = true
                val now = System.currentTimeMillis()
                if (now - lastError > 10_000) { lastError = now; CarLog.add(ctx, "Car App: ошибка рисования: ${t.javaClass.simpleName}: ${t.message}") }
                try { Thread.sleep(200) } catch (_: InterruptedException) { if (!alive) break }
            }
        }
        CarLog.add(ctx, "Car App: поток отрисовки завершён")
    }

    private fun draw(canvas: Canvas, b: Bitmap?, a: RectF) {
        canvas.drawColor(bg)
        if (b != null) {
            val scale = minOf(a.width() / b.width, a.height() / b.height)
            val w = b.width * scale; val h = b.height * scale
            val l = a.left + (a.width() - w) / 2f; val t = a.top + (a.height() - h) / 2f
            canvas.drawBitmap(b, null, RectF(l, t, l + w, t + h), paint)
        } else {
            text.textSize = a.height() / 14f
            canvas.drawText("CarFiles", a.centerX(), a.centerY() - text.textSize, text)
            text.textSize = a.height() / 22f
            canvas.drawText("Запустите трансляцию экрана на телефоне", a.centerX(), a.centerY() + text.textSize, text)
        }
    }
}
