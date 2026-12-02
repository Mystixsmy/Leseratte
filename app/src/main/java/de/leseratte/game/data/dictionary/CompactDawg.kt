package de.leseratte.game.data.dictionary

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.IdentityHashMap

/**
 * Compact binary DAWG (Directed Acyclic Word Graph) backed by a single primitive [IntArray].
 *
 * Binary format (`LRDW` v1, Big-Endian):
 * - Header (16 bytes): magic ("LRDW"), version (1), wordCount, edgeCount
 * - Payload: [edgeCount] 32-bit big-endian ints. Index 0 is sentinel (0 = NO_CHILDREN),
 *   root edges start at index 1.
 * - Bit layout per 32-bit edge:
 *   - bits 31..27 (5 bits): charIndex (0..28 for A..Z, Ä, Ö, Ü)
 *   - bit  26     (1 bit) : isWordEnd
 *   - bit  25     (1 bit) : isLastSibling
 *   - bits 24..0  (25 bits): childOffset (0 if leaf)
 */
class CompactDawg private constructor(
    val wordCount: Int,
    private val edges: IntArray
) {
    val edgeCount: Int
        get() = edges.size

    fun isValidWord(rawWord: String): Boolean {
        val normalized = DictionaryNormalizer.normalize(rawWord)
        if (normalized.length < DictionaryNormalizer.MIN_WORD_LENGTH) return false
        return lookupNormalized(normalized, prefixOnly = false)
    }

    fun hasPrefix(rawPrefix: String): Boolean {
        val normalized = DictionaryNormalizer.normalize(rawPrefix)
        if (normalized.isEmpty()) return false
        return lookupNormalized(normalized, prefixOnly = true)
    }

    /**
     * Traverses only the top 5 levels of the DAWG once to extract fair 3-, 4-, and 5-letter
     * mission word pools for O(1) random mission word selection.
     */
    fun extractMissionWordPools(): Map<Int, List<String>> {
        if (edges.size <= 1) return emptyMap()
        val buckets = mapOf(
            3 to ArrayList<String>(),
            4 to ArrayList<String>(),
            5 to ArrayList<String>()
        )
        val buffer = CharArray(5)

        fun dfs(offset: Int, depth: Int) {
            var idx = offset
            while (idx < edges.size) {
                val edge = edges[idx]
                val charIdx = (edge ushr CHAR_SHIFT) and CHAR_MASK
                buffer[depth] = DictionaryNormalizer.indexToChar(charIdx)
                val len = depth + 1

                if (len in 3..5 && ((edge ushr WORD_END_SHIFT) and 1) == 1) {
                    val word = String(buffer, 0, len)
                    if (DictionaryNormalizer.isFairMissionWord(word)) {
                        buckets.getValue(len).add(word)
                    }
                }
                if (len < 5) {
                    val childOffset = edge and CHILD_OFFSET_MASK
                    if (childOffset != 0) {
                        dfs(childOffset, depth + 1)
                    }
                }
                if (((edge ushr LAST_SIBLING_SHIFT) and 1) == 1) break
                idx++
            }
        }

        dfs(offset = 1, depth = 0)
        return buckets.mapValues { it.value.toList() }
    }

    private fun lookupNormalized(normalized: String, prefixOnly: Boolean): Boolean {
        if (edges.size <= 1) return false
        var offset = 1
        val lastPos = normalized.length - 1

        for (i in 0..lastPos) {
            val targetChar = DictionaryNormalizer.charToIndex(normalized[i])
            if (targetChar < 0 || offset == 0) return false

            var idx = offset
            var matched = false
            while (idx < edges.size) {
                val edge = edges[idx]
                val edgeChar = (edge ushr CHAR_SHIFT) and CHAR_MASK
                if (edgeChar == targetChar) {
                    if (i == lastPos) {
                        return if (prefixOnly) true else ((edge ushr WORD_END_SHIFT) and 1) == 1
                    }
                    offset = edge and CHILD_OFFSET_MASK
                    matched = true
                    break
                }
                if (edgeChar > targetChar || ((edge ushr LAST_SIBLING_SHIFT) and 1) == 1) {
                    return false
                }
                idx++
            }
            if (!matched) return false
        }
        return false
    }

    fun toByteArray(): ByteArray {
        val baos = ByteArrayOutputStream(16 + edges.size * 4)
        DataOutputStream(baos).use { out ->
            out.writeInt(MAGIC_INT)
            out.writeInt(FORMAT_VERSION)
            out.writeInt(wordCount)
            out.writeInt(edges.size)
            for (edge in edges) {
                out.writeInt(edge)
            }
        }
        return baos.toByteArray()
    }

    companion object {
        const val MAGIC_INT: Int = 0x4C524457 // "LRDW"
        const val FORMAT_VERSION: Int = 1

        private const val CHAR_SHIFT = 27
        private const val CHAR_MASK = 0x1F
        private const val WORD_END_SHIFT = 26
        private const val LAST_SIBLING_SHIFT = 25
        private const val CHILD_OFFSET_MASK = 0x01FFFFFF

        private const val READ_CHUNK_INTS = 16_384 // 64 KB fixed streaming buffer

        val EMPTY: CompactDawg = CompactDawg(wordCount = 0, edges = intArrayOf(0))

        fun readFrom(inputStream: InputStream): CompactDawg {
            val dis = DataInputStream(BufferedInputStream(inputStream, READ_CHUNK_INTS * 4))
            val magic = dis.readInt()
            require(magic == MAGIC_INT) {
                "Invalid DAWG magic header: 0x${magic.toUInt().toString(16)}"
            }
            val version = dis.readInt()
            require(version == FORMAT_VERSION) {
                "Unsupported DAWG version: $version (expected $FORMAT_VERSION)"
            }
            val wordCount = dis.readInt()
            val edgeCount = dis.readInt()
            require(wordCount >= 0 && edgeCount >= 1 && edgeCount <= CHILD_OFFSET_MASK + 1) {
                "Invalid DAWG header counts: wordCount=$wordCount, edgeCount=$edgeCount"
            }

            // Stream edges directly into a single IntArray using a reusable 64 KB chunk buffer
            // so even 800k+ word dictionaries load in milliseconds with minimal temporary heap.
            val edges = IntArray(edgeCount)
            val chunkBytes = ByteArray(minOf(edgeCount, READ_CHUNK_INTS) * 4)
            val intView = ByteBuffer.wrap(chunkBytes).order(ByteOrder.BIG_ENDIAN).asIntBuffer()

            var intsRead = 0
            while (intsRead < edgeCount) {
                val batchInts = minOf(READ_CHUNK_INTS, edgeCount - intsRead)
                dis.readFully(chunkBytes, 0, batchInts * 4)
                intView.clear()
                intView.get(edges, intsRead, batchInts)
                intsRead += batchInts
            }
            return CompactDawg(wordCount = wordCount, edges = edges)
        }

        /**
         * Builds a minimized [CompactDawg] in memory from raw German words (useful for unit tests
         * and JVM tooling).
         */
        fun fromWords(rawWords: Iterable<String>): CompactDawg {
            val normalizedUnique = HashSet<String>()
            for (raw in rawWords) {
                val normalized = DictionaryNormalizer.normalize(raw)
                if (DictionaryNormalizer.isValidWordCandidate(normalized)) {
                    normalizedUnique.add(normalized)
                }
            }
            if (normalizedUnique.isEmpty()) return EMPTY

            val sortedWords = normalizedUnique
                .map { word -> IntArray(word.length) { DictionaryNormalizer.charToIndex(word[it]) } }
                .sortedWith { a, b ->
                    val minLen = minOf(a.size, b.size)
                    for (i in 0 until minLen) {
                        val cmp = a[i].compareTo(b[i])
                        if (cmp != 0) return@sortedWith cmp
                    }
                    a.size.compareTo(b.size)
                }

            val root = BuilderNode()
            val unchecked = ArrayList<Triple<BuilderNode, Int, BuilderNode>>()
            val minimized = HashMap<NodeSignature, BuilderNode>()

            fun minimize(downTo: Int) {
                while (unchecked.size > downTo) {
                    val (parent, chIdx, child) = unchecked.removeAt(unchecked.lastIndex)
                    val sig = child.signature()
                    val existing = minimized[sig]
                    if (existing != null) {
                        parent.edges[chIdx] = existing
                    } else {
                        minimized[sig] = child
                    }
                }
            }

            var prevWord = IntArray(0)
            for (word in sortedWords) {
                var common = 0
                val limit = minOf(prevWord.size, word.size)
                while (common < limit && prevWord[common] == word[common]) {
                    common++
                }
                minimize(common)

                var node = if (common == 0) root else unchecked.last().third
                for (i in common until word.size) {
                    val chIdx = word[i]
                    val nextNode = BuilderNode()
                    node.edges[chIdx] = nextNode
                    unchecked.add(Triple(node, chIdx, nextNode))
                    node = nextNode
                }
                node.isWordEnd = true
                prevWord = word
            }
            minimize(0)

            // BFS serialize internal nodes with root placed first (offset 1)
            val orderedInternal = ArrayList<BuilderNode>()
            val visited = IdentityHashMap<BuilderNode, Boolean>()
            if (root.edges.isNotEmpty()) {
                val queue = ArrayDeque<BuilderNode>()
                queue.addLast(root)
                visited[root] = true
                while (queue.isNotEmpty()) {
                    val current = queue.removeFirst()
                    orderedInternal.add(current)
                    for ((_, child) in current.edges.entries.sortedBy { it.key }) {
                        if (child.edges.isNotEmpty() && !visited.containsKey(child)) {
                            visited[child] = true
                            queue.addLast(child)
                        }
                    }
                }
            }

            val offsets = IdentityHashMap<BuilderNode, Int>()
            var nextOffset = 1
            for (node in orderedInternal) {
                offsets[node] = nextOffset
                nextOffset += node.edges.size
            }
            require(nextOffset <= CHILD_OFFSET_MASK) {
                "DAWG edge count exceeds 25-bit capacity: $nextOffset"
            }

            val edgeList = IntArray(nextOffset)
            var writeIdx = 1
            for (node in orderedInternal) {
                val sortedEdges = node.edges.entries.sortedBy { it.key }
                val lastIdx = sortedEdges.lastIndex
                for ((i, entry) in sortedEdges.withIndex()) {
                    val chIdx = entry.key
                    val child = entry.value
                    val isWordEnd = if (child.isWordEnd) 1 else 0
                    val isLast = if (i == lastIdx) 1 else 0
                    val childOffset = offsets[child] ?: 0
                    edgeList[writeIdx++] =
                        (chIdx shl CHAR_SHIFT) or
                            (isWordEnd shl WORD_END_SHIFT) or
                            (isLast shl LAST_SIBLING_SHIFT) or
                            childOffset
                }
            }

            return CompactDawg(wordCount = sortedWords.size, edges = edgeList)
        }

        private class BuilderNode {
            var isWordEnd: Boolean = false
            val edges: MutableMap<Int, BuilderNode> = HashMap()

            fun signature(): NodeSignature {
                val sorted = edges.entries.sortedBy { it.key }
                val chars = IntArray(sorted.size)
                val targets = IntArray(sorted.size)
                for (i in sorted.indices) {
                    chars[i] = sorted[i].key
                    targets[i] = System.identityHashCode(sorted[i].value)
                }
                return NodeSignature(isWordEnd, chars, targets, sorted.map { it.value })
            }
        }

        private class NodeSignature(
            private val isWordEnd: Boolean,
            private val chars: IntArray,
            private val targetHashes: IntArray,
            private val targetRefs: List<BuilderNode>
        ) {
            override fun equals(other: Any?): Boolean {
                if (this === other) return true
                if (other !is NodeSignature) return false
                if (isWordEnd != other.isWordEnd) return false
                if (!chars.contentEquals(other.chars)) return false
                if (targetRefs.size != other.targetRefs.size) return false
                for (i in targetRefs.indices) {
                    if (targetRefs[i] !== other.targetRefs[i]) return false
                }
                return true
            }

            override fun hashCode(): Int {
                var result = isWordEnd.hashCode()
                result = 31 * result + chars.contentHashCode()
                result = 31 * result + targetHashes.contentHashCode()
                return result
            }
        }
    }
}
