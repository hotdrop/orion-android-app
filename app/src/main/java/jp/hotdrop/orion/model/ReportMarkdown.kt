package jp.hotdrop.orion.model

import java.net.URI

/** 週次レポートで使用するブロック。未対応の構文もテキストとして残す。 */
sealed interface ReportBlock {
    data class Line(val text: String) : ReportBlock
    data class Heading(val level: Int, val text: String) : ReportBlock
    data class Code(val text: String) : ReportBlock
    data class Table(val rows: List<List<String>>) : ReportBlock
}

private val heading = Regex(""" {0,3}(#{1,6})[ \t]++(.+)""")
private val fence = Regex(""" {0,3}(`{3,}|~{3,}).*""")
private val separator = Regex(""":?-{3,}:?""")

/** 見出しの判定は表示と共有し、コード例に含まれるH1を除外する。 */
fun reportTitle(
    markdown: String,
    blocks: List<ReportBlock> = parseReport(markdown),
): String {
    require(markdown.isNotBlank())
    return explicitHeading(blocks) ?: markdown.lineSequence().first { it.isNotBlank() }.trim()
}

/** アバターには一覧用の代替タイトルやコード例を渡さない。 */
fun explicitHeading(blocks: List<ReportBlock>): String? =
    blocks.asSequence()
        .filterIsInstance<ReportBlock.Heading>()
        .firstOrNull { it.level == 1 }
        ?.text

/** フェンスと表は複数行をまとめる。閉じ忘れたコードも末尾まで保持する。 */
fun parseReport(markdown: String): List<ReportBlock> = buildList {
    val lines = markdown.lines()
    var index = 0
    while (index < lines.size) {
        val line = lines[index++]
        val delimiter = fence.matchEntire(line)?.groupValues?.get(1)
        val title = heading.matchEntire(line)
        when {
            delimiter != null -> {
                val start = index
                while (index < lines.size) {
                    val candidate = lines[index].trim()
                    if (candidate.length >= delimiter.length && candidate.all { it == delimiter.first() }) break
                    index++
                }
                add(ReportBlock.Code(lines.subList(start, index).joinToString("\n")))
                index++
            }
            title != null && title.groupValues[2].isNotBlank() -> {
                add(ReportBlock.Heading(title.groupValues[1].length, title.groupValues[2].trim()))
            }
            '|' in line && lines.getOrNull(index)?.isDividerFor(line) == true -> {
                val rows = mutableListOf(line.cells())
                index++
                while (index < lines.size && '|' in lines[index] &&
                    !heading.matches(lines[index]) && !fence.matches(lines[index])
                ) {
                    rows.add(lines[index++].cells())
                }
                add(ReportBlock.Table(rows))
            }
            line.isNotBlank() -> add(ReportBlock.Line(line))
        }
    }
}

private fun String.cells() = trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }

private fun String.isDividerFor(header: String): Boolean {
    val columns = cells()
    return '|' in this && columns.size == header.cells().size && columns.all(separator::matches)
}

/** 貼り付けたURLは信頼せず、ホストが明確なHTTPSだけを外部表示する。 */
fun isReportLink(url: String): Boolean = try {
    val uri = URI(url)
    uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() && uri.userInfo == null
} catch (_: java.net.URISyntaxException) {
    false
}
