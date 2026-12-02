package de.leseratte.game.data.dictionary

import android.content.Context
import de.leseratte.game.domain.repository.DictionaryRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.InputStream
import kotlin.random.Random

/**
 * [DictionaryRepository] backed by a precompiled binary DAWG (`assets/dictionary_de.bin`)
 * plus a compact in-memory mission word pool (`assets/mission_words.txt` or fast depth-5
 * extraction directly from the loaded DAWG) for O(1) random mission selection.
 */
class DawgDictionaryRepository(
    private val streamProvider: () -> InputStream,
    private val missionWordsStreamProvider: (() -> InputStream)? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : DictionaryRepository {

    private val loadMutex = Mutex()

    @Volatile
    private var dawg: CompactDawg? = null

    @Volatile
    private var missionWordPools: Map<Int, List<String>> = emptyMap()

    override val isLoaded: Boolean
        get() = dawg != null

    override val wordCount: Int
        get() = dawg?.wordCount ?: 0

    override suspend fun ensureLoaded() {
        if (dawg != null) return
        loadMutex.withLock {
            if (dawg != null) return
            val (loadedDawg, loadedPools) = withContext(ioDispatcher) {
                val parsedDawg = streamProvider().use { stream ->
                    CompactDawg.readFrom(stream)
                }
                val pools = loadMissionPoolsOrExtract(parsedDawg)
                parsedDawg to pools
            }
            missionWordPools = loadedPools
            dawg = loadedDawg
        }
    }

    override fun isValidWord(word: String): Boolean {
        val loaded = dawg ?: return false
        return loaded.isValidWord(word)
    }

    override fun hasPrefix(prefix: String): Boolean {
        val loaded = dawg ?: return false
        return loaded.hasPrefix(prefix)
    }

    override fun getRandomMissionWord(
        length: Int,
        excludeWord: String?,
        random: Random
    ): String? {
        if (length !in 3..5 || dawg == null) return null
        val pool = missionWordPools[length] ?: return null
        if (pool.isEmpty()) return null

        val normalizedExclude = excludeWord?.let { DictionaryNormalizer.normalize(it) }
        if (normalizedExclude == null || pool.size == 1) {
            return pool[random.nextInt(pool.size)]
        }

        // O(1) exclusion without retry loops: check if excluded word exists via binary search
        // (pools are sorted) or single re-roll fallback.
        val excludedIdx = pool.binarySearch(normalizedExclude)
        if (excludedIdx < 0) {
            return pool[random.nextInt(pool.size)]
        }
        val pick = random.nextInt(pool.size - 1)
        return if (pick >= excludedIdx) pool[pick + 1] else pool[pick]
    }

    private fun loadMissionPoolsOrExtract(loadedDawg: CompactDawg): Map<Int, List<String>> {
        val provider = missionWordsStreamProvider
        if (provider != null) {
            val fromAsset = runCatching {
                provider().bufferedReader(Charsets.UTF_8).use { reader ->
                    val buckets = mapOf(
                        3 to ArrayList<String>(),
                        4 to ArrayList<String>(),
                        5 to ArrayList<String>()
                    )
                    reader.forEachLine { raw ->
                        val word = DictionaryNormalizer.normalize(raw)
                        if (DictionaryNormalizer.isFairMissionWord(word) && loadedDawg.isValidWord(word)) {
                            buckets.getValue(word.length).add(word)
                        }
                    }
                    buckets.mapValues { (_, list) -> list.sorted() }
                }
            }.getOrNull()
            if (fromAsset != null && fromAsset.values.any { it.isNotEmpty() }) {
                return fromAsset
            }
        }
        return loadedDawg.extractMissionWordPools().mapValues { (_, list) -> list.sorted() }
    }

    companion object {
        const val DEFAULT_ASSET_NAME: String = "dictionary_de.bin"
        const val DEFAULT_MISSION_WORDS_ASSET: String = "mission_words.txt"

        fun fromAssets(
            context: Context,
            assetName: String = DEFAULT_ASSET_NAME,
            missionWordsAssetName: String = DEFAULT_MISSION_WORDS_ASSET,
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO
        ): DawgDictionaryRepository {
            val appContext = context.applicationContext
            return DawgDictionaryRepository(
                streamProvider = { appContext.assets.open(assetName) },
                missionWordsStreamProvider = { appContext.assets.open(missionWordsAssetName) },
                ioDispatcher = ioDispatcher
            )
        }

        fun fromPreloaded(dawg: CompactDawg): DawgDictionaryRepository {
            return DawgDictionaryRepository(
                streamProvider = { dawg.toByteArray().inputStream() }
            ).also { repo ->
                repo.missionWordPools = dawg.extractMissionWordPools().mapValues { (_, list) -> list.sorted() }
                repo.dawg = dawg
            }
        }
    }
}
