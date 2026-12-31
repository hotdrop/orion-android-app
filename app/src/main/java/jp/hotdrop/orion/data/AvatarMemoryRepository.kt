package jp.hotdrop.orion.data

import android.util.Log
import androidx.room.withTransaction
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import jp.hotdrop.orion.data.local.AvatarJournal
import jp.hotdrop.orion.data.local.MemoryEntry
import jp.hotdrop.orion.data.local.OrionDatabase
import jp.hotdrop.orion.data.local.dao.AvatarKeyword
import jp.hotdrop.orion.data.local.entity.AvatarHistory
import jp.hotdrop.orion.data.local.updateHistory
import jp.hotdrop.orion.model.AvatarEpisode
import jp.hotdrop.orion.model.AvatarSource
import jp.hotdrop.orion.model.AvatarTopic
import jp.hotdrop.orion.model.EPISODE_MS
import jp.hotdrop.orion.model.FusionMood
import jp.hotdrop.orion.model.HOUR_MS
import jp.hotdrop.orion.model.explicitHeading
import jp.hotdrop.orion.model.parseReport
import jp.hotdrop.orion.model.recall
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 8Cの候補選択に使う事実。本文・My Note・代替タイトルを境界の外へ出さない。 */
internal data class AvatarContext(
    val history: AvatarHistory,
    val unread: Int,
    val todaySignals: Int,
    val hasDraft: Boolean,
    val todayResonances: Int,
    val headings: Map<AvatarSource, String>,
    val keywords: List<AvatarKeyword>,
    val recentWords: List<String>,
    val lastWork: AvatarEpisode?,
    val memory: AvatarEpisode?,
)

/** 端末移行する実績と、端末内だけの期限付き記憶を分ける。時刻は操作が成立した時点のものを使う。 */
@Singleton
class AvatarMemoryRepository @Inject constructor(
    private val database: OrionDatabase,
    private val journal: AvatarJournal,
) {
    private val entries = journal.entries()
    private val history = database.avatarHistoryDao()
    private val lock = Mutex()
    private val completed = MutableSharedFlow<AvatarSource>(extraBufferCapacity = 1)
    internal val workCompleted = completed.asSharedFlow()

    /** 記憶の失敗で保存済みの作業を失敗扱いにしない。利用者の記録をログに含めない。 */
    private suspend fun remember(block: suspend () -> Unit) {
        try {
            lock.withLock { block() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w("AvatarMemory", "記憶を更新できませんでした: ${failure.javaClass.simpleName}")
        }
    }

    private fun day(now: Long) = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()

    /** 認証後と前面での定期判定時に呼び、日をまたいでも同じ暦日は一度だけ数える。 */
    suspend fun visit(now: Long) = remember {
        val date = day(now).toEpochDay()
        database.updateHistory { it.visit(date) }
        entries.prune(now = now, episodes = now - EPISODE_MS, speech = now - HOUR_MS)
    }

    suspend fun resonate(now: Long, mood: FusionMood, manual: Boolean) = remember {
        val date = day(now).toEpochDay()
        database.updateHistory {
            it.visit(date).resonate(day = date, mood = mood, manual = manual)
        }
        entries.add(MemoryEntry(topic = AvatarTopic.RESONANCE, occurred = now, mood = mood))
    }

    suspend fun awaken(now: Long) = remember {
        val date = day(now).toEpochDay()
        database.updateHistory { it.copy(firstAwakening = it.firstAwakening ?: date) }
        entries.add(MemoryEntry(topic = AvatarTopic.AWAKENING, occurred = now))
    }

    suspend fun changed(now: Long, mood: FusionMood) = remember {
        entries.add(MemoryEntry(topic = AvatarTopic.MOOD, occurred = now, mood = mood))
    }

    /** 版の一致は読み出し時も確認し、削除と別ファイルの更新の間に終了しても古い記憶を渡さない。 */
    suspend fun forget(topic: AvatarTopic, id: String) = remember {
        entries.forget(topic = topic, id = id)
    }

    suspend fun work(source: AvatarSource, now: Long, reading: Boolean = false) = remember {
        journal.withTransaction {
            if (reading) entries.forgetReading()
            entries.add(
                MemoryEntry(
                    topic = if (reading) AvatarTopic.READING else source.topic,
                    occurred = now,
                    source = source,
                ),
            )
        }
        if (source.topic == AvatarTopic.SIGNAL || source.topic == AvatarTopic.FOCUS) {
            completed.tryEmit(source)
        }
    }

    /** 全文表示した一言のみ記憶する。実際の出来事と発言した話題は別に扱う。 */
    suspend fun spoken(
        now: Long,
        topic: AvatarTopic,
        words: String,
        source: AvatarSource? = null,
        generated: Boolean = false,
    ) = remember {
        if (source != null && !valid(source)) return@remember
        if (generated) {
            val date = day(now).toEpochDay()
            database.updateHistory { it.copy(firstWords = it.firstWords ?: date) }
        }
        val speech = MemoryEntry(topic = topic, occurred = now, source = source, words = words)
        journal.withTransaction {
            entries.prune(now = now, episodes = now - EPISODE_MS, speech = now - HOUR_MS)
            entries.add(speech)
            if (topic in speechTopics) entries.add(speech.copy(words = null))
        }
    }

    internal suspend fun valid(source: AvatarSource): Boolean {
        val version = when (source.topic) {
            AvatarTopic.SIGNAL -> history.signalVersion(source.id.toLong())
            AvatarTopic.FOCUS -> history.focusVersion(source.id.toLong())
            AvatarTopic.REPORT -> history.reportVersion(source.id)
            else -> null
        }
        return version == source.version
    }

    /** 表示直前に必要な数値だけを検証する。Markdownの再解析や話題の再抽選はしない。 */
    internal suspend fun stillCurrent(
        source: AvatarSource?,
        unread: Int?,
        todaySignals: Int?,
        draft: Boolean?,
        resonances: Long?,
        now: Long,
    ): Boolean = database.withTransaction {
        val start = day(now).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        (source == null || valid(source)) &&
            (unread == null || unread == history.unread()) &&
            (todaySignals == null || todaySignals == history.todaySignals(start = start, now = now)) &&
            (draft == null || draft == history.hasDraft()) &&
            (resonances == null || resonances == history.history()?.resonances)
    }

    /** 呼び出しごとに現在の記録を照合する。Markdownの解析ではRoomの書き込みを待たせない。 */
    internal suspend fun context(
        now: Long,
        related: AvatarTopic? = null,
        includeRecords: Boolean = true,
    ): AvatarContext = withContext(Dispatchers.Default) {
        val start = day(now).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val rows = entries.available(now = now, episodes = now - EPISODE_MS, speech = now - HOUR_MS)
        val headings = mutableMapOf<AvatarSource, String>()
        for (id in if (includeRecords) history.latestReports() else emptyList()) {
            val report = database.incomingIntelligenceDao().find(id) ?: continue
            val title = explicitHeading(parseReport(report.markdown)) ?: continue
            headings[AvatarSource(AvatarTopic.REPORT, id, report.updatedAt)] = title
        }
        database.withTransaction {
            val sources = (rows.mapNotNull { it.source } + headings.keys)
                .distinct()
                .filter { valid(it) }
                .toSet()
            val available = rows.filter { it.source == null || it.source in sources }
            val speech = available.filter { it.words != null }
            val episodes = available
                .filter { it.words == null }
                .map { it.episode() }
            AvatarContext(
                history = history.history() ?: AvatarHistory(),
                unread = history.unread(),
                todaySignals = history.todaySignals(start = start, now = now),
                hasDraft = history.hasDraft(),
                todayResonances = episodes.count { it.topic == AvatarTopic.RESONANCE && it.occurred >= start },
                headings = headings.filterKeys { it in sources },
                keywords = if (includeRecords) history.keywords() else emptyList(),
                recentWords = speech.mapNotNull { it.words },
                lastWork = episodes.firstOrNull { it.source != null && it.topic != AvatarTopic.READING },
                memory = episodes.recall(
                    now = now,
                    related = related,
                    recent = speech.mapTo(mutableSetOf()) { it.topic },
                ),
            )
        }
    }

    private companion object {
        val speechTopics = setOf(
            AvatarTopic.GREETING,
            AvatarTopic.TAP,
            AvatarTopic.FLURRY,
            AvatarTopic.PLAY,
            AvatarTopic.IDLE,
        )
    }
}
