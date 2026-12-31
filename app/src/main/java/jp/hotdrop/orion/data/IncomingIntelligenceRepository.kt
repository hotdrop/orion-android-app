package jp.hotdrop.orion.data

import androidx.room.withTransaction
import java.util.UUID
import javax.inject.Inject
import jp.hotdrop.orion.data.local.OrionDatabase
import jp.hotdrop.orion.data.local.dao.IncomingIntelligenceDao
import jp.hotdrop.orion.data.local.entity.IncomingIntelligenceEntity
import jp.hotdrop.orion.data.local.updateHistory
import jp.hotdrop.orion.model.AvatarSource
import jp.hotdrop.orion.model.AvatarTopic
import jp.hotdrop.orion.model.ReportBlock
import jp.hotdrop.orion.model.parseReport
import jp.hotdrop.orion.model.reportTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * プレビューは保存時に解析した内容を使い、長い原文の二重解析を避ける。
 */
data class SavedReport(
    val id: String,
    val blocks: List<ReportBlock>
)

/**
 * 端末内のレポートを管理する。同名の再取り込みにも独立したIDを発行する。
 */
class IncomingIntelligenceRepository internal constructor(
    private val dao: IncomingIntelligenceDao,
    private val database: OrionDatabase? = null,
    private val memory: AvatarMemoryRepository? = null,
) {
    @Inject
    constructor(database: OrionDatabase, memory: AvatarMemoryRepository) :
        this(database.incomingIntelligenceDao(), database, memory)

    fun observe() = dao.observe()

    suspend fun find(id: String) = dao.find(id)

    /** 長文のタイトル抽出をUIスレッドから外し、原文の改行や空白はそのまま保存する。 */
    suspend fun save(id: String?, markdown: String): SavedReport {
        val [title, blocks] = withContext(Dispatchers.Default) {
            val parsed = parseReport(markdown)
            reportTitle(markdown, parsed) to parsed
        }
        val now = System.currentTimeMillis()
        if (id != null) {
            check(dao.edit(id = id, markdown = markdown, title = title, now = now) == 1)
            memory?.forget(AvatarTopic.REPORT, id)
            return SavedReport(id, blocks)
        }
        val newId = UUID.randomUUID().toString()
        val report = IncomingIntelligenceEntity(
            id = newId,
            title = title,
            markdown = markdown,
            createdAt = now,
            updatedAt = now,
        )
        if (database == null) {
            dao.insert(report)
        } else {
            database.withTransaction {
                dao.insert(report)
                database.updateHistory { it.copy(reports = it.reports + 1) }
            }
            memory?.work(AvatarSource(AvatarTopic.REPORT, newId, now), now)
        }
        return SavedReport(newId, blocks)
    }

    suspend fun markRead(id: String) {
        check(dao.markRead(id) == 1)
        val version = database?.avatarHistoryDao()?.reportVersion(id) ?: return
        memory?.work(
            source = AvatarSource(AvatarTopic.REPORT, id, version),
            now = System.currentTimeMillis(),
            reading = true,
        )
    }

    suspend fun toggleFavorite(id: String) = check(dao.toggleFavorite(id) == 1)

    suspend fun delete(id: String) {
        check(dao.delete(id) == 1)
        memory?.forget(AvatarTopic.REPORT, id)
    }
}
