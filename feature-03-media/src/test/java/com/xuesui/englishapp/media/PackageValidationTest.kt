package com.xuesui.englishapp.media

import com.xuesui.englishapp.contracts.StudyIdentity
import java.io.File
import java.nio.file.Files
import java.util.zip.CRC32
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PackageValidationTest {
    @get:Rule val temp = TemporaryFolder()
    private fun validate(files: Map<String, ByteArray> = PackageFixtures.files(), limits: PackageLimits = PackageLimits()): ValidatedPackage = validateZip(PackageFixtures.zip(files), limits)
    private fun validateZip(bytes: ByteArray, limits: PackageLimits = PackageLimits()): ValidatedPackage {
        val root = temp.newFolder(); val zip = File(root, "input.zip").also { it.writeBytes(bytes) }; val output = File(root, "output").also { it.mkdir() }
        return PackageValidator(limits).validate(zip, output)
    }
    private fun rejected(block: () -> Unit) { try { block(); fail("Should reject malformed package") } catch (expected: IllegalArgumentException) {} catch (expected: IllegalStateException) {} }
    private fun mutateManifest(find: String, replace: String) = PackageFixtures.files().also { it["manifest.json"] = it.getValue("manifest.json").toString(Charsets.UTF_8).replace(find, replace).toByteArray() }
    @Test fun completePackageAndWaveExtraChunk() {
        val result = validate(); assertEquals(2, result.document.paragraphs.size); assertEquals(2400L, result.manifest.paragraphs[0].frames)
        val file = temp.newFile().also { it.writeBytes(PackageFixtures.wave(extraChunk = true)) }; assertEquals(2400L, WaveValidator.frames(file))
    }
    @Test fun archiveRawCapCheckedWhileCopying() {
        rejected { PackageValidator(PackageLimits(archive = 20)).copyArchive(ByteArray(21).inputStream(), temp.newFile()) }
    }
    @Test fun cumulativeExpandedBudget() { rejected { validate(limits = PackageLimits(expanded = 2000)) } }
    @Test fun audioBudget() { rejected { validate(limits = PackageLimits(audio = 100)) } }
    @Test fun documentBudget() { rejected { validate(limits = PackageLimits(document = 20)) } }
    @Test fun insufficientSpaceBeforeExpansion() {
        val zip = temp.newFile().also { it.writeBytes(PackageFixtures.zip()) }
        rejected { PackageValidator(freeSpace = { 64 * MIB }).validate(zip, temp.newFolder()) }
    }
    @Test fun pathTraversal() { rejected { validate(PackageFixtures.files().also { it["../outside"] = byteArrayOf(1) }) } }
    @Test fun windowsPath() { rejected { validate(PackageFixtures.files().also { it["audio\\000001.wav"] = byteArrayOf(1) }) } }
    @Test fun absolutePath() { rejected { validate(PackageFixtures.files().also { it["/audio/000001.wav"] = byteArrayOf(1) }) } }
    @Test fun caseCollision() { rejected { validate(PackageFixtures.files().also { it["DOCUMENT.JSON"] = byteArrayOf(1) }) } }
    @Test fun extraEntry() { rejected { validate(PackageFixtures.files().also { it["audio/000003.wav"] = PackageFixtures.wave() }) } }
    @Test fun missingEntry() { rejected { validate(PackageFixtures.files().also { it.remove("audio/000001.wav") }) } }
    @Test fun hashMismatch() { rejected { validate(PackageFixtures.files().also { it["original.docx"] = byteArrayOf(1, 2, 3, 4) }) } }
    @Test fun wrongArticleIdentity() { rejected { validate(mutateManifest("\"articleId\":\"", "\"articleId\":\"0")) } }
    @Test fun wrongSpokenIdentity() { rejected { validate(mutateManifest("\"spokenTextSha256\":\"", "\"spokenTextSha256\":\"0")) } }
    @Test fun missingParagraphManifest() { rejected { validate(mutateManifest("\"index\":0", "\"index\":2")) } }
    @Test fun wrongSchema() { rejected { validate(mutateManifest("\"schemaVersion\":1", "\"schemaVersion\":2")) } }
    @Test fun wrongFrameCount() { rejected { validate(mutateManifest("\"frames\":2400", "\"frames\":2401")) } }
    @Test fun duplicateJsonKey() { rejected { validate(mutateManifest("\"schemaVersion\":1", "\"schemaVersion\":1,\"schemaVersion\":1")) } }
    @Test fun jsonRejectsBomInvalidUtf8SurrogateTrailingNanAndDepth() {
        listOf(byteArrayOf(0xef.toByte(),0xbb.toByte(),0xbf.toByte()) + "{}".toByteArray(), byteArrayOf(0xff.toByte()),
            "\"\\ud800\"".toByteArray(), "{}{}".toByteArray(), "NaN".toByteArray(), "[".repeat(34).plus("0").plus("]".repeat(34)).toByteArray(), "1e999".toByteArray())
            .forEach { bytes -> try { StrictJson.parse(bytes); fail("Invalid JSON accepted") } catch (expected: Exception) {} }
    }
    @Test fun waveRejectsWrongRateBitsTruncatedAndDuplicateData() {
        val good = PackageFixtures.wave()
        listOf(good.copyOf().also { it[24] = 0 }, good.copyOf().also { it[34] = 8 }, good.copyOf(good.size - 1)).forEach { bytes ->
            rejected { WaveValidator.frames(temp.newFile().also { it.writeBytes(bytes) }) }
        }
    }
    @Test fun waveChunkScanIsCancellable() {
        val file = temp.newFile().also { it.writeBytes(PackageFixtures.wave(extraChunk = true)) }
        var checkpoints = 0
        try { WaveValidator.frames(file) { checkpoints++; throw java.util.concurrent.CancellationException() }; fail() } catch (expected: java.util.concurrent.CancellationException) {}
        assertEquals(1, checkpoints)
    }
    @Test fun recoveryHashReadEnforcesExpectedBudget() {
        val file = temp.newFile().also { it.writeBytes(ByteArray(32)) }
        rejected { hashFile(file, maxBytes = 31) }
    }
    @Test fun encryptedZip() { val bytes = PackageFixtures.zip(); patchCentral(bytes) { bytes[it + 8] = (bytes[it + 8].toInt() or 1).toByte() }; rejected { validateZip(bytes) } }
    @Test fun symbolicLinkZip() { val bytes = PackageFixtures.zip(); patchCentral(bytes) { bytes[it + 41] = 0xA0.toByte() }; rejected { validateZip(bytes) } }
    @Test fun multiDiskZip() { val bytes = PackageFixtures.zip(); bytes[bytes.size - 18] = 1; rejected { validateZip(bytes) } }
    @Test fun localNameMismatch() { val bytes = PackageFixtures.zip(); bytes[30] = 'x'.code.toByte(); rejected { validateZip(bytes) } }
    @Test fun overlappingLocalEntries() {
        val bytes = PackageFixtures.zip(); val central = centralOffsets(bytes); repeat(4) { bytes[central[1] + 42 + it] = bytes[central[0] + 42 + it] }; rejected { validateZip(bytes) }
    }
    @Test fun duplicateCentralEntry() {
        val bytes = PackageFixtures.zip(); val central = centralOffsets(bytes)
        // audio/000001.wav and audio/000002.wav have equal path lengths.
        val first = central.first { String(bytes, it + 46, 16, Charsets.US_ASCII) == "audio/000001.wav" }
        val second = central.first { String(bytes, it + 46, 16, Charsets.US_ASCII) == "audio/000002.wav" }
        System.arraycopy(bytes, first + 46, bytes, second + 46, 16); rejected { validateZip(bytes) }
    }
    @Test fun sharedIdentityFixtureKeepsOrdinaryNumbersAndUtf16() {
        val fixture = StrictJson.parse(File("../study-contracts/fixtures/identity-v1.json").readBytes()).obj()
        // Feed the shared document through the same strict package DTO parser, without JSON reserialization.
        val raw = File("../study-contracts/fixtures/identity-v1.json").readText()
        val documentStart = raw.indexOf('{', raw.indexOf("\"document\""))
        var depth = 0; var quoted = false; var escaped = false; var end = documentStart
        for (i in documentStart until raw.length) {
            val c = raw[i]
            if (quoted) { if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') quoted = false }
            else if (c == '"') quoted = true else if (c == '{') depth++ else if (c == '}' && --depth == 0) { end = i + 1; break }
        }
        val doc = PackageFormat.document(raw.substring(documentStart, end).toByteArray())
        assertEquals(fixture.str("articleId"), StudyIdentity.articleId(doc))
        fixture.array("paragraphs").forEachIndexed { i, value -> assertEquals(value.obj().str("cleanEnglish"), StudyIdentity.cleanEnglish(doc.paragraphs[i])); assertEquals(value.obj().str("spokenTextSha256"), StudyIdentity.spokenTextSha256(doc.paragraphs[i])) }
    }
    private fun centralOffsets(bytes: ByteArray) = (0..bytes.size - 46).filter { i -> bytes[i] == 0x50.toByte() && bytes[i + 1] == 0x4b.toByte() && bytes[i + 2] == 1.toByte() && bytes[i + 3] == 2.toByte() }
    private fun patchCentral(bytes: ByteArray, block: (Int) -> Unit) = block(centralOffsets(bytes).first())
}
