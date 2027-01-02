package com.marcosbox.boxmisura

import android.content.Context
import android.content.SharedPreferences
import com.marcosbox.boxmisura.core.Building
import com.marcosbox.boxmisura.core.Project
import com.marcosbox.boxmisura.core.tr
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Progetti salvati: una cartella ciascuno, con `project.json`, la foto e la miniatura. */
object Store {
    private lateinit var root: File
    private lateinit var prefs: SharedPreferences

    fun init(c: Context) {
        root = File(c.filesDir, "progetti").apply { mkdirs() }
        prefs = c.getSharedPreferences("boxmisura", Context.MODE_PRIVATE)
    }

    /** `dark` (predefinito, come nelle altre app di Marco's Box), `light` o `system`. */
    var theme: String
        get() = prefs.getString("theme", "dark") ?: "dark"
        set(v) = prefs.edit().putString("theme", v).apply()

    /** Intestazione dei PDF: vale per tutti i progetti. */
    var studioName: String
        get() = prefs.getString("studio", "") ?: ""
        set(v) = prefs.edit().putString("studio", v).apply()
    var studioLines: String
        get() = prefs.getString("studioLines", "") ?: ""
        set(v) = prefs.edit().putString("studioLines", v).apply()
    val logo get() = File(root.parentFile, "logo.png")

    class Entry(val id: String, val building: Building, val modified: Long)

    fun list(): List<Entry> = root.listFiles().orEmpty().mapNotNull { d ->
        val f = File(d, JSON)
        runCatching { Entry(d.name, Building.fromJson(f.readText()), f.lastModified()) }.getOrNull()
    }.sortedByDescending { it.modified }

    fun load(id: String): Building = Building.fromJson(File(dir(id), JSON).readText())
    fun photo(id: String, p: Project) = File(dir(id), safe(p.photo))
    fun thumb(id: String) = File(dir(id), "thumb.jpg")
    fun dir(id: String) = File(root, safe(id))

    /** I nomi arrivano anche da file ricevuti: mai uscire dalla cartella del progetto. */
    private fun safe(name: String) = name.also { require(it.isNotEmpty() && !it.startsWith(".") && it.none { c -> c == '/' || c == '\\' }) }

    fun create(): String = UUID.randomUUID().toString().also { File(root, it).mkdirs() }

    @Synchronized fun save(id: String, b: Building) {
        val d = dir(id)
        if (!d.exists()) return // eliminato nel frattempo
        val tmp = File(d, "$JSON.tmp")
        tmp.writeText(b.toJson())
        if (!tmp.renameTo(File(d, JSON))) throw java.io.IOException(d.path)
    }

    fun delete(id: String) { dir(id).deleteRecursively() }

    /** File `.boxmisura`, lo stesso della versione per computer. */
    fun export(id: String, b: Building, out: OutputStream) = ZipOutputStream(out).use { z ->
        z.putNextEntry(ZipEntry(JSON))
        z.write(b.toJson().toByteArray())
        z.closeEntry()
        for (p in b.sheets) {
            z.putNextEntry(ZipEntry(p.photo))
            photo(id, p).inputStream().use { it.copyTo(z) }
            z.closeEntry()
        }
    }

    /** Restituisce l'identificativo del nuovo progetto; se il file non è valido non lascia nulla. */
    fun import(input: InputStream): String {
        val id = create()
        try {
            var b: Building? = null
            ZipInputStream(input).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    if (e.isDirectory) continue
                    val f = File(dir(id), if (e.name == JSON) JSON else safe(e.name))
                    f.outputStream().use { o ->
                        val buf = ByteArray(65536)
                        var total = 0L
                        while (true) {
                            val n = z.read(buf)
                            if (n < 0) break
                            total += n
                            require(total < MAX) { "zip" }
                            o.write(buf, 0, n)
                        }
                    }
                    if (e.name == JSON) b = Building.fromJson(f.readText())
                }
            }
            val building = requireNotNull(b)
            for (p in building.sheets) {
                require(photo(id, p).exists())
                Images.check(photo(id, p), p)
            }
            Images.thumbnail(photo(id, building.sheets[0]), thumb(id))
            return id
        } catch (e: Exception) {
            delete(id)
            throw IllegalArgumentException(tr("Il file non è un progetto BoxMisura valido.", "The file is not a valid BoxMisura project."), e)
        }
    }

    private const val JSON = "project.json"
    private const val MAX = 300L shl 20
}
