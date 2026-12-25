package com.marcosbox.boxmisura

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Passa alle altre app un singolo file della cartella `cache/condivisi`: la foto da scattare
 * o un file da condividere. Il permesso vale solo per l'indirizzo consegnato con l'Intent.
 */
class FilesProvider : ContentProvider() {
    override fun onCreate() = true

    private fun file(uri: Uri): File {
        val name = uri.lastPathSegment ?: throw FileNotFoundException()
        if (uri.pathSegments.size != 1 || name.contains('/') || name.startsWith(".")) throw FileNotFoundException(name)
        return File(dir(context ?: throw FileNotFoundException()), name)
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.parseMode(mode))

    override fun getType(uri: Uri) = when (uri.lastPathSegment?.substringAfterLast('.')?.lowercase()) {
        "jpg" -> "image/jpeg"
        "png" -> "image/png"
        "pdf" -> "application/pdf"
        "csv" -> "text/csv"
        "dxf" -> "application/dxf"
        else -> "application/octet-stream"
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor {
        val f = file(uri)
        val cols = (projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }
        return MatrixCursor(cols.toTypedArray()).apply { addRow(cols.map { if (it == OpenableColumns.SIZE) f.length() else f.name }) }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0

    companion object {
        fun dir(c: Context) = File(c.cacheDir, "condivisi").apply { mkdirs() }
        fun uri(c: Context, f: File): Uri = Uri.Builder().scheme("content").authority("${c.packageName}.files").appendPath(f.name).build()
    }
}
