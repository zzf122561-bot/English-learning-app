package com.xuesui.englishapp.media

import com.xuesui.englishapp.contracts.*
import java.io.File
import java.io.RandomAccessFile
import java.math.BigDecimal

internal const val MIB = 1024L * 1024L
internal data class PackageLimits(
    val archive: Long = 2048 * MIB, val expanded: Long = 2048 * MIB,
    val audio: Long = 256 * MIB, val original: Long = 32 * MIB,
    val manifest: Long = 4 * MIB, val document: Long = 16 * MIB, val reserve: Long = 64 * MIB,
)
internal data class PackageFile(val path: String, val bytes: Long, val sha256: String)
internal data class PackageParagraph(val index: Int, val paragraphId: String, val spokenHash: String, val path: String, val frames: Long)
internal data class PackageManifest(val articleId: String, val paragraphs: List<PackageParagraph>, val files: List<PackageFile>)
internal data class ValidatedPackage(val manifest: PackageManifest, val document: StudyDocument, val revision: String, val directory: File)

internal fun audioPath(index: Int) = "audio/%06d.wav".format(java.util.Locale.ROOT, index + 1)
internal fun allowedPath(path: String): Boolean = path in setOf("manifest.json", "document.json", "original.docx") || Regex("audio/[0-9]{6}\\.wav").matches(path)
internal fun fileLimit(path: String, limits: PackageLimits): Long = when (path) {
    "manifest.json" -> limits.manifest; "document.json" -> limits.document; "original.docx" -> limits.original
    else -> { require(allowedPath(path)) { "不允许的 ZIP 路径" }; limits.audio }
}

internal object PackageFormat {
    fun document(bytes: ByteArray): StudyDocument {
        val json = StrictJson.parse(bytes).obj()
        val paragraphs = json.array("paragraphs")
        require(paragraphs.size in 1..4096) { "段落数超限" }
        return StudyDocument(json.str("title"), paragraphs.map { p ->
            val item = p.obj()
            StudyParagraph(item.int("index"), item.str("english"), item.str("chinese"), item.array("targets").map { t ->
                val target = t.obj()
                StudyTarget(target.str("key"), target.str("english"), target.str("chinese"),
                    target.int("englishStart"), target.int("englishEnd"), target.int("chineseStart"), target.int("chineseEnd"))
            })
        }, json.str("format")).also { StudyIdentity.validate(it) }
    }

    fun manifest(bytes: ByteArray): PackageManifest {
        val json = StrictJson.parse(bytes).obj()
        require(json.str("format") == "saber-study-package-v1" && json.int("schemaVersion") == 1) { "不支持的学习包版本" }
        require(json.str("document") == "document.json" && json.str("originalDocx") == "original.docx") { "清单文件路径错误" }
        val generation = json["generation"].obj()
        require(generation.str("engine") == "kokoro" && Regex("[0-9a-f]{40}").matches(generation.str("modelRevision"))) { "生成来源无效" }
        require(generation.str("voice").isNotBlank() && generation.int("cpuThreads") > 0) { "生成配置无效" }
        require((generation["speed"] as? BigDecimal)?.let { it > BigDecimal.ZERO && it.toDouble().isFinite() } == true) { "生成语速无效" }
        val paragraphs = json.array("paragraphs")
        val files = json.array("files")
        require(paragraphs.size in 1..4096 && files.size == paragraphs.size + 2) { "清单条目数量错误" }
        return PackageManifest(json.hash("articleId"), paragraphs.mapIndexed { index, value ->
            val p = value.obj()
            require(p.int("index") == index && p.str("audioPath") == audioPath(index) && p.long("frames") > 0) { "段落音频清单无效" }
            PackageParagraph(index, p.hash("paragraphId"), p.hash("spokenTextSha256"), p.str("audioPath"), p.long("frames"))
        }, files.map { value ->
            val f = value.obj(); val path = f.str("path")
            require(allowedPath(path) && path != "manifest.json" && f.long("bytes") > 0) { "文件清单无效" }
            PackageFile(path, f.long("bytes"), f.hash("sha256"))
        }).also { manifest ->
            require(manifest.files.map { it.path }.toSet().size == manifest.files.size) { "清单重复文件" }
            require(manifest.files.map { it.path }.toSet() == setOf("document.json", "original.docx") + manifest.paragraphs.map { it.path }) { "清单缺少文件" }
        }
    }

    fun bind(manifest: PackageManifest, document: StudyDocument) {
        require(manifest.articleId == StudyIdentity.articleId(document)) { "正文指纹不匹配" }
        require(manifest.paragraphs.size == document.paragraphs.size) { "段落数不匹配" }
        manifest.paragraphs.zip(document.paragraphs).forEach { (audio, paragraph) ->
            require(audio.paragraphId == StudyIdentity.paragraphId(paragraph) && audio.spokenHash == StudyIdentity.spokenTextSha256(paragraph)) { "音频与正文不匹配：第${paragraph.index + 1}段" }
        }
    }
}

internal fun RandomAccessFile.u16(): Int = readUnsignedByte() or (readUnsignedByte() shl 8)
internal fun RandomAccessFile.u32(): Long = u16().toLong() or (u16().toLong() shl 16)
private fun RandomAccessFile.tag(): String = ByteArray(4).also { readFully(it) }.toString(Charsets.US_ASCII)

internal object WaveValidator {
    fun frames(file: File, checkpoint: () -> Unit = {}): Long = RandomAccessFile(file, "r").use { input ->
        require(input.length() >= 44 && input.tag() == "RIFF" && input.u32() + 8 == input.length() && input.tag() == "WAVE") { "WAV 容器无效" }
        var format = false; var frames: Long? = null
        while (input.filePointer < input.length()) {
            checkpoint()
            require(input.length() - input.filePointer >= 8) { "WAV chunk 不完整" }
            val name = input.tag(); val length = input.u32(); val end = input.filePointer + length
            require(end + (length % 2) <= input.length()) { "WAV chunk 越界" }
            if (name == "fmt ") {
                require(!format && length >= 16) { "WAV fmt 无效" }
                require(input.u16() == 1 && input.u16() == 1 && input.u32() == 24000L && input.u32() == 48000L && input.u16() == 2 && input.u16() == 16) { "需要 24kHz 单声道 PCM16 WAV" }
                format = true
            }
            if (name == "data") {
                require(format && frames == null && length > 0 && length % 2 == 0L) { "WAV data 无效" }
                frames = length / 2
            }
            input.seek(end + length % 2)
        }
        require(format && frames != null) { "WAV 缺少音频数据" }
        frames
    }
}
