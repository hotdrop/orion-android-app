package jp.hotdrop.orion.data.llm

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

internal fun interface ModelSource {
    suspend fun copyDocument(
        files: LlmModelRepository,
        uri: Uri,
        onProgress: (Long) -> Unit,
        validate: suspend (File) -> Unit,
    )
}

/**
 * 一時的な読み取り許可の間にストリームを閉じる。元URIを保存・削除しない。
 */
internal class AndroidModelSource(
    private val resolver: ContentResolver
) : ModelSource {
    override suspend fun copyDocument(
        files: LlmModelRepository,
        uri: Uri,
        onProgress: (Long) -> Unit,
        validate: suspend (File) -> Unit,
    ) {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val metadata = resolver.query(uri, columns, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val name = cursor.getString(0) ?: "model.litertlm"
            val size = if (cursor.isNull(1)) null else cursor.getLong(1).takeIf { it >= 0 }
            name to size
        }
        val name = metadata?.first ?: "model.litertlm"
        require(name.endsWith(".litertlm", ignoreCase = true)) { ".litertlm を選択してください。" }
        checkNotNull(resolver.openInputStream(uri)).use { input ->
            files.install(
                name = name,
                size = metadata?.second,
                source = input,
                onProgress = onProgress,
                validate = validate,
            )
        }
    }
}
