package com.xuesui.englishapp.media

import com.xuesui.englishapp.contracts.StudyIdentity
import java.io.*
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipFile

internal data class ArchiveEntry(val name: String, val bytes: Long, val compressed: Long, val crc: Long, val offset: Long, val flags: Int, val method: Int)

/** Checks metadata not exposed by ZipFile (encryption, disks, Unix links, local/central agreement). */
internal object ZipDirectory {
    fun read(file: File, limits: PackageLimits, checkpoint: () -> Unit): List<ArchiveEntry> = RandomAccessFile(file, "r").use { input ->
        require(input.length() in 22..limits.archive) { "ZIP 原始大小超限或文件不完整" }
        val tailStart = maxOf(0, input.length() - 65557)
        var eocd = input.length() - 22
        var found = false
        while (eocd >= tailStart) {
            input.seek(eocd)
            if (input.u32() == 0x06054b50L) {
                input.seek(eocd + 20)
                if (eocd + 22 + input.u16() == input.length()) { found = true; break }
            }
            eocd--
        }
        require(found) { "ZIP 结束记录无效" }
        input.seek(eocd + 4)
        require(input.u16() == 0 && input.u16() == 0) { "不支持多卷 ZIP" }
        val count = input.u16()
        require(input.u16() == count && count in 4..4099) { "ZIP 条目数无效" }
        val size = input.u32(); val start = input.u32()
        require(start + size == eocd) { "ZIP 目录位置无效（不支持 ZIP64 目录）" }
        val names = hashSetOf<String>(); val entries = mutableListOf<ArchiveEntry>()
        var expanded = 0L
        input.seek(start)
        repeat(count) {
            checkpoint()
            require(input.u32() == 0x02014b50L) { "ZIP 中央目录无效" }
            input.u16(); input.u16()
            val flags = input.u16(); val method = input.u16()
            require(flags and 0xF7F1 == 0 && method in setOf(0, 8)) { "不支持加密或特殊压缩 ZIP" }
            input.skipBytes(4)
            val crc = input.u32(); val compressed = input.u32(); val bytes = input.u32()
            val nameSize = input.u16(); val extraSize = input.u16(); val commentSize = input.u16()
            require(input.u16() == 0) { "不支持多卷 ZIP" }
            input.u16(); val attributes = input.u32(); val offset = input.u32()
            val kind = (attributes ushr 16).toInt() and 0xF000
            require(kind == 0 || kind == 0x8000) { "ZIP 不能包含链接或目录" }
            require(nameSize in 1..128 && input.filePointer + nameSize + extraSize + commentSize <= eocd) { "ZIP 文件名或目录越界" }
            val rawName = ByteArray(nameSize).also(input::readFully)
            require(rawName.all { it.toInt() in 0x20..0x7e }) { "ZIP 固定路径必须为 ASCII" }
            val name = rawName.toString(Charsets.US_ASCII)
            require(allowedPath(name) && names.add(name.lowercase(java.util.Locale.ROOT))) { "ZIP 路径无效、重复或大小写碰撞：$name" }
            require(bytes in 1..fileLimit(name, limits) && compressed <= limits.archive) { "ZIP 单文件大小超限：$name" }
            expanded = Math.addExact(expanded, bytes)
            require(expanded <= limits.expanded) { "ZIP 累计展开大小超限" }
            entries += ArchiveEntry(name, bytes, compressed, crc, offset, flags, method)
            input.skipBytes(extraSize + commentSize)
        }
        require(input.filePointer == eocd) { "ZIP 中央目录大小不匹配" }
        var previousEnd = 0L
        entries.sortedBy { it.offset }.forEach { entry ->
            require(entry.offset >= previousEnd && entry.offset + 30 <= start) { "ZIP 文件区域重叠或越界" }
            input.seek(entry.offset)
            require(input.u32() == 0x04034b50L) { "ZIP 本地头无效" }
            input.u16()
            require(input.u16() == entry.flags && input.u16() == entry.method) { "ZIP 本地头与目录不一致" }
            input.skipBytes(4)
            val crc = input.u32(); val compressed = input.u32(); val bytes = input.u32()
            val nameSize = input.u16(); val extraSize = input.u16()
            require(nameSize == entry.name.length) { "ZIP 文件名不一致" }
            val name = ByteArray(nameSize).also(input::readFully).toString(Charsets.US_ASCII)
            require(name == entry.name) { "ZIP 文件名不一致" }
            require(input.filePointer + extraSize + entry.compressed <= start) { "ZIP 文件数据越界" }
            // Python's force_zip64 writes ZIP64 sizes in the local extra even for small entries.
            val extraEnd = input.filePointer + extraSize
            var localBytes = bytes; var localCompressed = compressed
            while (input.filePointer < extraEnd) {
                require(extraEnd - input.filePointer >= 4)
                val type = input.u16(); val length = input.u16(); val end = input.filePointer + length
                require(end <= extraEnd) { "ZIP extra 越界" }
                if (type == 1) {
                    fun u64(): Long { val low = input.u32(); val high = input.u32(); require(high == 0L) { "ZIP64 大小超限" }; return low }
                    if (bytes == 0xffffffffL) { require(input.filePointer + 8 <= end); localBytes = u64() }
                    if (compressed == 0xffffffffL) { require(input.filePointer + 8 <= end); localCompressed = u64() }
                }
                input.seek(end)
            }
            if (entry.flags and 8 == 0) require(crc == entry.crc && localBytes == entry.bytes && localCompressed == entry.compressed) { "ZIP 大小/CRC 不一致" }
            previousEnd = extraEnd + entry.compressed
        }
        entries
    }
}

internal class PackageValidator(
    private val limits: PackageLimits = PackageLimits(),
    private val freeSpace: (File) -> Long = { it.usableSpace },
    private val checkpoint: () -> Unit = {},
) {
    fun copyArchive(input: InputStream, file: File) {
        FileOutputStream(file).use { output ->
            val buffer = ByteArray(64 * 1024); var count = 0L
            while (true) {
                checkpoint(); val read = input.read(buffer); if (read == -1) break
                count += read
                require(count <= limits.archive) { "ZIP 原始大小超过 2GiB" }
                space(requireNotNull(file.parentFile), read.toLong())
                output.write(buffer, 0, read)
            }
            output.fd.sync()
        }
    }

    fun validate(archive: File, directory: File): ValidatedPackage {
        val entries = ZipDirectory.read(archive, limits, checkpoint)
        space(directory, entries.sumOf { it.bytes })
        val observed = linkedMapOf<String, PackageFile>()
        ZipFile(archive).use { zip ->
            entries.forEach { entry ->
                checkpoint()
                val file = File(directory, entry.name)
                require(file.canonicalPath.startsWith(directory.canonicalPath + File.separator)) { "ZIP 路径越界" }
                val parent = requireNotNull(file.parentFile)
                check(parent.isDirectory || parent.mkdirs()) { "无法创建导入目录" }
                val digest = MessageDigest.getInstance("SHA-256"); val crc = CRC32(); var bytes = 0L
                zip.getInputStream(zip.getEntry(entry.name) ?: error("ZIP 缺少条目")).use { source ->
                    FileOutputStream(file).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            checkpoint(); val n = source.read(buffer); if (n == -1) break
                            bytes += n
                            require(bytes <= entry.bytes && bytes <= fileLimit(entry.name, limits)) { "ZIP 实际展开超过声明/限额" }
                            space(directory, n.toLong()); digest.update(buffer, 0, n); crc.update(buffer, 0, n); output.write(buffer, 0, n)
                        }
                        output.fd.sync()
                    }
                }
                require(bytes == entry.bytes && crc.value == entry.crc) { "ZIP 文件大小或 CRC 不匹配" }
                observed[entry.name] = PackageFile(entry.name, bytes, digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) })
            }
        }
        return validateInstalled(directory, observed)
    }

    fun validateInstalled(directory: File, observed: Map<String, PackageFile>? = null): ValidatedPackage {
        checkpoint()
        fun bounded(name: String): ByteArray {
            val file = File(directory, name)
            require(file.length() in 1..fileLimit(name, limits)) { "缺少文件或文件超限：$name" }
            return file.readBytes()
        }
        val manifestBytes = bounded("manifest.json")
        val manifest = PackageFormat.manifest(manifestBytes)
        val document = PackageFormat.document(bounded("document.json"))
        PackageFormat.bind(manifest, document)
        if (observed != null) require(observed.keys == manifest.files.map { it.path }.toSet() + "manifest.json") { "ZIP 有缺失或额外文件" }
        var total = manifestBytes.size.toLong()
        manifest.files.forEach { expected ->
            checkpoint()
            require(expected.bytes <= fileLimit(expected.path, limits)) { "清单单文件超限" }
            total += expected.bytes; require(total <= limits.expanded) { "清单累计大小超限" }
            val actual = observed?.get(expected.path) ?: hashFile(File(directory, expected.path), checkpoint, expected.bytes)
            require(actual.bytes == expected.bytes && actual.sha256 == expected.sha256) { "文件哈希或大小不匹配：${expected.path}" }
        }
        manifest.paragraphs.forEach { p -> checkpoint(); require(WaveValidator.frames(File(directory, p.path), checkpoint) == p.frames) { "WAV 帧数不匹配" } }
        return ValidatedPackage(manifest, document, StudyIdentity.sha256(manifestBytes), directory)
    }

    private fun space(directory: File, required: Long) { require(freeSpace(directory) >= required + limits.reserve) { "可用空间不足，需保留展开量及 64MiB 余量" } }
}

internal fun hashFile(file: File, checkpoint: () -> Unit = {}, maxBytes: Long = Long.MAX_VALUE): PackageFile {
    require(file.length() <= maxBytes) { "恢复文件超出清单限额" }
    val digest = MessageDigest.getInstance("SHA-256"); var count = 0L
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) { checkpoint(); val n = input.read(buffer); if (n == -1) break; count += n; require(count <= maxBytes) { "恢复文件超出清单限额" }; digest.update(buffer, 0, n) }
    }
    return PackageFile(file.name, count, digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) })
}
