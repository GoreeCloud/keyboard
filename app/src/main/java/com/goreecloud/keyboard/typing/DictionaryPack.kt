package com.goreecloud.keyboard.typing

import java.io.*
import java.security.MessageDigest

/** App-version-pinned first-party data. Hash pins authenticate the reviewed
 * bytes relative to this application, not arbitrary publisher identities. */
internal enum class PackEdition(val id: String, val label: String, val digest: String) {
    NETWORKING("networking", "Networking", "a81329ddffebb6db0cd1363892419e5f7a0930506eda016fcb32a19b285fb82e"),
    CYBERSECURITY("cybersecurity", "Cybersecurity", "dd8719f3dac595428d50bcdfd96157b1c9464f0f7cb19f2992503c968ef581bd");

    val version = 1
    val license = "MIT"
}

internal class ApprovedDictionaryPack private constructor(
    val edition: PackEdition, words: List<String>, bytes: ByteArray
) {
    val words: List<String> = java.util.Collections.unmodifiableList(words.toList())
    private val raw = bytes.copyOf()
    fun bytes() = raw.copyOf()
    override fun toString() = "ApprovedDictionaryPack(${edition.id}, count=${words.size})"

    companion object {
        const val MAX_BYTES = 64 * 1024
        const val MAX_WORDS = 1000
        fun read(input: InputStream): ByteArray {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (true) {
                val n = input.read(buffer, 0, minOf(buffer.size, MAX_BYTES + 1 - output.size()))
                if (n == -1) break
                require(n > 0)
                output.write(buffer, 0, n)
                require(output.size() <= MAX_BYTES)
            }
            return output.toByteArray()
        }
        fun verify(bytes: ByteArray): ApprovedDictionaryPack {
            require(bytes.size in 1..MAX_BYTES)
            val copy = bytes.copyOf()
            val hash = MessageDigest.getInstance("SHA-256").digest(copy)
                .joinToString("") { "%02x".format(java.util.Locale.ROOT, it.toInt() and 0xff) }
            val edition = PackEdition.entries.singleOrNull { it.digest == hash }
                ?: throw IllegalArgumentException("Unreviewed dictionary pack")
            val words = parse(copy, edition.id, edition.version, edition.license)
            return ApprovedDictionaryPack(edition, words, copy)
        }
        internal fun parse(bytes: ByteArray, id: String, version: Int, license: String): List<String> {
            require(bytes.size in 1..MAX_BYTES && bytes.all { it.toInt() in 32..126 || it == 10.toByte() })
            val text = bytes.toString(Charsets.US_ASCII)
            require(text.endsWith("\n"))
            val lines = text.dropLast(1).split('\n')
            require(lines.size in 6..(5 + MAX_WORDS))
            require(lines.take(5) == listOf("GC-DICTIONARY-1", id, version.toString(), "en", license))
            val words = lines.drop(5)
            require(words.all { DictionaryCatalog.normalize(it) == it })
            require(words == words.distinct().sorted())
            return words
        }
    }
}

internal object PackCollectionCodec {
    fun encode(packs: List<ApprovedDictionaryPack>): ByteArray {
        require(packs.size <= PackEdition.entries.size && packs.map { it.edition }.distinct().size == packs.size)
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(1); out.writeInt(packs.size)
            packs.sortedBy { it.edition.ordinal }.forEach { pack ->
                val data = pack.bytes()
                out.writeInt(data.size); out.write(data)
            }
        }
        return bytes.toByteArray()
    }
    fun decode(bytes: ByteArray): List<ApprovedDictionaryPack> {
        require(bytes.size <= 8 + PackEdition.entries.size * (4 + ApprovedDictionaryPack.MAX_BYTES))
        return DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            require(input.readInt() == 1)
            val count = input.readInt()
            require(count in 0..PackEdition.entries.size)
            val packs = List(count) {
                val length = input.readInt()
                require(length in 1..ApprovedDictionaryPack.MAX_BYTES)
                ApprovedDictionaryPack.verify(ByteArray(length).also { input.readFully(it) })
            }
            require(input.read() == -1 && packs.map { it.edition }.distinct().size == count)
            packs
        }
    }
    fun vocabulary(domains: Set<DomainDictionary>, personal: Set<String>, packs: List<ApprovedDictionaryPack>): List<String> {
        val base = DictionaryCatalog.words(domains, personal)
        return (base + packs.flatMap { it.words }).distinct().also { require(it.size <= SuggestionEngine.MAX_WORDS) }
    }
}
