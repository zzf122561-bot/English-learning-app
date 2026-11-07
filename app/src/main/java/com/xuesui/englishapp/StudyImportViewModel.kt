package com.xuesui.englishapp

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xuesui.englishapp.feature.wordMemoryDocuments
import com.xuesui.englishapp.media.importStudyPackage
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class StudyImportState(val busy: Boolean = false, val message: String? = null)

internal class StudyImportViewModel(private val app: Application) : AndroidViewModel(app) {
    val documents = wordMemoryDocuments(app)
    private val mutableState = MutableStateFlow(StudyImportState())
    val state = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    LegacyGenerationCleanup.run(app.noBackupFilesDir, File(app.noBackupFilesDir, "saber-upgrades"))
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                if (!mutableState.value.busy) mutableState.value = StudyImportState(message = "旧语音资源尚未完全清理，下次启动将继续；学习和词典数据已保留。")
            }
        }
    }

    fun import(uri: Uri) {
        if (mutableState.value.busy) return
        mutableState.value = StudyImportState(busy = true, message = "正在校验并导入学习包…")
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    try { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    catch (_: SecurityException) { /* A provider may offer only a temporary read grant. */ }
                    val input = app.contentResolver.openInputStream(uri) ?: error("无法打开所选文件")
                    input.use { importStudyPackage(app, it, documents) }
                }
                mutableState.value = StudyImportState(message = if (result.created) "已导入 ${result.paragraphCount} 段，可在学习页阅读和播放。" else "已更新 ${result.paragraphCount} 段音频，原学习进度已保留。")
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (problem: Exception) {
                mutableState.value = StudyImportState(message = "学习包导入失败：${problem.message ?: "请检查文件后重试"}")
            }
        }
    }

    fun dismissMessage() { if (!mutableState.value.busy) mutableState.value = StudyImportState() }
}
