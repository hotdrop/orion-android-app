package jp.hotdrop.orion.ui.incoming

import androidx.lifecycle.SavedStateHandle
import jp.hotdrop.orion.data.FakeReportDao
import jp.hotdrop.orion.data.IncomingIntelligenceRepository
import jp.hotdrop.orion.navigation.OrionDestination
import jp.hotdrop.orion.ui.incoming.report.ReportDialog
import jp.hotdrop.orion.ui.incoming.report.ReportViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReportViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val dao = FakeReportDao()
    private val repository = IncomingIntelligenceRepository(dao)

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun teardown() {
        Dispatchers.resetMain()
    }

    @Test
    fun fileIsAnEditableDraftUntilSave() = runTest(dispatcher) {
        val vm = ReportViewModel(repository, SavedStateHandle())
        vm.importFile { "# 週報" }
        val draft = vm.uiState.first { !it.busy }
        assertTrue(draft.editing)
        assertEquals("# 週報", draft.source)
        assertEquals(1, dao.records.size)
        vm.change("# 編集後\n本文")
        vm.save()
        vm.uiState.first { !it.busy }
        val saved = dao.records.values.single { it.id != "doc" }
        assertEquals("編集後", saved.title)
        assertEquals("# 編集後\n本文", saved.markdown)
        vm.edit()
        assertFalse(vm.uiState.value.creating)
        vm.importFile { "無効" }
        assertFalse(vm.uiState.value.busy)
    }

    @Test
    fun replacingDraftRequiresConfirmationAfterSuccessfulRead() = runTest(dispatcher) {
        val vm = ReportViewModel(repository, SavedStateHandle())
        vm.change("draft")
        vm.importFile { throw SecurityException() }
        assertNotNull(vm.uiState.first { !it.busy }.error)
        assertEquals("draft", vm.uiState.value.source)
        vm.importFile { "# New" }
        vm.save()
        vm.change("ignored")
        assertEquals(ReportDialog.Replace("# New"), vm.uiState.first { !it.busy }.dialog)
        vm.dismiss()
        assertEquals("draft", vm.uiState.value.source)
        vm.importFile { "# Next" }
        vm.uiState.first { !it.busy }
        vm.confirm()
        assertEquals("# Next", vm.uiState.value.source)
        assertEquals(1, dao.records.size)
        vm.back()
        assertEquals(ReportDialog.Discard, vm.uiState.value.dialog)
    }

    @Test
    fun backDuringImportKeepsDraftEditable() = runTest(dispatcher) {
        val vm = ReportViewModel(repository, SavedStateHandle())
        vm.change("draft")
        vm.importFile {
            try {
                awaitCancellation()
            } catch (_: CancellationException) {
                throw java.io.IOException("Stream closed")
            }
        }
        testScheduler.runCurrent()
        assertTrue(vm.uiState.value.importing)
        vm.back()
        assertFalse(vm.uiState.value.busy)
        assertEquals("draft", vm.uiState.value.source)
        vm.change("updated")
        testScheduler.runCurrent()
        assertEquals("updated", vm.uiState.value.source)
    }

    @Test
    fun importOnceThenMarkReadOnlyFromList() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val vm = ReportViewModel(repository, handle)
        vm.change("# Title\n本文")
        vm.save()
        vm.save()
        vm.uiState.first { !it.busy }
        assertFalse(vm.uiState.value.editing)
        assertEquals(2, dao.records.size)
        val id = checkNotNull(handle.get<String>(OrionDestination.INCOMING_DOCUMENT_ID))
        assertTrue(dao.records.getValue(id).isNew)
        val reader = ReportViewModel(repository, SavedStateHandle(mapOf(OrionDestination.INCOMING_DOCUMENT_ID to id)))
        reader.uiState.first { !it.loading }
        assertFalse(dao.records.getValue(id).isNew)
        reader.edit()
        reader.change("changed")
        reader.back()
        assertEquals(ReportDialog.Discard, reader.uiState.value.dialog)
        reader.confirm()
        assertEquals("# Title\n本文", reader.uiState.value.source)
        reader.askDelete()
        reader.dismiss()
        assertTrue(id in dao.records)
        reader.askDelete()
        reader.confirm()
        reader.closed.first()
        assertFalse(id in dao.records)
    }

    @Test
    fun failedImportKeepsInputForRetry() = runTest(dispatcher) {
        val vm = ReportViewModel(repository, SavedStateHandle())
        dao.failSave = true
        vm.change("draft")
        vm.save()
        val failed = vm.uiState.first { !it.busy }
        assertEquals("draft", failed.source)
        assertNotNull(failed.error)
        dao.failSave = false
        vm.save()
        vm.uiState.first { !it.busy }
        assertFalse(vm.uiState.value.editing)
        assertEquals(2, dao.records.size)
    }
}
