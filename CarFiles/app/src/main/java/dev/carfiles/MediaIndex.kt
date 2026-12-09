package dev.carfiles

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

/** Один медиафайл для экрана машины. */
data class CarMedia(val uri: Uri, val title: String, val kind: String, val durationMs: Long = 0L)

/** Папка (альбом) медиатеки телефона: «Camera», «Download», «Telegram Video» и т. п. */
data class MediaFolder(val id: String, val name: String, val items: List<CarMedia>)

/**
 * Медиатека телефона через MediaStore — как у аналогов: видео, фото и музыка по папкам, без выбора папки вручную.
 * Нужны разрешения READ_MEDIA_* (Android 13+) или READ_EXTERNAL_STORAGE (до Android 12).
 */
object MediaIndex {
    const val VIDEO = "video"
    const val IMAGE = "image"
    const val AUDIO = "audio"

    fun permissions(): Array<String> = if (Build.VERSION.SDK_INT >= 33)
        arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_AUDIO)
    else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

    fun granted(context: Context, kind: String): Boolean {
        val p = if (Build.VERSION.SDK_INT >= 33) when (kind) {
            VIDEO -> Manifest.permission.READ_MEDIA_VIDEO
            IMAGE -> Manifest.permission.READ_MEDIA_IMAGES
            else -> Manifest.permission.READ_MEDIA_AUDIO
        } else Manifest.permission.READ_EXTERNAL_STORAGE
        if (context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED) return true
        // Android 14+: «выбрать фото и видео» — частичный доступ тоже считаем доступом.
        return Build.VERSION.SDK_INT >= 34 && kind != AUDIO &&
            context.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
    }

    /** Все папки с файлами данного типа, новые сверху. Вызывать не на главном потоке. */
    fun folders(context: Context, kind: String): List<MediaFolder> {
        val collection = when (kind) {
            VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            else -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val columns = mutableListOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.BUCKET_ID, MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
        if (kind != IMAGE) columns += MediaStore.MediaColumns.DURATION
        val selection = if (kind == AUDIO) "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} > 30000" else null
        val groups = LinkedHashMap<String, Pair<String, MutableList<CarMedia>>>()
        context.contentResolver.query(collection, columns.toTypedArray(), selection, null,
            "${MediaStore.MediaColumns.DATE_MODIFIED} DESC")?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val bucketCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
            val bucketNameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val durCol = c.getColumnIndex(MediaStore.MediaColumns.DURATION)
            while (c.moveToNext()) {
                val uri = ContentUris.withAppendedId(collection, c.getLong(idCol))
                val bucket = c.getString(bucketCol) ?: "-"
                val bucketName = c.getString(bucketNameCol) ?: "Без папки"
                val item = CarMedia(uri, c.getString(nameCol) ?: "Без имени", kind, if (durCol >= 0) c.getLong(durCol) else 0L)
                groups.getOrPut(bucket) { bucketName to mutableListOf() }.second.add(item)
            }
        }
        return groups.map { (id, v) -> MediaFolder(id, v.first, v.second) }
    }
}

fun formatDuration(ms: Long): String {
    if (ms <= 0) return ""
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
