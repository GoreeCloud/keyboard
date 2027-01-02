package com.goreecloud.keyboard.qa

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import java.io.FileNotFoundException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Test-only read-only document source for the real Android picker. It serves one
 * approved dictionary pack, one altered copy and one approved copy that is held back
 * until released, and counts every open. */
class QaDocumentsProvider : DocumentsProvider() {
    override fun onCreate() = true

    override fun queryRoots(projection: Array<out String>?): Cursor =
        MatrixCursor(projection ?: ROOT_COLUMNS).apply {
            newRow().add(Root.COLUMN_ROOT_ID, "qa").add(Root.COLUMN_DOCUMENT_ID, ROOT)
                .add(Root.COLUMN_TITLE, TITLE).add(Root.COLUMN_FLAGS, Root.FLAG_LOCAL_ONLY)
                .add(Root.COLUMN_MIME_TYPES, "*/*").add(Root.COLUMN_ICON, android.R.drawable.ic_menu_agenda)
        }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor =
        MatrixCursor(projection ?: DOCUMENT_COLUMNS).apply { describe(documentId) }

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor =
        MatrixCursor(projection ?: DOCUMENT_COLUMNS).apply {
            if (parentDocumentId != ROOT) throw FileNotFoundException()
            describe(APPROVED); describe(ALTERED); describe(DELAYED)
        }

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException()
        val bytes = content(documentId)
        synchronized(opened) { opened.add(documentId) }
        val (read, write) = ParcelFileDescriptor.createPipe()
        val hold = if (documentId == DELAYED) gate else null
        Thread {
            runCatching {
                ParcelFileDescriptor.AutoCloseOutputStream(write).use {
                    hold?.await(30, TimeUnit.SECONDS)
                    it.write(bytes)
                }
                synchronized(opened) { served.add(documentId) }
            }
        }.start()
        return read
    }

    private fun content(id: String): ByteArray {
        val approved = requireNotNull(context).assets.open(APPROVED).use { it.readBytes() }
        return when (id) {
            APPROVED, DELAYED -> approved
            // Still well formed: only the reviewed digest can tell it apart.
            ALTERED -> approved + "zzz\n".toByteArray()
            else -> throw FileNotFoundException()
        }
    }

    private fun MatrixCursor.describe(id: String) {
        val folder = id == ROOT
        newRow().add(Document.COLUMN_DOCUMENT_ID, id)
            .add(Document.COLUMN_DISPLAY_NAME, if (folder) TITLE else id)
            .add(Document.COLUMN_MIME_TYPE, if (folder) Document.MIME_TYPE_DIR else "application/octet-stream")
            .add(Document.COLUMN_FLAGS, 0)
            .add(Document.COLUMN_SIZE, if (folder) null else content(id).size.toLong())
            .add(Document.COLUMN_LAST_MODIFIED, null)
    }

    companion object {
        const val TITLE = "QA synthetic documents"
        const val APPROVED = "networking-1.gcdict"
        const val ALTERED = "altered-1.gcdict"
        const val DELAYED = "delayed-1.gcdict"
        private const val ROOT = "root"
        private val ROOT_COLUMNS = arrayOf(Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE,
            Root.COLUMN_FLAGS, Root.COLUMN_MIME_TYPES, Root.COLUMN_ICON)
        private val DOCUMENT_COLUMNS = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_FLAGS, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
        private val opened = mutableListOf<String>()
        private val served = mutableListOf<String>()
        @Volatile private var gate = CountDownLatch(0)
        fun hold() { gate = CountDownLatch(1) }
        fun release() = gate.countDown()
        fun served(): List<String> = synchronized(opened) { served.toList() }
        fun opens(): List<String> = synchronized(opened) { opened.toList() }
        fun reset() = synchronized(opened) { opened.clear(); served.clear() }
    }
}
