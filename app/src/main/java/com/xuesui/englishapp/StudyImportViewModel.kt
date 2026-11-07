package com.xuesui.englishapp

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xuesui.englishapp.feature.wordMemoryDocuments
import com.xuesui.englishapp.media.importStudyPackage
import com.xuesui.englishapp.media.recoverStudyPackages
import com.xuesui.englishapp.media.removeStudyPackageAudio
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class StudyImportState(val busy: Boolean = false, val message: String? = null)

internal class StudyImportViewModel(private val app: Application) : AndroidViewModel(app) {
    val documents = wordMemoryDocuments(app)
    private val mutableState = MutableStateFlow(StudyImportState())
    val state = mutableState.asStateFlow()
    private val operations = Mutex()
    private val audioCleanup = PendingAudioCleanup(File(app.noBackupFilesDir, "saber-upgrades/pending-audio-cleanup"))

    init {
        viewModelScope.launch {
            try {
                operations.withLock {
                    withContext(Dispatchers.IO) {
                        LegacyGenerationCleanup.run(app.noBackupFilesDir, File(app.noBackupFilesDir, "saber-upgrades"))
                        recoverStudyPackages(app, documents)
                        retryAudioCleanup()
                    }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                if (!mutableState.value.busy) mutableState.value = StudyImportState(message = "音频维护未完成，下次启动将重试；原学习和词典数据已保留。")
            }
        }
    }

    fun import(uri: Uri) {
        if (mutableState.value.busy) return
        mutableState.value = StudyImportState(busy = true, message = "正在校验并导入学习包…")
        viewModelScope.launch {
            try {
                val result = operations.withLock {
                    withContext(Dispatchers.IO) {
                        try { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                        catch (_: SecurityException) { /* A provider may offer only a temporary read grant. */ }
                        val input = app.contentResolver.openInputStream(uri) ?: error("无法打开所选文件")
                        input.use { importStudyPackage(app, it, documents) }.also { retryAudioCleanup() }
                    }
                }
                mutableState.value = StudyImportState(message = if (result.created) "已导入 ${result.paragraphCount} 段，可在学习页阅读和播放。" else "已更新 ${result.paragraphCount} 段音频，原学习进度已保留。")
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (problem: Exception) {
                mutableState.value = StudyImportState(message = "学习包导入失败：${problem.message ?: "请检查文件后重试"}")
            }
        }
    }

    fun documentDeleted(@Suppress("UNUSED_PARAMETER") documentId: String, articleId: String?) {
        if (articleId == null) return
        // Start the handoff now; ordinary Activity teardown must not lose a confirmed deletion.
        // Process death before this private journal commits remains a non-atomic cross-module window.
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                withContext(NonCancellable + Dispatchers.IO) {
                    operations.withLock {
                        audioCleanup.enqueue(articleId)
                        retryAudioCleanup()
                    }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                if (!mutableState.value.busy) mutableState.value = StudyImportState(message = "文章已删除，但关联音频的清理登记未完成；现有可播放音频已保留。")
            }
        }
    }

    private suspend fun retryAudioCleanup() {
        val failures = drainPendingAudio(audioCleanup, { documents.findByArticleId(it) != null }, { removeStudyPackageAudio(app, it) })
        if (failures > 0 && !mutableState.value.busy) mutableState.value = StudyImportState(message = "有 $failures 项音频清理等待重试，已有学习内容和可用音频均已保留。")
    }

    fun dismissMessage() { if (!mutableState.value.busy) mutableState.value = StudyImportState() }
}
