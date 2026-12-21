package com.kaique.acmodvalidator

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

data class CarEntry(
    val id: String,
    val skins: List<String>,
    val hasDataAcd: Boolean,
    val hasDataFolder: Boolean,
    val sfxBanks: List<String>
)

data class TrackEntry(
    val id: String,
    val layouts: List<String>
)

data class ContentIndex(
    val cars: List<CarEntry>,
    val tracks: List<TrackEntry>
)

object ContentScanner {
    private data class ChildDoc(val docId: String, val name: String, val isDir: Boolean)

    fun scan(context: Context, treeUri: Uri): ContentIndex {
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootChildren = listChildren(context, treeUri, rootDocId)

        val contentDocId = when {
            rootChildren.any { it.isDir && it.name.equals("cars", true) } &&
                rootChildren.any { it.isDir && it.name.equals("tracks", true) } -> rootDocId
            else -> rootChildren.firstOrNull { it.isDir && it.name.equals("content", true) }?.docId
        } ?: return ContentIndex(emptyList(), emptyList())

        val contentChildren = listChildren(context, treeUri, contentDocId)
        val carsDocId = contentChildren.firstOrNull { it.isDir && it.name.equals("cars", true) }?.docId
        val tracksDocId = contentChildren.firstOrNull { it.isDir && it.name.equals("tracks", true) }?.docId

        val cars = if (carsDocId != null) {
            listChildren(context, treeUri, carsDocId)
                .filter { it.isDir }
                .sortedBy { it.name.lowercase() }
                .map { carDir ->
                    val items = listChildren(context, treeUri, carDir.docId)
                    val hasAcd = items.any { !it.isDir && it.name.equals("data.acd", true) }
                    val hasData = items.any { it.isDir && it.name.equals("data", true) }
                    val skinsDir = items.firstOrNull { it.isDir && it.name.equals("skins", true) }
                    val skins = if (skinsDir != null) {
                        listChildren(context, treeUri, skinsDir.docId)
                            .filter { it.isDir }
                            .map { it.name }
                            .sorted()
                    } else emptyList()
                    val sfxDir = items.firstOrNull { it.isDir && it.name.equals("sfx", true) }
                    val banks = if (sfxDir != null) {
                        listChildren(context, treeUri, sfxDir.docId)
                            .filter { !it.isDir && it.name.endsWith(".bank", true) }
                            .map { it.name.substringBeforeLast('.') }
                            .sorted()
                    } else emptyList()
                    CarEntry(carDir.name, skins, hasAcd, hasData, banks)
                }
        } else emptyList()

        val tracks = if (tracksDocId != null) {
            listChildren(context, treeUri, tracksDocId)
                .filter { it.isDir }
                .sortedBy { it.name.lowercase() }
                .map { trackDir ->
                    val items = listChildren(context, treeUri, trackDir.docId)
                    val layouts = items
                        .filter {
                            !it.isDir &&
                                it.name.lowercase().startsWith("models_") &&
                                it.name.lowercase().endsWith(".ini")
                        }
                        .map { it.name.drop(7).dropLast(4) }
                        .sorted()
                    TrackEntry(trackDir.name, layouts)
                }
        } else emptyList()

        return ContentIndex(cars, tracks)
    }

    private fun listChildren(context: Context, treeUri: Uri, parentDocId: String): List<ChildDoc> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        val out = mutableListOf<ChildDoc>()
        try {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val docId = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2) ?: ""
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    out.add(ChildDoc(docId, name, isDir))
                }
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return out
    }
}
