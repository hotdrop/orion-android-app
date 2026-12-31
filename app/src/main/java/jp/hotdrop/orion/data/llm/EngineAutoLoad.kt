package jp.hotdrop.orion.data.llm

import dagger.Lazy
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 認証後の前面復帰につき一度だけ確認し、未設定ならSDKや復旧処理を起動しない。 */
class EngineAutoLoad @Inject internal constructor(
    private val files: LlmModelRepository,
    private val repository: Lazy<LocalLlmRepository>,
) {
    suspend fun resume() {
        if (!withContext(Dispatchers.IO) { files.shouldRestoreLoad() }) return
        runEngineCommand { repository.get().loadAutomatically() }
    }
}
