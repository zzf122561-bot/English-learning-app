package com.xuesui.englishapp.media

import com.xuesui.englishapp.contracts.*
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Entirely synthetic. Mirrored into androidTest; no user DOCX or database is accessed. */
internal object PackageFixtures {
    fun documentJson(title: String = "Synthetic", count: Int = 2): String = """{"format":"story-document-v1","title":"$title","paragraphs":[${(0 until count).joinToString(",") { i ->
        """{"index":$i,"english":"Paragraph $i costs 3.14 in 2026.","chinese":"第${i}段测试。","targets":[]}"""
    }}]}"""
    fun wave(frames: Int = 2400, sample: Int = 0, extraChunk: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        fun tag(value: String) { out.write(value.toByteArray(Charsets.US_ASCII)) }
        fun u16(value: Int) { out.write(value and 255); out.write(value ushr 8 and 255) }
        fun u32(value: Int) { u16(value and 65535); u16(value ushr 16) }
        tag("RIFF"); u32(36 + frames * 2 + if (extraChunk) 10 else 0); tag("WAVE")
        tag("fmt "); u32(16); u16(1); u16(1); u32(24000); u32(48000); u16(2); u16(16)
        if (extraChunk) { tag("JUNK"); u32(1); out.write(1); out.write(0) }
        tag("data"); u32(frames * 2); repeat(frames) { u16(sample) }; return out.toByteArray()
    }
    fun files(title: String = "Synthetic", sample: Int = 0, count: Int = 2): LinkedHashMap<String, ByteArray> {
        val doc = documentJson(title, count).toByteArray()
        val document = PackageFormat.document(doc)
        val files = linkedMapOf("document.json" to doc, "original.docx" to byteArrayOf(0x50, 0x4b, 3, 4))
        repeat(count) { files[audioPath(it)] = wave(sample = sample) }
        val manifest = """{"format":"saber-study-package-v1","schemaVersion":1,"articleId":"${StudyIdentity.articleId(document)}","document":"document.json","originalDocx":"original.docx","generation":{"engine":"kokoro","modelRevision":"f3ff3571791e39611d31c381e3a41a3af07b4987","voice":"af_heart","speed":1.0,"cpuThreads":2},"paragraphs":[${document.paragraphs.joinToString(",") { p ->
            """{"index":${p.index},"paragraphId":"${StudyIdentity.paragraphId(p)}","spokenTextSha256":"${StudyIdentity.spokenTextSha256(p)}","audioPath":"${audioPath(p.index)}","frames":2400}"""
        }}],"files":[${files.entries.joinToString(",") { (path, bytes) -> """{"path":"$path","bytes":${bytes.size},"sha256":"${StudyIdentity.sha256(bytes)}"}""" }}]}"""
        files["manifest.json"] = manifest.toByteArray()
        return files
    }
    fun zip(files: Map<String, ByteArray> = files()): ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip -> files.forEach { (path, content) -> zip.putNextEntry(ZipEntry(path)); zip.write(content); zip.closeEntry() } }
    }.toByteArray()
}

internal class FakeDocuments : StudyDocumentGateway {
    val documents = linkedMapOf<String, StudyDocument>()
    val progress = hashMapOf<String, Int>()
    var imports = 0
    var failImport = false
    override suspend fun findByArticleId(articleId: String): StudyDocumentBinding? = documents.entries.firstOrNull { StudyIdentity.articleId(it.value) == articleId }
        ?.let { StudyDocumentBinding(it.key, articleId, false) }
    override suspend fun getDocument(documentId: String) = documents[documentId]
    override suspend fun importDocument(document: StudyDocument, originalFileName: String): StudyDocumentBinding {
        check(!failImport) { "Synthetic gateway failure" }
        val article = StudyIdentity.articleId(document)
        findByArticleId(article)?.let { return it }
        imports++; val id = "document-$imports"; documents[id] = document; progress[id] = 0
        return StudyDocumentBinding(id, article, true)
    }
}
