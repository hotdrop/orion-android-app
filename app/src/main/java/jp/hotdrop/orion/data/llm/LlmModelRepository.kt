package jp.hotdrop.orion.data.llm

import java.io.File
import java.io.FileDescriptor
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class ModelInfo(
    val name: String,
    val bytes: Long,
)

/**
 * 呼び出し側でエンジン停止と排他を保証する。選択元の名前は表示用にのみ保存し、
 * プロバイダが返す名前やパスでコピー先を決めない。
 */
internal class LlmModelRepository(
    root: File,
    val cache: File,
    private val allocateBytes: (FileDescriptor, Long) -> Unit,
) {
    private val current = root.resolve("current")
    private val previous = root.resolve("previous")
    private val staging = root.resolve("staging")
    val model: File get() = current.resolve(MODEL)

    // モデルと同じディレクトリに記録し、交換失敗時は旧版の選択も一緒に復元する。
    private val autoLoad get() = current.resolve(AUTO_LOAD)

    fun shouldRestoreLoad(): Boolean = autoLoad.isFile ||
        (!current.exists() && previous.resolve(AUTO_LOAD).isFile)

    fun rememberLoad(enabled: Boolean) {
        if (enabled) {
            if (!autoLoad.isFile) Files.createFile(autoLoad.toPath())
        } else {
            Files.deleteIfExists(autoLoad.toPath())
        }
    }

    fun info(): ModelInfo? {
        if (!model.isFile) return null
        val label = current.resolve("name")
        return ModelInfo(
            name = if (label.isFile) label.readText() else MODEL,
            bytes = model.length(),
        )
    }

    fun cacheBytes(): Long = cache.walk().filter { it.isFile }.sumOf { it.length() }

    /** 交換途中のプロセス終了時、公開済みの新版がなければ旧版を戻す。 */
    fun recover() {
        if (!current.exists() && previous.exists()) {
            move(previous, current)
        }
        previous.erase()
        staging.erase()
    }

    /**
     * ストリームは呼び出し元が閉じる。検証済みのディレクトリ単位で公開し、
     * 検証失敗、容量不足、キャンセルの場合は公開前のモデルを残す。
     */
    suspend fun install(
        name: String,
        size: Long?,
        source: InputStream,
        onProgress: (Long) -> Unit,
        validate: suspend (File) -> Unit,
    ) {
        recover()
        check(staging.mkdirs()) { "作業領域を作成できません。" }
        try {
            val candidate = staging.resolve(MODEL)
            val buffer = ByteArray(1024 * 1024)
            var total = 0L
            candidate.outputStream().use { output ->
                // 事前確保でファイル長が変わるため、コピー完了は実際に読み取ったバイト数で判定する。
                if (size != null && size > 0) {
                    currentCoroutineContext().ensureActive()
                    try {
                        allocateBytes(output.fd, size)
                    } catch (failure: IOException) {
                        throw IOException("モデルの保存領域を確保できません。空き容量を確認してください。", failure)
                    }
                }
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = source.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    total += count
                    onProgress(total)
                }
                output.fd.sync()
            }
            check(total > 0 && (size == null || size == total)) { "コピーが不完全です。" }
            staging.resolve("name").writeText(name.take(240))
            currentCoroutineContext().ensureActive()
            validate(candidate)
            currentCoroutineContext().ensureActive()
            if (current.exists()) move(current, previous)
            move(staging, current)
        } finally {
            recover()
        }
    }

    fun remove() {
        recover()
        clearCache()
        current.erase()
    }

    fun clearCache() = cache.erase()

    private fun File.erase() {
        if (exists() && !deleteRecursively()) throw IOException("ファイルを削除できません。")
    }

    private fun move(from: File, to: File) {
        Files.move(from.toPath(), to.toPath(), ATOMIC_MOVE)
    }

    private companion object {
        const val AUTO_LOAD = "auto-load"
        const val MODEL = "model.litertlm"
    }
}
