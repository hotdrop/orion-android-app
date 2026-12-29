package jp.hotdrop.orion.data

import jp.hotdrop.orion.data.local.dao.IncomingIntelligenceDao
import jp.hotdrop.orion.data.local.entity.IncomingIntelligenceEntity
import jp.hotdrop.orion.data.local.entity.ReportSummary
import kotlinx.coroutines.flow.flowOf

class FakeReportDao : IncomingIntelligenceDao {
    val records = mutableMapOf(
        "doc" to IncomingIntelligenceEntity(
            id = "doc",
            title = "Title",
            markdown = "# Title",
            createdAt = 1,
            updatedAt = 1,
        ),
    )
    var failSave = false

    override fun observe() = flowOf(emptyList<ReportSummary>())

    override suspend fun find(id: String) = records[id]

    override suspend fun insert(report: IncomingIntelligenceEntity) {
        check(!failSave)
        records[report.id] = report
    }

    override suspend fun edit(id: String, markdown: String, title: String, now: Long): Int {
        check(!failSave)
        val row = records[id] ?: return 0
        records[id] = row.copy(markdown = markdown, title = title, updatedAt = now)
        return 1
    }

    override suspend fun saveMemo(id: String, memo: String): Int {
        check(!failSave)
        val row = records[id] ?: return 0
        records[id] = row.copy(memo = memo)
        return 1
    }

    override suspend fun markRead(id: String): Int {
        records[id] = records.getValue(id).copy(isNew = false)
        return 1
    }

    override suspend fun toggleFavorite(id: String): Int = error("Unexpected toggle")

    override suspend fun delete(id: String): Int = if (records.remove(id) == null) 0 else 1
}
