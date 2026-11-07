package com.xuesui.englishapp.contracts

data class StudyTarget(
    val key: String, val english: String, val chinese: String,
    val englishStart: Int, val englishEnd: Int,
    val chineseStart: Int, val chineseEnd: Int,
)

data class StudyParagraph(
    val index: Int, val english: String, val chinese: String,
    val targets: List<StudyTarget>,
)

data class StudyDocument(
    val title: String, val paragraphs: List<StudyParagraph>,
    val format: String = "story-document-v1",
)

data class StudyDocumentBinding(val documentId: String, val articleId: String, val created: Boolean)

interface StudyDocumentGateway {
    suspend fun findByArticleId(articleId: String): StudyDocumentBinding?
    suspend fun getDocument(documentId: String): StudyDocument?
    suspend fun importDocument(document: StudyDocument, originalFileName: String): StudyDocumentBinding
}

data class StudyPackageImportResult(
    val documentId: String, val articleId: String, val created: Boolean, val paragraphCount: Int,
)
