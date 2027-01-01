package jp.hotdrop.orion.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import java.io.InputStream
import java.nio.charset.CharacterCodingException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

private const val MAX_REPORT_BYTES = 256 * 1024

/** 画面に表示できる検証エラーだけを外部プロバイダの例外と区別する。 */
internal class InvalidReportFile(val reason: String) : Exception(reason)

/** MIME型が不明なダウンロードも扱えるよう、表示名を確認して一時権限で原文だけを読む。 */
internal suspend fun readReportFile(resolver: ContentResolver, uri: Uri): String = runInterruptible(Dispatchers.IO) {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT && !uri.authority.isNullOrBlank())
    val columns = arrayOf(OpenableColumns.DISPLAY_NAME)
    val name = resolver.query(uri, columns, null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
    if (name?.substringAfterLast('.', "")?.lowercase() !in setOf("md", "markdown")) {
        throw InvalidReportFile(".md または .markdown ファイルを選択してください。")
    }
    checkNotNull(resolver.openInputStream(uri)).use(::decodeReport)
}

/** 編集欄の負荷を抑えるため実際のバイト数で制限し、切り詰めや文字化けを防ぐ。 */
internal fun decodeReport(input: InputStream): String {
    val bytes = input.readNBytes(MAX_REPORT_BYTES + 1)
    if (bytes.size > MAX_REPORT_BYTES) {
        throw InvalidReportFile("256 KiB以下のファイルを選択してください。")
    }
    val source = try {
        bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
    } catch (_: CharacterCodingException) {
        throw InvalidReportFile("UTF-8のMarkdownファイルを選択してください。")
    }
    if ('\u0000' in source) {
        throw InvalidReportFile("UTF-8のMarkdownファイルを選択してください。")
    }
    if (source.isBlank()) {
        throw InvalidReportFile("ファイルに本文がありません。")
    }
    return source
}
