package com.xuesui.englishapp.media

import android.content.Context
import android.system.Os
import android.system.OsConstants
import com.xuesui.englishapp.contracts.StudyDocumentGateway
import com.xuesui.englishapp.contracts.StudyPackageImportResult
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Takes ownership of input and closes it on success, failure and cancellation. All package IO is off main. */
suspend fun importStudyPackage(context: Context, input: InputStream, documents: StudyDocumentGateway): StudyPackageImportResult {
    var handedOff = false
    try {
        return withContext(Dispatchers.IO) { handedOff = true; MediaRegistry.get(context).store.import(input, documents) }
    } finally {
        if (!handedOff) withContext(NonCancellable + Dispatchers.IO) { input.close() }
    }
}

/** Call on host startup with the same gateway used by import. Never resumes playback. Idempotent. */
suspend fun recoverStudyPackages(context: Context, documents: StudyDocumentGateway) =
    MediaRegistry.get(context).store.recover(documents)

/** Explicit user action, or host document-deletion hook. Does not edit/delete any learning record. */
suspend fun removeStudyPackageAudio(context: Context, articleId: String) = MediaRegistry.get(context).store.removeAudio(articleId)

internal fun androidMediaStore(context: Context) = MediaStore(File(context.noBackupFilesDir, "study-media-v1"), syncDirectory = { directory ->
    val fd = Os.open(directory.absolutePath, OsConstants.O_RDONLY, 0)
    try { Os.fsync(fd) } finally { Os.close(fd) }
})
