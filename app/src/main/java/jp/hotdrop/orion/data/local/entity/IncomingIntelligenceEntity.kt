package jp.hotdrop.orion.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** 原文を保持する。タイトルは一覧表示用に原文の保存時に再計算する。 */
@Entity(tableName = "reports")
data class IncomingIntelligenceEntity(
    @PrimaryKey val id: String,
    val title: String,
    val markdown: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isNew: Boolean = true,
    val isFavorite: Boolean = false,
    val memo: String = "",
)

/** 一覧の監視やメモ編集で全レポートの本文を読み込まない。 */
data class ReportSummary(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isNew: Boolean,
    val isFavorite: Boolean,
    val memo: String,
)
