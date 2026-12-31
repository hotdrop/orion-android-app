package jp.hotdrop.orion.data.llm

import android.content.Context
import android.os.storage.StorageManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.Executors
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/** 自動LOADの選択だけをSDK初期化前に確認できるよう、保存先を分けて提供する。 */
@Module
@InstallIn(SingletonComponent::class)
object NeuralEngineModule {
    @Provides
    @Singleton
    internal fun provideModelFiles(@ApplicationContext context: Context): LlmModelRepository {
        val storage = checkNotNull(context.getSystemService(StorageManager::class.java))
        return LlmModelRepository(
            root = context.noBackupFilesDir.resolve("llm"),
            cache = context.cacheDir.resolve("llm"),
            allocateBytes = storage::allocateBytes,
        )
    }

    @Provides
    @Singleton
    internal fun provideRepository(
        @ApplicationContext context: Context,
        monitor: EngineMonitor,
        files: LlmModelRepository,
    ): LocalLlmRepository {
        monitor.current.value = EngineState()
        val repository = DefaultLocalLlmRepository(
            monitor = monitor,
            files = files,
            source = AndroidModelSource(context.contentResolver),
            engine = LiteRtEngine(),
            dispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher(),
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope.launch {
            ProcessLifecycleOwner.get().lifecycle.addObserver(BackgroundRelease(scope, repository))
            runEngineCommand { repository.restore() }
        }
        return repository
    }
}

/** タブ切替では解放せず、バックグラウンド移行後も処理中なら完了を待つ。 */
private class BackgroundRelease(
    private val scope: CoroutineScope,
    private val repository: LocalLlmRepository,
) : DefaultLifecycleObserver {
    private var pending: Job? = null

    override fun onStart(owner: LifecycleOwner) {
        pending?.cancel()
    }

    override fun onStop(owner: LifecycleOwner) {
        pending = scope.launch {
            delay(60_000.milliseconds)
            val idle = repository.state.first { !it.busy }
            if (idle.phase == EnginePhase.ONLINE) {
                runEngineCommand { repository.unload(automatic = true) }
            }
        }
    }
}
