package dev.carfiles

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Gravity
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.versioning.CarAppApiLevels
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Плеер на экране машины. Работает сам по себе — без трансляции экрана телефона: файлы выбираются списком
 * на экране машины, видео рисуется прямо на поверхность Android Auto, звук идёт в машину как обычное медиа.
 * Трансляция экрана — отдельный режим того же экрана.
 *
 * Живёт в рамках одной сессии Android Auto, все вызовы — на главном потоке.
 */
class CarPlayer(context: Context) {
    enum class Mode { IDLE, MIRROR, MEDIA }

    val player: ExoPlayer = ExoPlayer.Builder(context).build().apply {
        setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        setHandleAudioBecomingNoisy(true)
    }
    /** Сессия нужна, чтобы работали кнопки на руле и медиа-виджет Android Auto. */
    private val session: MediaSession? = runCatching { MediaSession.Builder(context, player).setId("car-player").build() }.getOrNull()
    private val appContext = context.applicationContext
    private val listeners = mutableListOf<() -> Unit>()

    var mode = if (ProjectionState.running) Mode.MIRROR else Mode.IDLE
        private set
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

    /** Ставит в очередь все воспроизводимые файлы папки и начинает с выбранного. */
    fun play(files: List<FileEntry>, start: Int) {
        val items = files.map {
            MediaItem.Builder().setUri(it.uri).setMediaId(it.uri.toString())
                .setMediaMetadata(MediaMetadata.Builder().setTitle(it.name)
                    .setMediaType(if (it.kind == "video") MediaMetadata.MEDIA_TYPE_VIDEO else MediaMetadata.MEDIA_TYPE_MUSIC).build())
                .build()
        }
        if (items.isEmpty()) return
        error = null
        player.setMediaItems(items, start.coerceIn(0, items.lastIndex), 0L)
        player.prepare(); player.play()
        mode = Mode.MEDIA
        CarLog.add(appContext, "Плеер машины: ${files.getOrNull(start)?.name}")
        changed()
    }

    fun togglePlay() {
        if (player.isPlaying) player.pause()
        else { if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition(0); player.play() }
        changed()
    }
    fun seekBy(ms: Long) { player.seekTo((player.currentPosition + ms).coerceAtLeast(0L)) }
    fun next() { if (player.hasNextMediaItem()) player.seekToNextMediaItem() }

    /** Трансляция экрана телефона. Видео ставится на паузу (музыка продолжает играть). */
    fun showMirror() { if (isVideo && player.isPlaying) player.pause(); mode = Mode.MIRROR; changed() }
    fun showPlayer() { if (hasMedia) { mode = Mode.MEDIA; changed() } }

    fun release() { listeners.clear(); session?.release(); player.release() }
}

/**
 * Поверхность машины. Основной путь — VirtualDisplay + Presentation: на поверхность рисует один производитель
 * (компоновщик дисплея), а внутри обычные View — видео (TextureView) и кадры трансляции (ImageView).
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
            CarLog.add(ctx, "Car App: экран машины готов (плеер + трансляция)")
        } catch (e: Exception) {
            CarLog.add(ctx, "Car App: плеер на экране машины недоступен (${e.javaClass.simpleName}: ${e.message}) — только трансляция")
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
        canvas?.let { it.onSurfaceDestroyed(container); return }
        runCatching { display?.surface = null }      // дисплей и плеер живут дальше, ждут новую поверхность
    }

    private fun closeDisplay() {
        runCatching { presentation?.dismiss() }; presentation = null
        runCatching { display?.release() }; display = null
    }

    fun release() { closeDisplay(); canvas?.release(); canvas = null }
}

/** Содержимое экрана машины: видео, кадры трансляции, подсказки. */
class CarPresentation(outer: Context, display: Display, private val car: CarPlayer) : Presentation(outer, display) {
    private val main = Handler(Looper.getMainLooper())
    private val decoder = Executors.newSingleThreadExecutor()
    private val decoding = AtomicBoolean(false)
    @Volatile private var shownSeq = -1L
    private var videoW = 0
    private var videoH = 0
    private lateinit var root: FrameLayout
    private lateinit var videoBox: FrameLayout
    private lateinit var video: TextureView
    private lateinit var mirror: ImageView
    private lateinit var hint: TextView
    private lateinit var caption: TextView

    private val frameListener: (Frame) -> Unit = { f -> if (car.mode == CarPlayer.Mode.MIRROR) decode(f) }
    private val carListener: () -> Unit = { render() }
    private val playerListener = object : Player.Listener {
        override fun onVideoSizeChanged(videoSize: VideoSize) {
            videoW = (videoSize.width * videoSize.pixelWidthHeightRatio).toInt(); videoH = videoSize.height
            layoutVideo()
        }
    }
    private val ticker = object : Runnable { override fun run() { render(); main.postDelayed(this, 500) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val c = context
        root = FrameLayout(c).apply { setBackgroundColor(Color.BLACK) }
        videoBox = FrameLayout(c)
        video = TextureView(c)
        videoBox.addView(video, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        videoBox.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> layoutVideo() }
        mirror = ImageView(c).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        hint = TextView(c).apply {
            setTextColor(Color.rgb(200, 210, 228)); textSize = 22f; gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }
        caption = TextView(c).apply {
            setTextColor(Color.WHITE); textSize = 18f; setBackgroundColor(Color.argb(150, 0, 0, 0))
            setPadding(32, 16, 32, 16); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        }
        root.addView(videoBox, FrameLayout.LayoutParams(-1, -1))
        root.addView(mirror, FrameLayout.LayoutParams(-1, -1))
        root.addView(hint, FrameLayout.LayoutParams(-1, -1))
        root.addView(caption, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(root)
        car.player.setVideoTextureView(video)
        car.player.addListener(playerListener)
        car.addListener(carListener)
        ProjectionState.addListener(frameListener)
        main.post(ticker)
    }

    override fun onStop() {
        main.removeCallbacks(ticker)
        ProjectionState.removeListener(frameListener)
        car.removeListener(carListener)
        runCatching { car.player.removeListener(playerListener); car.player.clearVideoTextureView(video) }
        decoder.shutdownNow()
        super.onStop()
    }

    /** Интерфейс Android Auto перекрывает края — содержимое держим внутри видимой области. */
    fun setVisibleArea(area: Rect?, width: Int, height: Int) {
        if (!::root.isInitialized) return
        if (area == null || area.width() <= 0 || area.height() <= 0) { root.setPadding(0, 0, 0, 0); return }
        root.setPadding(area.left.coerceAtLeast(0), area.top.coerceAtLeast(0),
            (width - area.right).coerceAtLeast(0), (height - area.bottom).coerceAtLeast(0))
    }

    private fun layoutVideo() {
        val bw = videoBox.width; val bh = videoBox.height
        if (videoW <= 0 || videoH <= 0 || bw <= 0 || bh <= 0) return
        val scale = minOf(bw.toFloat() / videoW, bh.toFloat() / videoH)
        val w = (videoW * scale).toInt(); val h = (videoH * scale).toInt()
        val lp = video.layoutParams as FrameLayout.LayoutParams
        if (lp.width != w || lp.height != h) video.layoutParams = FrameLayout.LayoutParams(w, h, Gravity.CENTER)
    }

    private fun decode(f: Frame) {
        if (f.seq == shownSeq || !decoding.compareAndSet(false, true)) return
        try {
            decoder.execute {
                try {
                    val b: Bitmap? = BitmapFactory.decodeByteArray(f.jpeg, 0, f.jpeg.size)
                    if (b != null) main.post { if (isShowing && car.mode == CarPlayer.Mode.MIRROR) { mirror.setImageBitmap(b); shownSeq = f.seq } }
                } catch (_: Throwable) {
                } finally { decoding.set(false) }
            }
        } catch (_: Exception) { decoding.set(false) }   // исполнитель уже остановлен
    }

    private fun render() {
        if (!::root.isInitialized) return
        val streaming = ProjectionState.running
        if (car.mode == CarPlayer.Mode.IDLE && streaming) { car.showMirror(); return }
        when (car.mode) {
            CarPlayer.Mode.MIRROR -> {
                videoBox.visibility = View.INVISIBLE
                caption.visibility = View.GONE
                if (streaming) {
                    ProjectionState.latest?.let { if (it.seq != shownSeq) decode(it) }
                    mirror.visibility = View.VISIBLE; hint.visibility = View.GONE
                } else {
                    mirror.visibility = View.GONE; mirror.setImageDrawable(null); shownSeq = -1L
                    hint.visibility = View.VISIBLE
                    hint.text = "Трансляция экрана не запущена\n\nНа телефоне: CarFiles → Трансляция экрана → Начать\nили нажмите «Файлы», чтобы включить видео или музыку"
                }
            }
            CarPlayer.Mode.MEDIA -> {
                mirror.visibility = View.GONE
                val err = car.error
                if (err != null) {
                    videoBox.visibility = View.INVISIBLE; hint.visibility = View.VISIBLE; caption.visibility = View.GONE
                    hint.text = "$err\n\n${car.title}"
                } else if (car.isVideo) {
                    videoBox.visibility = View.VISIBLE; hint.visibility = View.GONE
                    caption.visibility = if (car.player.isPlaying) View.GONE else View.VISIBLE
                    caption.text = "❚❚  ${car.title}"
                } else {
                    videoBox.visibility = View.INVISIBLE; caption.visibility = View.GONE; hint.visibility = View.VISIBLE
                    hint.text = (if (car.player.isPlaying) "♪  " else "❚❚  ") + car.title
                }
            }
            CarPlayer.Mode.IDLE -> {
                videoBox.visibility = View.INVISIBLE; mirror.visibility = View.GONE; caption.visibility = View.GONE
                hint.visibility = View.VISIBLE
                hint.text = "CarFiles\n\nНажмите «Файлы», чтобы включить видео или музыку с телефона.\nТрансляция экрана: на телефоне CarFiles → Трансляция экрана."
            }
        }
    }
}

/** Список папок, аудио и видео на экране машины. Папка — та, что выбрана на телефоне в «Медиатеке». */
class CarLibraryScreen(
    ctx: CarContext,
    private val car: CarPlayer,
    private val folder: Uri?,
    private val heading: String,
    private val offset: Int = 0,
) : Screen(ctx) {
    private val repo = FileRepository(ctx)
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var entries: List<FileEntry>? = null
    @Volatile private var resolved: Uri? = null
    @Volatile private var failure: String? = null

    init {
        Thread({
            try {
                val target = folder ?: repo.root()
                if (target == null) failure = "Папка не выбрана. На телефоне откройте CarFiles → Медиатека и выберите папку с видео и музыкой."
                else {
                    resolved = target
                    entries = repo.children(target).filter { it.directory || it.kind == "audio" || it.kind == "video" }
                }
            } catch (e: Exception) {
                failure = e.message ?: "Папка недоступна. Выберите её заново на телефоне."
            }
            main.post { invalidate() }
        }, "CarFiles-car-library").apply { isDaemon = true; start() }
    }

    private fun limit(): Int {
        val fromHost = if (carContext.carAppApiLevel >= CarAppApiLevels.LEVEL_2) runCatching {
            carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        }.getOrNull() else null
        return (fromHost ?: 6).coerceAtLeast(2)
    }

    @Suppress("DEPRECATION")
    override fun onGetTemplate(): Template {
        failure?.let { return MessageTemplate.Builder(it).setTitle("Файлы").setHeaderAction(Action.BACK).build() }
        val list = entries ?: return ListTemplate.Builder().setTitle(heading).setHeaderAction(Action.BACK).setLoading(true).build()
        val max = limit()
        val rest = list.drop(offset)
        val more = rest.size > max
        val shown = rest.take(if (more) max - 1 else max)
        val playable = list.filter { !it.directory }
        val items = ItemList.Builder()
        if (list.isEmpty()) items.setNoItemsMessage("В этой папке нет видео и музыки")
        shown.forEach { e ->
            val row = Row.Builder().setTitle(e.name)
            when {
                e.directory -> row.addText("Папка").setBrowsable(true).setOnClickListener {
                    screenManager.push(CarLibraryScreen(carContext, car, e.uri, e.name))
                }
                else -> row.addText(if (e.kind == "video") "Видео" else "Музыка").setOnClickListener {
                    car.play(playable, playable.indexOf(e))
                    screenManager.popToRoot()
                }
            }
            items.addItem(row.build())
        }
        if (more) items.addItem(Row.Builder().setTitle("Ещё…").addText("Следующие файлы этой папки").setBrowsable(true).setOnClickListener {
            screenManager.push(CarLibraryScreen(carContext, car, resolved, heading, offset + shown.size))
        }.build())
        return ListTemplate.Builder().setTitle(heading).setHeaderAction(Action.BACK).setSingleList(items.build()).build()
    }
}
