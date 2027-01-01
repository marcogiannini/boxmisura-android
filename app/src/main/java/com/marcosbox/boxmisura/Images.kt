package com.marcosbox.boxmisura

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import com.marcosbox.boxmisura.core.Building
import com.marcosbox.boxmisura.core.Project
import com.marcosbox.boxmisura.core.tr
import java.io.File
import java.io.IOException
import java.io.InputStream

/** Lettura delle foto, già girate nel verso giusto. */
object Images {
    /** Lato massimo della copia tenuta in memoria: le coordinate restano quelle dell'originale. */
    const val DISPLAY = 3200

    private class Info(val width: Int, val height: Int, val orientation: Int, val focal35: Double?, val mime: String)

    private fun info(f: File): Info {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) throw IOException(tr("Non riesco a leggere questa immagine.", "This image cannot be read."))
        val exif = try { ExifInterface(f.path) } catch (e: IOException) { null }
        val r = exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) ?: 1
        val focal = exif?.getAttributeInt(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0)?.takeIf { it > 0 }?.toDouble()
        val turned = r in 5..8
        return Info(if (turned) o.outHeight else o.outWidth, if (turned) o.outWidth else o.outHeight, r, focal, o.outMimeType ?: "")
    }

    /** Copia ridotta a [max] pixel di lato, nel verso giusto. */
    fun load(f: File, max: Int): Bitmap {
        val i = info(f)
        val o = BitmapFactory.Options()
        val side = maxOf(i.width, i.height)
        while (side / (o.inSampleSize.coerceAtLeast(1) * 2) >= max) o.inSampleSize = o.inSampleSize.coerceAtLeast(1) * 2
        val b = BitmapFactory.decodeFile(f.path, o) ?: throw IOException(tr("Non riesco a leggere questa immagine.", "This image cannot be read."))
        val m = Matrix()
        when (i.orientation) {
            2 -> m.postScale(-1f, 1f)
            3 -> m.postRotate(180f)
            4 -> m.postScale(1f, -1f)
            5 -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            6 -> m.postRotate(90f)
            7 -> { m.postRotate(-90f); m.postScale(-1f, 1f) }
            8 -> m.postRotate(-90f)
        }
        val s = max.toFloat() / maxOf(b.width, b.height)
        if (s < 1f) m.postScale(s, s)
        return if (m.isIdentity) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true).also { if (it !== b) b.recycle() }
    }

    fun check(f: File, p: Project) {
        val i = info(f)
        require(i.width == p.width && i.height == p.height) { "foto" }
    }

    fun thumbnail(f: File, out: File) {
        val b = load(f, 360)
        out.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 82, it) }
        b.recycle()
    }

    /**
     * Copia la foto nella cartella del progetto e restituisce il prospetto da misurare. JPEG, PNG e WebP restano
     * come sono; gli altri formati (HEIC) diventano JPEG, che si apre anche sul computer.
     */
    fun addSheet(id: String, input: InputStream, name: String): Project {
        val dir = Store.dir(id)
        val tmp = File(dir, "originale")
        // Un nome mai usato: la foto di un prospetto eliminato può essere ancora in lettura.
        val base = generateSequence(1) { it + 1 }.map { if (it == 1) "photo" else "photo-$it" }.first { b -> dir.listFiles().orEmpty().none { it.name.substringBeforeLast('.') == b } }
        try {
            tmp.outputStream().use { o -> input.use { it.copyTo(o) } }
            var i = info(tmp)
            val focal = i.focal35
            val ext = when (i.mime) { "image/jpeg" -> "jpg"; "image/png" -> "png"; "image/webp" -> "webp"; else -> null }
            val file = File(dir, "$base.${ext ?: "jpg"}")
            if (ext != null) {
                if (!tmp.renameTo(file)) throw IOException(file.path)
            } else {
                val b = if (Build.VERSION.SDK_INT >= 28) {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(tmp)) { d, inf, _ ->
                        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        val side = maxOf(inf.size.width, inf.size.height)
                        if (side > 4000) d.setTargetSize(inf.size.width * 4000 / side, inf.size.height * 4000 / side)
                    }
                } else load(tmp, 4000)
                file.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                b.recycle()
                i = info(file)
            }
            return Project(name, file.name, i.width, i.height, focal)
        } catch (e: OutOfMemoryError) {
            throw IOException(tr("La foto è troppo grande per la memoria del telefono.", "The photo is too large for this phone's memory."))
        } finally {
            tmp.delete()
        }
    }

    /** Crea un progetto da una foto. */
    fun newProject(input: InputStream, name: String): String {
        val id = Store.create()
        try {
            val p = addSheet(id, input, Building.defaultSheet(1))
            thumbnail(Store.photo(id, p), Store.thumb(id))
            Store.save(id, Building(name, listOf(p)))
            return id
        } catch (e: Throwable) {
            Store.delete(id)
            throw e
        }
    }

    /** Il logo scelto, ridotto: nel PDF occupa pochi centimetri. */
    fun saveLogo(input: InputStream, out: File) {
        val tmp = File(out.parentFile, "logo-originale")
        try {
            tmp.outputStream().use { o -> input.use { it.copyTo(o) } }
            val b = load(tmp, 900)
            out.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            b.recycle()
        } finally {
            tmp.delete()
        }
    }
}
