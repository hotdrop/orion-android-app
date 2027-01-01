package jp.hotdrop.orion.ui.incoming.report

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import jp.hotdrop.orion.data.IncomingIntelligenceRepository
import jp.hotdrop.orion.data.InvalidReportFile
import jp.hotdrop.orion.model.ReportBlock
import jp.hotdrop.orion.model.parseReport
import jp.hotdrop.orion.navigation.OrionDestination
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ReportDialog {
    data object Discard : ReportDialog
    data object Delete : ReportDialog
    data class Replace(val source: String) : ReportDialog
}

data class ReportState(
    val loading: Boolean = false,
    val editing: Boolean = false,
    val creating: Boolean = false,
    val importing: Boolean = false,
    val busy: Boolean = false,
    val source: String = "",
    val blocks: List<ReportBlock> = emptyList(),
    val dialog: ReportDialog? = null,
    val error: String? = null,
)

/**
 * 取り込み・閲覧・原文編集を1つの遷移先で扱う。長文はBundleに複製しない。
 * 保存直後のプレビューでは既読を付けず、一覧から開いた時だけ更新する。
 */
@HiltViewModel
class ReportViewModel @Inject constructor(
    private val repository: IncomingIntelligenceRepository,
    private val handle: SavedStateHandle,
) : ViewModel() {
    private var id: String? = handle[OrionDestination.INCOMING_DOCUMENT_ID]
    private var original = ""
    private var importJob: Job? = null
    private val state = MutableStateFlow(ReportState(editing = id == null, creating = id == null))
    val uiState = state.asStateFlow()
    private val close = Channel<Unit>(Channel.CONFLATED)
    val closed = close.receiveAsFlow()

    init {
        if (id != null) load()
    }

    fun load() {
        val key = id ?: return
        state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val row = checkNotNull(repository.find(key))
                val blocks = withContext(Dispatchers.Default) { parseReport(row.markdown) }
                original = row.markdown
                state.value = ReportState(source = original, blocks = blocks)
                if (row.isNew && handle.get<Boolean>("preview") != true) {
                    repository.markRead(key)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                state.update {
                    val message = if (it.loading) "本文を読み込めませんでした。" else "既読を保存できませんでした。"
                    it.copy(loading = false, error = message)
                }
            }
        }
    }

    fun edit() = state.update { it.copy(editing = true, error = null) }

    fun change(source: String) {
        if (state.value.busy || state.value.dialog != null) return
        state.update { it.copy(source = source, error = null) }
    }

    /** 新規入力だけを対象にする。読み込み中の戻る操作で中止でき、保存はユーザーに委ねる。 */
    internal fun importFile(read: suspend () -> String) {
        val current = state.value
        if (!current.creating || current.busy || current.dialog != null) return
        state.update { it.copy(importing = true, busy = true, error = null) }
        importJob = viewModelScope.launch {
            val result = try {
                val source = read()
                if (current.source.isEmpty()) {
                    current.copy(source = source, error = null)
                } else {
                    current.copy(dialog = ReportDialog.Replace(source), error = null)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: InvalidReportFile) {
                current.copy(error = error.reason)
            } catch (_: Exception) {
                current.copy(error = "ファイルを読み込めませんでした。再度選択してください。")
            }
            // 中止後にプロバイダから遅れて届いた結果で、再入力した本文を戻さない。
            ensureActive()
            state.value = result
        }
    }

    fun back() {
        val current = state.value
        when {
            current.importing -> {
                importJob?.cancel()
                state.update { it.copy(importing = false, busy = false) }
            }
            current.busy -> return
            current.dialog != null -> dismiss()
            current.editing && current.source != original -> state.update { it.copy(dialog = ReportDialog.Discard) }
            else -> leaveEditorOrClose()
        }
    }

    private fun leaveEditorOrClose() {
        if (state.value.editing && id != null) {
            state.update { it.copy(editing = false, dialog = null, source = original, error = null) }
        } else {
            close.trySend(Unit)
        }
    }

    fun askDelete() = state.update { it.copy(dialog = ReportDialog.Delete) }

    fun dismiss() = state.update { it.copy(dialog = null) }

    fun confirm() {
        when (val dialog = state.value.dialog) {
            is ReportDialog.Replace -> state.update { it.copy(source = dialog.source, dialog = null) }
            ReportDialog.Discard -> leaveEditorOrClose()
            ReportDialog.Delete -> write("削除できませんでした。") {
                repository.delete(checkNotNull(id))
                close.send(Unit)
            }
            null -> Unit
        }
    }

    fun save() {
        val source = state.value.source
        if (!state.value.editing || state.value.dialog != null || source.isBlank()) return
        write("保存できませんでした。入力を保持しています。") {
            val savedReport = repository.save(id = id, markdown = source)
            handle[OrionDestination.INCOMING_DOCUMENT_ID] = savedReport.id
            handle["preview"] = true
            id = savedReport.id
            original = source
            state.value = ReportState(source = source, blocks = savedReport.blocks)
        }
    }

    /**
     * 書き込みを直列化し、失敗時は原文を残す。画面破棄によるキャンセルは通知しない。
     */
    private fun write(message: String, operation: suspend () -> Unit) {
        if (state.value.busy) return
        state.update { it.copy(busy = true, dialog = null, error = null) }
        viewModelScope.launch {
            try {
                operation()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                state.update { it.copy(busy = false, error = message) }
            }
        }
    }
}
