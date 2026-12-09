package dev.carfiles

import android.app.Presentation
import android.content.Context
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.InputDevice
import android.view.MotionEvent
import android.view.WindowManager
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession

/**
 * Плеер экрана машины: видео и музыка с телефона играют прямо в Android Auto, без трансляции экрана.
 * Живёт в рамках одной сессии Android Auto, все вызовы — на главном потоке.
 */
class CarPlayer(context: Context) {
    val player: ExoPlayer = ExoPlayer.Builder(context).build().apply {
        setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        setHandleAudioBecomingNoisy(true)
    }
    /** Сессия нужна, чтобы работали кнопки на руле и медиа-виджет Android Auto. */
    private val session: MediaSession? = runCatching { MediaSession.Builder(context, player).setId("car-player").build() }.getOrNull()
    private val appContext = context.applicationContext
    private val listeners = mutableListOf<() -> Unit>()

    val hasMedia get() = player.mediaItemCount > 0
    val isVideo get() = player.currentMediaItem?.mediaMetadata?.mediaType == MediaMetadata.MEDIA_TYPE_VIDEO
    val title get() = player.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty()
    var error: String? = null
        private set

    init {
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { error = null; changed() }
            override fun onIsPlayingChanged(isPlaying: Boolean) = changed()
            override fun onPlayerError(e: PlaybackException) {
                error = "Не удалось воспроизвести: ${e.errorCodeName}"
                CarLog.add(appContext, "Плеер машины: ошибка ${e.errorCodeName} · $title")
                changed()
            }
        })
    }

    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
    private fun changed() = listeners.toList().forEach { runCatching { it() } }

    /** Ставит в очередь файлы папки и начинает с выбранного. */
    fun play(files: List<CarMedia>, start: Int) {
        val items = files.map {
            MediaItem.Builder().setUri(it.uri).setMediaId(it.uri.toString())
                .setMediaMetadata(MediaMetadata.Builder().setTitle(it.title.substringBeforeLast('.'))
                    .setMediaType(if (it.kind == MediaIndex.VIDEO) MediaMetadata.MEDIA_TYPE_VIDEO else MediaMetadata.MEDIA_TYPE_MUSIC).build())
                .build()
        }
        if (items.isEmpty()) return
        error = null
        player.setMediaItems(items, start.coerceIn(0, items.lastIndex), 0L)
        player.prepare(); player.play()
        CarLog.add(appContext, "Плеер машины: ${files.getOrNull(start)?.title}")
        changed()
    }

    fun togglePlay() {
        if (player.isPlaying) player.pause()
        else { if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition(0); player.play() }
        changed()
    }
    fun seekBy(ms: Long) { player.seekTo((player.currentPosition + ms).coerceAtLeast(0L)) }
    fun next() { if (player.hasNextMediaItem()) player.seekToNextMediaItem() }
    fun previous() { player.seekToPrevious() }

    fun release() { listeners.clear(); session?.release(); player.release() }
}

/**
 * Поверхность машины. Основной путь — VirtualDisplay + Presentation: на поверхность рисует один производитель
 * (компоновщик дисплея), внутри обычные View — сенсорный интерфейс [CarUi]. Касания экрана машины приходят
 * через onClick/onScroll и пересылаются в интерфейс как MotionEvent.
 * Если виртуальный дисплей создать не удалось, включается вывод через Canvas ([MirrorRenderer]) — только трансляция.
 * Все методы SurfaceCallback вызываются на главном потоке.
 */
class CarSurface(private val ctx: CarContext, private val car: CarPlayer) : SurfaceCallback {
    private var display: VirtualDisplay? = null
    private var presentation: CarPresentation? = null
    private var canvas: MirrorRenderer? = null
    private var visible: Rect? = null
    private var width = 0
    private var height = 0
    private val main = Handler(Looper.getMainLooper())

    val ui: CarUi? get() = presentation?.ui

    override fun onSurfaceAvailable(container: SurfaceContainer) {
        CarLog.mark(ctx, "car_surface")
        CarLog.add(ctx, "Car App: поверхность получена ${container.width}×${container.height}, dpi ${container.dpi}")
        canvas?.let { it.onSurfaceAvailable(container); return }
        val s = container.surface ?: return
        width = container.width; height = container.height
        val existing = display
        if (existing != null) {
            try {
                existing.resize(width, height, container.dpi); existing.surface = s
                presentation?.setVisibleArea(visible, width, height)
                return
            } catch (e: Exception) {
                CarLog.add(ctx, "Car App: не удалось переподключить дисплей: ${e.javaClass.simpleName}: ${e.message}")
                closeDisplay()
            }
        }
        try {
            val vd = ctx.getSystemService(DisplayManager::class.java).createVirtualDisplay("CarFiles-car", width, height,
                container.dpi, s, DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION)
                ?: error("createVirtualDisplay вернул null")
            display = vd
            val p = CarPresentation(ctx.applicationContext, vd.display, car)
            presentation = p
            p.show()
            p.setVisibleArea(visible, width, height)
            CarLog.mark(ctx, "car_last_frame")
            CarLog.add(ctx, "Car App: экран машины готов (интерфейс CarFiles)")
        } catch (e: Exception) {
            CarLog.add(ctx, "Car App: интерфейс на экране машины недоступен (${e.javaClass.simpleName}: ${e.message}) — только трансляция")
            closeDisplay()
            canvas = MirrorRenderer(ctx).also { r -> r.onSurfaceAvailable(container); visible?.let(r::onVisibleAreaChanged) }
        }
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        visible = Rect(visibleArea)
        canvas?.onVisibleAreaChanged(visibleArea)
        presentation?.setVisibleArea(visible, width, height)
    }

    override fun onStableAreaChanged(stableArea: Rect) { canvas?.onStableAreaChanged(stableArea) }

    override fun onSurfaceDestroyed(container: SurfaceContainer) {
        CarLog.add(ctx, "Car App: поверхность потеряна")
        endDrag()
        canvas?.let { it.onSurfaceDestroyed(container); return }
        runCatching { display?.surface = null }      // дисплей и плеер живут дальше, ждут новую поверхность
    }

    // ---------- касания экрана машины ----------
    private var dragging = false
    private var dragDown = 0L
    private var dragX = 0f
    private var dragY = 0f
    private val endDragRunnable = Runnable { endDrag() }
    private var taps = 0

    override fun onClick(x: Float, y: Float) {
        val p = presentation ?: return
        if (taps++ < 3) CarLog.add(ctx, "Car App: касание ${x.toInt()}×${y.toInt()}")
        endDrag()
        val t = SystemClock.uptimeMillis()
        p.touch(MotionEvent.ACTION_DOWN, t, t, x, y)
        p.touch(MotionEvent.ACTION_UP, t, t + 60, x, y)
    }

    /** Прокрутка: ведём непрерывный «палец» от центра экрана, отпускаем через 150 мс тишины. */
    override fun onScroll(distanceX: Float, distanceY: Float) {
        val p = presentation ?: return
        val now = SystemClock.uptimeMillis()
        if (!dragging) {
            dragging = true; dragDown = now; dragX = width / 2f; dragY = height / 2f
            p.touch(MotionEvent.ACTION_DOWN, dragDown, now, dragX, dragY)
        }
        dragX = (dragX - distanceX).coerceIn(1f, width - 1f)
        dragY = (dragY - distanceY).coerceIn(1f, height - 1f)
        p.touch(MotionEvent.ACTION_MOVE, dragDown, now, dragX, dragY)
        main.removeCallbacks(endDragRunnable); main.postDelayed(endDragRunnable, 150)
    }

    override fun onFling(velocityX: Float, velocityY: Float) { endDrag() }

    private fun endDrag() {
        main.removeCallbacks(endDragRunnable)
        if (!dragging) return
        dragging = false
        presentation?.touch(MotionEvent.ACTION_UP, dragDown, SystemClock.uptimeMillis(), dragX, dragY)
    }

    private fun closeDisplay() {
        runCatching { presentation?.dismiss() }; presentation = null
        runCatching { display?.release() }; display = null
    }

    fun release() { endDrag(); closeDisplay(); canvas?.release(); canvas = null }
}

/** Окно на виртуальном дисплее машины: в нём живёт сенсорный интерфейс [CarUi]. */
class CarPresentation(outer: Context, display: Display, private val car: CarPlayer) : Presentation(outer, display) {
    var ui: CarUi? = null
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val u = CarUi(context, car)
        ui = u
        setContentView(u.root)
    }

    override fun onStop() { ui?.release(); ui = null; super.onStop() }

    fun touch(action: Int, down: Long, time: Long, x: Float, y: Float) {
        val ev = MotionEvent.obtain(down, time, action, x, y, 0)
        ev.source = InputDevice.SOURCE_TOUCHSCREEN
        runCatching { dispatchTouchEvent(ev) }
        ev.recycle()
    }

    /** Интерфейс Android Auto перекрывает края — содержимое держим внутри видимой области. */
    fun setVisibleArea(area: Rect?, width: Int, height: Int) {
        val root = ui?.root ?: return
        if (area == null || area.width() <= 0 || area.height() <= 0) { root.setPadding(0, 0, 0, 0); return }
        root.setPadding(area.left.coerceAtLeast(0), area.top.coerceAtLeast(0),
            (width - area.right).coerceAtLeast(0), (height - area.bottom).coerceAtLeast(0))
    }
}
