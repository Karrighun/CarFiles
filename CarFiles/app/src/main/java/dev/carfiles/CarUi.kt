package dev.carfiles

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.text.TextUtils
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Сенсорный интерфейс на экране машины (рисуется в Presentation на виртуальном дисплее поверх поверхности
 * Android Auto). Касания приходят от host-а через SurfaceCallback и пересылаются сюда как MotionEvent.
 * Стек страниц: главная → медиатека → плеер / фото / браузер / трансляция.
 */
class CarUi(val context: Context, val car: CarPlayer) {
    val main = Handler(Looper.getMainLooper())
    val io = Executors.newFixedThreadPool(2)
    val thumbs = object : LruCache<String, Bitmap>(24 * 1024 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }

    val root = FrameLayout(context).apply { setBackgroundColor(CarTheme.bg) }
    private val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val bar = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val backButton: TextView
    private val titleView: TextView
    private val clock: TextView
    private val nowPlaying: TextView
    private val container = FrameLayout(context)
    private val stack = ArrayList<CarPage>()
    private val clockTick = object : Runnable {
        override fun run() { clock.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()); updateNowPlaying(); main.postDelayed(this, 1000) }
    }
    private val playerChanged: () -> Unit = { updateNowPlaying(); current?.onPlayerChanged() }

    init {
        backButton = pill("‹  Назад") { back() }
        titleView = text("CarFiles", 22f, CarTheme.text, bold = true).apply { setPadding(dp(16), 0, dp(16), 0); maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        nowPlaying = pill("") { push(PlayerPage(this)) }.apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; maxWidth = dp(360) }
        clock = text("", 20f, CarTheme.muted, bold = true).apply { setPadding(dp(16), 0, dp(4), 0) }
        bar.setPadding(dp(12), dp(8), dp(16), dp(8))
        bar.addView(backButton, LinearLayout.LayoutParams(-2, dp(52)))
        bar.addView(titleView, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(nowPlaying, LinearLayout.LayoutParams(-2, dp(52)))
        bar.addView(clock, LinearLayout.LayoutParams(-2, -2))
        column.addView(bar, LinearLayout.LayoutParams(-1, -2))
        column.addView(container, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(column, FrameLayout.LayoutParams(-1, -1))
        car.addListener(playerChanged)
        push(HomePage(this))
        main.post(clockTick)
    }

    val current: CarPage? get() = stack.lastOrNull()

    fun push(page: CarPage) {
        current?.let { it.onHide(); it.view.visibility = View.GONE }
        stack.add(page)
        container.addView(page.view, FrameLayout.LayoutParams(-1, -1))
        showTop()
    }

    /** Заменить текущую страницу (без роста стека). */
    fun replace(page: CarPage) {
        stack.removeLastOrNull()?.let { it.onHide(); it.onDestroy(); container.removeView(it.view) }
        stack.add(page); container.addView(page.view, FrameLayout.LayoutParams(-1, -1)); showTop()
    }

    fun back(): Boolean {
        val top = current ?: return false
        if (top.onBack()) return true
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        top.onHide(); top.onDestroy(); container.removeView(top.view)
        showTop(); return true
    }

    fun home() { while (stack.size > 1) back() }

    private fun showTop() {
        val top = current ?: return
        top.view.visibility = View.VISIBLE
        titleView.text = top.title
        backButton.visibility = if (stack.size > 1) View.VISIBLE else View.GONE
        bar.visibility = if (top.fullscreen) View.GONE else View.VISIBLE
        top.onShow(); updateNowPlaying()
    }

    fun setFullscreen(on: Boolean) { bar.visibility = if (on) View.GONE else View.VISIBLE }

    private fun updateNowPlaying() {
        val show = car.hasMedia && current !is PlayerPage
        nowPlaying.visibility = if (show) View.VISIBLE else View.GONE
        if (show) nowPlaying.text = (if (car.player.isPlaying) "▶  " else "❚❚  ") + car.title
    }

    fun release() {
        main.removeCallbacks(clockTick)
        car.removeListener(playerChanged)
        stack.asReversed().forEach { runCatching { it.onHide(); it.onDestroy() } }
        stack.clear(); container.removeAllViews()
        io.shutdownNow(); thumbs.evictAll()
    }

    /** Загрузка в фоне с результатом на главном потоке. */
    fun <T> load(work: () -> T, done: (Result<T>) -> Unit) {
        runCatching { io.execute { val r = runCatching(work); main.post { done(r) } } }
    }

    /** Миниатюра файла (MediaStore или SAF) в [target]. */
    fun thumb(uri: Uri, target: ImageView, w: Int, h: Int) {
        val key = "$uri@$w"
        thumbs.get(key)?.let { target.setImageBitmap(it); return }
        target.setImageDrawable(null); target.tag = key
        load({
            if (DocumentsContract.isDocumentUri(context, uri)) DocumentsContract.getDocumentThumbnail(context.contentResolver, uri, android.graphics.Point(w, h), null)
            else context.contentResolver.loadThumbnail(uri, Size(w, h), null)
        }) { r -> r.getOrNull()?.let { b -> thumbs.put(key, b); if (target.tag == key) target.setImageBitmap(b) } }
    }

    // ---- маленький набор виджетов для экрана машины ----
    fun dp(v: Int) = context.dp(v)
    fun text(s: CharSequence, size: Float, color: Int = CarTheme.text, bold: Boolean = false) = TextView(context).apply {
        text = s; textSize = size; setTextColor(color); if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    fun pill(s: String, color: Int = CarTheme.surfaceHi, onClick: () -> Unit) = text(s, 18f, CarTheme.text, bold = true).apply {
        gravity = Gravity.CENTER; setPadding(dp(20), 0, dp(20), 0)
        background = round(color, 26); isClickable = true; setOnClickListener { onClick() }
    }
    fun round(color: Int, radiusDp: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radiusDp).toFloat() }
    fun message(s: String) = text(s, 22f, CarTheme.muted).apply { gravity = Gravity.CENTER; setPadding(dp(40), dp(40), dp(40), dp(40)) }

    /** Плитка с крупным значком и подписью. */
    fun tile(glyph: String, title: String, tint: Int, subtitle: String? = null, onClick: () -> Unit) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
        background = round(CarTheme.surface, 22); isClickable = true; setOnClickListener { onClick() }
        addView(text(glyph, 34f).apply { gravity = Gravity.CENTER; background = round(Color.argb(60, Color.red(tint), Color.green(tint), Color.blue(tint)), 18) },
            LinearLayout.LayoutParams(dp(76), dp(76)))
        addView(text(title, 19f, bold = true).apply { gravity = Gravity.CENTER; setPadding(dp(8), dp(10), dp(8), 0); maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        if (subtitle != null) addView(text(subtitle, 14f, CarTheme.muted).apply { gravity = Gravity.CENTER; maxLines = 1 })
    }

    /** Прокручиваемая сетка: [columns] колонок, ячейки одинаковой высоты. */
    fun grid(columns: Int, cellHeightDp: Int, cells: List<View>): ScrollView {
        val g = GridLayout(context).apply { columnCount = columns; useDefaultMargins = false; setPadding(dp(12), dp(4), dp(12), dp(24)) }
        cells.forEach { v ->
            g.addView(v, GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f)).apply {
                width = 0; height = dp(cellHeightDp); setMargins(dp(8), dp(8), dp(8), dp(8))
            })
        }
        return ScrollView(context).apply { isVerticalScrollBarEnabled = true; addView(g, ViewGroup.LayoutParams(-1, -2)) }
    }
}

object CarTheme {
    val bg = Color.parseColor("#0A0F1A")
    val surface = Color.parseColor("#172036")
    val surfaceHi = Color.parseColor("#243150")
    val text = Color.parseColor("#F1F5FC")
    val muted = Color.parseColor("#9AABC6")
    val accent = Color.parseColor("#4C8DFF")
    val red = Color.parseColor("#FF4E4E")
    val green = Color.parseColor("#2DD4A7")
    val amber = Color.parseColor("#F5B84C")
    val violet = Color.parseColor("#9B6BFF")
}

/** Страница интерфейса машины. */
abstract class CarPage(val ui: CarUi) {
    val c: Context get() = ui.context
    abstract val title: String
    open val fullscreen = false
    val view: View by lazy { build() }
    protected abstract fun build(): View
    open fun onShow() {}
    open fun onHide() {}
    open fun onDestroy() {}
    open fun onPlayerChanged() {}
    /** true — страница сама обработала «Назад» (например, шаг назад в браузере). */
    open fun onBack(): Boolean = false
}

// ================================ Главная ================================

class HomePage(ui: CarUi) : CarPage(ui) {
    override val title = "CarFiles"
    override fun build(): View = ui.grid(4, 190, listOf(
        ui.tile("▶", "Видео", CarTheme.red, "с телефона") { ui.push(FoldersPage(ui, MediaIndex.VIDEO)) },
        ui.tile("♪", "Музыка", CarTheme.violet, "с телефона") { ui.push(FoldersPage(ui, MediaIndex.AUDIO)) },
        ui.tile("🖼", "Фото", CarTheme.amber, "галерея") { ui.push(FoldersPage(ui, MediaIndex.IMAGE)) },
        ui.tile("🗂", "Папка", CarTheme.green, "выбранная на телефоне") { ui.push(SafPage(ui, null, "Папка")) },
        ui.tile("▶", "YouTube", CarTheme.red) { ui.push(WebPage(ui, "YouTube", "https://m.youtube.com/", "https://m.youtube.com/results?search_query=")) },
        ui.tile("R", "Rutube", CarTheme.accent) { ui.push(WebPage(ui, "Rutube", "https://rutube.ru/", "https://rutube.ru/search/?query=")) },
        ui.tile("🌐", "Браузер", CarTheme.green) { ui.push(WebPage(ui, "Браузер", "https://www.google.com/", "https://www.google.com/search?q=")) },
        ui.tile("📡", "Экран телефона", CarTheme.accent, "трансляция") { ui.push(MirrorPage(ui)) },
    ))
}

// ============================ Медиатека ============================

class FoldersPage(ui: CarUi, private val kind: String) : CarPage(ui) {
    override val title = when (kind) { MediaIndex.VIDEO -> "Видео"; MediaIndex.IMAGE -> "Фото"; else -> "Музыка" }
    private val box = FrameLayout(ui.context)

    override fun build(): View { box.addView(ui.message("Загрузка…")); load(); return box }

    private fun load() {
        if (!MediaIndex.granted(c, kind)) {
            show(ui.message("Нет доступа к медиафайлам.\n\nНа телефоне откройте CarFiles и нажмите «Разрешить доступ к медиа»."))
            return
        }
        ui.load({ MediaIndex.folders(c, kind) }) { r ->
            r.onFailure { show(ui.message("Не удалось прочитать медиатеку: ${it.message}")) }
            r.onSuccess { folders ->
                if (folders.isEmpty()) { show(ui.message("На телефоне не найдено файлов")); return@onSuccess }
                val all = folders.flatMap { it.items }
                val cells = mutableListOf<View>()
                cells += folderCell("Все", all)
                folders.forEach { cells += folderCell(it.name, it.items) }
                show(ui.grid(if (kind == MediaIndex.AUDIO) 3 else 4, if (kind == MediaIndex.AUDIO) 120 else 200, cells))
            }
        }
    }

    private fun folderCell(name: String, items: List<CarMedia>): View {
        val open = { ui.push(ItemsPage(ui, "$title · $name", items)) }
        if (kind == MediaIndex.AUDIO) return ui.tile("♪", name, CarTheme.violet, "${items.size}", open)
        return FrameLayout(c).apply {
            background = ui.round(CarTheme.surface, 18); clipToOutline = true; isClickable = true; setOnClickListener { open() }
            val img = ImageView(c).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
            addView(img, FrameLayout.LayoutParams(-1, -1))
            items.firstOrNull()?.let { ui.thumb(it.uri, img, 384, 216) }
            addView(ui.text("$name  (${items.size})", 17f, Color.WHITE, bold = true).apply {
                setBackgroundColor(Color.argb(170, 0, 0, 0)); setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8)); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            }, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        }
    }

    private fun show(v: View) { box.removeAllViews(); box.addView(v, FrameLayout.LayoutParams(-1, -1)) }
}

/** Файлы одной папки: сетка миниатюр (видео/фото) или список (музыка). */
class ItemsPage(ui: CarUi, override val title: String, private val items: List<CarMedia>) : CarPage(ui) {
    override fun build(): View {
        if (items.isEmpty()) return ui.message("Пусто")
        val visual = items.first().kind != MediaIndex.AUDIO
        val cells = items.mapIndexed { i, m -> if (visual) mediaCell(m, i) else audioRow(m, i) }
        return ui.grid(if (visual) 4 else 2, if (visual) 190 else 84, cells)
    }

    private fun open(i: Int) {
        val m = items[i]
        if (m.kind == MediaIndex.IMAGE) ui.push(PhotoPage(ui, items.filter { it.kind == MediaIndex.IMAGE }, items.filter { it.kind == MediaIndex.IMAGE }.indexOf(m)))
        else { val playable = items.filter { it.kind != MediaIndex.IMAGE }; ui.car.play(playable, playable.indexOf(m)); ui.push(PlayerPage(ui)) }
    }

    private fun mediaCell(m: CarMedia, i: Int) = FrameLayout(c).apply {
        background = ui.round(CarTheme.surface, 16); clipToOutline = true; isClickable = true; setOnClickListener { open(i) }
        val img = ImageView(c).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        addView(img, FrameLayout.LayoutParams(-1, -1)); ui.thumb(m.uri, img, 384, 216)
        val label = if (m.kind == MediaIndex.VIDEO) "▶ ${formatDuration(m.durationMs)}" else ""
        if (label.isNotBlank()) addView(ui.text(label, 15f, Color.WHITE, bold = true).apply {
            setBackgroundColor(Color.argb(170, 0, 0, 0)); setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4))
        }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END))
    }

    private fun audioRow(m: CarMedia, i: Int) = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = ui.round(CarTheme.surface, 16); isClickable = true; setOnClickListener { open(i) }
        setPadding(ui.dp(18), 0, ui.dp(18), 0)
        addView(ui.text("♪", 24f, CarTheme.violet), LinearLayout.LayoutParams(ui.dp(40), -2))
        addView(ui.text(m.title.substringBeforeLast('.'), 18f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(ui.text(formatDuration(m.durationMs), 16f, CarTheme.muted))
    }
}

/** Папка, выбранная на телефоне через «Медиатеку» (SAF): вложенные папки, видео, музыка, фото. */
class SafPage(ui: CarUi, private val folder: Uri?, override val title: String) : CarPage(ui) {
    private val box = FrameLayout(ui.context)
    override fun build(): View {
        box.addView(ui.message("Загрузка…"))
        val repo = FileRepository(c)
        ui.load({ val root = folder ?: repo.root(); root?.let { repo.children(it) } }) { r ->
            val list = r.getOrNull()
            box.removeAllViews()
            when {
                r.isFailure -> box.addView(ui.message("Папка недоступна: ${r.exceptionOrNull()?.message}"))
                list == null -> box.addView(ui.message("Папка не выбрана.\n\nНа телефоне: CarFiles → Медиатека → выбрать папку."))
                else -> {
                    val media = list.filter { !it.directory && it.kind in listOf("video", "audio", "image") }
                        .map { CarMedia(it.uri, it.name, it.kind) }
                    val cells = list.filter { it.directory }.map { d -> ui.tile("🗂", d.name, CarTheme.green) { ui.push(SafPage(ui, d.uri, d.name)) } } +
                        media.mapIndexed { i, m -> ui.tile(if (m.kind == "video") "▶" else if (m.kind == "audio") "♪" else "🖼", m.title, CarTheme.accent) { open(media, i) } }
                    box.addView(if (cells.isEmpty()) ui.message("Здесь нет медиафайлов") else ui.grid(4, 170, cells), FrameLayout.LayoutParams(-1, -1))
                }
            }
        }
        return box
    }

    private fun open(media: List<CarMedia>, i: Int) {
        val m = media[i]
        if (m.kind == "image") { val photos = media.filter { it.kind == "image" }; ui.push(PhotoPage(ui, photos, photos.indexOf(m))) }
        else { val playable = media.filter { it.kind != "image" }; ui.car.play(playable, playable.indexOf(m)); ui.push(PlayerPage(ui)) }
    }
}

// ============================== Плеер ==============================

class PlayerPage(ui: CarUi) : CarPage(ui) {
    override val title = "Плеер"
    override val fullscreen = true
    private lateinit var videoBox: FrameLayout
    private lateinit var video: TextureView
    private lateinit var cover: TextView
    private lateinit var controls: LinearLayout
    private lateinit var playButton: TextView
    private lateinit var time: TextView
    private lateinit var name: TextView
    private var videoW = 0
    private var videoH = 0
    private val hide = Runnable { if (ui.car.player.isPlaying && ui.car.isVideo) controls.visibility = View.GONE }
    private val tick = object : Runnable { override fun run() { updateTime(); ui.main.postDelayed(this, 500) } }
    private val sizeListener = object : Player.Listener {
        override fun onVideoSizeChanged(videoSize: VideoSize) {
            videoW = (videoSize.width * videoSize.pixelWidthHeightRatio).toInt(); videoH = videoSize.height; layoutVideo()
        }
    }

    override fun build(): View {
        val root = FrameLayout(c).apply { setBackgroundColor(Color.BLACK); isClickable = true; setOnClickListener { toggleControls() } }
        videoBox = FrameLayout(c)
        video = TextureView(c)
        videoBox.addView(video, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        videoBox.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> layoutVideo() }
        root.addView(videoBox, FrameLayout.LayoutParams(-1, -1))
        cover = ui.text("♪", 120f, CarTheme.violet).apply { gravity = Gravity.CENTER }
        root.addView(cover, FrameLayout.LayoutParams(-1, -1))

        controls = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12)); setBackgroundColor(Color.argb(150, 0, 0, 0))
            addView(ui.pill("‹  Назад") { ui.back() }, LinearLayout.LayoutParams(-2, ui.dp(56)))
            name = ui.text("", 20f, Color.WHITE, bold = true).apply { setPadding(ui.dp(18), 0, ui.dp(18), 0); maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
            addView(name, LinearLayout.LayoutParams(0, -2, 1f))
        }
        val bottom = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(16)); setBackgroundColor(Color.argb(150, 0, 0, 0))
            fun btn(s: String, action: () -> Unit) = addView(ui.pill(s) { action(); showControls() }, LinearLayout.LayoutParams(ui.dp(120), ui.dp(64)).apply { setMargins(ui.dp(8), 0, ui.dp(8), 0) })
            btn("⏮") { ui.car.previous() }
            btn("−15") { ui.car.seekBy(-15_000) }
            playButton = ui.pill("❚❚", CarTheme.accent) { ui.car.togglePlay(); showControls() }
            addView(playButton, LinearLayout.LayoutParams(ui.dp(140), ui.dp(64)).apply { setMargins(ui.dp(8), 0, ui.dp(8), 0) })
            btn("+15") { ui.car.seekBy(15_000) }
            btn("⏭") { ui.car.next() }
            time = ui.text("", 18f, Color.WHITE, bold = true).apply { setPadding(ui.dp(20), 0, 0, 0) }
            addView(time)
        }
        controls.addView(top, LinearLayout.LayoutParams(-1, -2))
        controls.addView(View(c), LinearLayout.LayoutParams(-1, 0, 1f))
        controls.addView(bottom, LinearLayout.LayoutParams(-1, -2))
        root.addView(controls, FrameLayout.LayoutParams(-1, -1))
        return root
    }

    override fun onShow() {
        ui.car.player.setVideoTextureView(video)
        ui.car.player.addListener(sizeListener)
        ui.car.player.videoSize.let { if (it.width > 0) { videoW = (it.width * it.pixelWidthHeightRatio).toInt(); videoH = it.height; layoutVideo() } }
        ui.main.post(tick); onPlayerChanged(); showControls()
    }

    override fun onHide() {
        ui.main.removeCallbacks(tick); ui.main.removeCallbacks(hide)
        ui.car.player.removeListener(sizeListener)
        ui.car.player.clearVideoTextureView(video)
    }

    override fun onPlayerChanged() {
        if (!::playButton.isInitialized) return
        playButton.text = if (ui.car.player.isPlaying) "❚❚" else "▶"
        name.text = ui.car.error ?: ui.car.title
        val isVideo = ui.car.isVideo
        videoBox.visibility = if (isVideo) View.VISIBLE else View.INVISIBLE
        cover.visibility = if (isVideo) View.GONE else View.VISIBLE
        if (!isVideo) controls.visibility = View.VISIBLE
    }

    private fun toggleControls() { if (controls.visibility == View.VISIBLE && ui.car.isVideo) controls.visibility = View.GONE else showControls() }
    private fun showControls() { controls.visibility = View.VISIBLE; ui.main.removeCallbacks(hide); ui.main.postDelayed(hide, 4000) }

    private fun updateTime() {
        val p = ui.car.player
        val d = p.duration
        time.text = formatDuration(p.currentPosition.coerceAtLeast(0)).ifEmpty { "0:00" } + if (d > 0) " / ${formatDuration(d)}" else ""
    }

    private fun layoutVideo() {
        val bw = videoBox.width; val bh = videoBox.height
        if (videoW <= 0 || videoH <= 0 || bw <= 0 || bh <= 0) return
        val scale = minOf(bw.toFloat() / videoW, bh.toFloat() / videoH)
        val w = (videoW * scale).toInt(); val h = (videoH * scale).toInt()
        val lp = video.layoutParams as FrameLayout.LayoutParams
        if (lp.width != w || lp.height != h) video.layoutParams = FrameLayout.LayoutParams(w, h, Gravity.CENTER)
    }
}

// =============================== Фото ===============================

class PhotoPage(ui: CarUi, private val photos: List<CarMedia>, start: Int) : CarPage(ui) {
    override val title = "Фото"
    override val fullscreen = true
    private var index = start.coerceIn(0, (photos.size - 1).coerceAtLeast(0))
    private lateinit var image: ImageView
    private lateinit var counter: TextView

    override fun build(): View {
        val root = FrameLayout(c).apply { setBackgroundColor(Color.BLACK) }
        image = ImageView(c).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        root.addView(image, FrameLayout.LayoutParams(-1, -1))
        val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(View(c).apply { isClickable = true; setOnClickListener { step(-1) } }, LinearLayout.LayoutParams(0, -1, 1f))
        row.addView(View(c).apply { isClickable = true; setOnClickListener { ui.back() } }, LinearLayout.LayoutParams(0, -1, 1f))
        row.addView(View(c).apply { isClickable = true; setOnClickListener { step(1) } }, LinearLayout.LayoutParams(0, -1, 1f))
        root.addView(row, FrameLayout.LayoutParams(-1, -1))
        root.addView(ui.pill("‹  Назад") { ui.back() }, FrameLayout.LayoutParams(-2, ui.dp(56), Gravity.TOP or Gravity.START).apply { setMargins(ui.dp(16), ui.dp(16), 0, 0) })
        counter = ui.text("", 18f, Color.WHITE, bold = true).apply { setBackgroundColor(Color.argb(150, 0, 0, 0)); setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(6)) }
        root.addView(counter, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = ui.dp(16) })
        root.addView(ui.text("‹", 64f, Color.argb(160, 255, 255, 255)), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL or Gravity.START).apply { marginStart = ui.dp(20) })
        root.addView(ui.text("›", 64f, Color.argb(160, 255, 255, 255)), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL or Gravity.END).apply { marginEnd = ui.dp(20) })
        show(); return root
    }

    private fun step(d: Int) { if (photos.isEmpty()) return; index = (index + d + photos.size) % photos.size; show() }

    private fun show() {
        if (photos.isEmpty()) return
        val m = photos[index]
        counter.text = "${index + 1} / ${photos.size}"
        val maxSide = 1920
        ui.load({
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, m.uri)) { decoder, info, _ ->
                val s = minOf(1.0, maxSide.toDouble() / maxOf(info.size.width, info.size.height))
                decoder.setTargetSize(maxOf(1, (info.size.width * s).toInt()), maxOf(1, (info.size.height * s).toInt()))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }) { r -> if (photos.getOrNull(index) == m) r.getOrNull()?.let { image.setImageBitmap(it) } }
    }
}

// ============================ Браузер ============================

/** Веб-страница прямо на экране машины: YouTube, Rutube, любой сайт. Поиск — экранной клавиатурой. */
class WebPage(ui: CarUi, override val title: String, private val home: String, private val searchPrefix: String) : CarPage(ui) {
    private lateinit var web: WebView
    private lateinit var frame: FrameLayout
    private var custom: View? = null
    private var customCallback: WebChromeClient.CustomViewCallback? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun build(): View {
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val tools = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; setPadding(ui.dp(12), 0, ui.dp(12), ui.dp(8)) }
        fun tool(s: String, a: () -> Unit) = tools.addView(ui.pill(s) { a() }, LinearLayout.LayoutParams(-2, ui.dp(52)).apply { marginEnd = ui.dp(10) })
        tool("🔍  Поиск") { ui.push(KeyboardPage(ui) { q -> web.loadUrl(searchPrefix + URLEncoder.encode(q, "UTF-8")) }) }
        tool("⌂  Главная") { web.loadUrl(home) }
        tool("⟳") { web.reload() }
        tool("⛶  Во весь экран") { enterFullscreenVideo() }
        col.addView(tools, LinearLayout.LayoutParams(-1, -2))
        frame = FrameLayout(c)
        web = WebView(c)
        web.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            allowFileAccess = false; allowContentAccess = false
            useWideViewPort = true; loadWithOverviewMode = true
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val s = request.url.scheme
                return !(s == "https" || s == "http")      // intent://, vnd.youtube:// и т. п. не открываем
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null || custom != null) { callback?.onCustomViewHidden(); return }
                custom = view; customCallback = callback
                frame.addView(view, FrameLayout.LayoutParams(-1, -1))
                ui.setFullscreen(true)
            }
            override fun onHideCustomView() { exitCustom() }
        }
        frame.addView(web, FrameLayout.LayoutParams(-1, -1))
        col.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
        web.loadUrl(home)
        return col
    }

    /** Запросить полноэкранный режим у видео на странице (как кнопка ⛶ в плеере сайта). */
    private fun enterFullscreenVideo() {
        web.evaluateJavascript("(function(){var v=document.querySelector('video');if(!v)return;" +
            "var e=v.closest('.html5-video-player')||v.parentElement||v;(e.requestFullscreen||e.webkitRequestFullscreen).call(e);v.play();})()", null)
    }

    private fun exitCustom() {
        custom?.let { frame.removeView(it) }; custom = null
        customCallback?.onCustomViewHidden(); customCallback = null
        ui.setFullscreen(false)
    }

    override fun onBack(): Boolean {
        if (custom != null) { exitCustom(); return true }
        if (::web.isInitialized && web.canGoBack()) { web.goBack(); return true }
        return false
    }

    override fun onShow() { if (::web.isInitialized) web.onResume() }
    override fun onHide() { if (::web.isInitialized && custom == null) web.onPause() }
    override fun onDestroy() {
        if (!::web.isInitialized) return
        exitCustom()
        web.evaluateJavascript("document.querySelectorAll('video,audio').forEach(function(v){v.pause()})", null)
        (web.parent as? ViewGroup)?.removeView(web); web.destroy()
    }
}

/** Экранная клавиатура (на экране машины системная клавиатура не появляется). */
class KeyboardPage(ui: CarUi, private val onDone: (String) -> Unit) : CarPage(ui) {
    override val title = "Поиск"
    private val ru = listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю")
    private val en = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private var russian = true
    private val typed = StringBuilder()
    private lateinit var field: TextView
    private lateinit var keys: LinearLayout

    override fun build(): View {
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(12)) }
        field = ui.text("", 26f, CarTheme.text, bold = true).apply {
            background = ui.round(CarTheme.surface, 18); setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(12)); maxLines = 1; ellipsize = TextUtils.TruncateAt.START
        }
        col.addView(field, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ui.dp(10) })
        keys = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(keys, LinearLayout.LayoutParams(-1, 0, 1f))
        render(); return col
    }

    private fun render() {
        field.text = if (typed.isEmpty()) "Введите запрос…" else typed
        field.setTextColor(if (typed.isEmpty()) CarTheme.muted else CarTheme.text)
        keys.removeAllViews()
        (listOf("1234567890") + if (russian) ru else en).forEach { line -> keys.addView(row(line.map { it.toString() }), LinearLayout.LayoutParams(-1, 0, 1f)) }
        val last = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        fun add(s: String, w: Float, color: Int = CarTheme.surfaceHi, a: () -> Unit) =
            last.addView(ui.pill(s, color) { a(); render() }.apply { textSize = 20f }, LinearLayout.LayoutParams(0, -1, w).apply { setMargins(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4)) })
        add(if (russian) "EN" else "RU", 1.2f) { russian = !russian }
        add("Пробел", 4f) { typed.append(' ') }
        add("⌫", 1.2f) { if (typed.isNotEmpty()) typed.deleteCharAt(typed.lastIndex) }
        add("Найти", 2f, CarTheme.accent) { val q = typed.toString().trim(); if (q.isNotEmpty()) { ui.back(); onDone(q) } }
        keys.addView(last, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun row(chars: List<String>) = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        chars.forEach { ch ->
            addView(ui.pill(ch) { typed.append(ch); render() }.apply { textSize = 22f; setPadding(0, 0, 0, 0) },
                LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4)) })
        }
    }
}

// ============================ Трансляция ============================

class MirrorPage(ui: CarUi) : CarPage(ui) {
    override val title = "Экран телефона"
    private lateinit var image: ImageView
    private lateinit var hint: TextView
    private val decoding = AtomicBoolean(false)
    @Volatile private var shownSeq = -1L
    private val listener: (Frame) -> Unit = { decode(it) }
    private val tick = object : Runnable { override fun run() { refresh(); ui.main.postDelayed(this, 500) } }

    override fun build(): View {
        val root = FrameLayout(c).apply { setBackgroundColor(Color.BLACK) }
        image = ImageView(c).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        hint = ui.message("Трансляция экрана не запущена.\n\nНа телефоне: CarFiles → Трансляция экрана → Начать.")
        root.addView(image, FrameLayout.LayoutParams(-1, -1)); root.addView(hint, FrameLayout.LayoutParams(-1, -1))
        return root
    }

    override fun onShow() { ProjectionState.addListener(listener); ui.main.post(tick) }
    override fun onHide() { ProjectionState.removeListener(listener); ui.main.removeCallbacks(tick) }

    private fun refresh() {
        val running = ProjectionState.running
        hint.visibility = if (running) View.GONE else View.VISIBLE
        image.visibility = if (running) View.VISIBLE else View.GONE
        if (running) ProjectionState.latest?.let { if (it.seq != shownSeq) decode(it) } else shownSeq = -1L
    }

    private fun decode(f: Frame) {
        if (f.seq == shownSeq || !decoding.compareAndSet(false, true)) return
        ui.load({ BitmapFactory.decodeByteArray(f.jpeg, 0, f.jpeg.size) }) { r ->
            decoding.set(false)
            r.getOrNull()?.let { image.setImageBitmap(it); shownSeq = f.seq }
        }
    }
}
