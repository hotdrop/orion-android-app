package jp.hotdrop.orion.ui.incoming

import jp.hotdrop.orion.ui.incoming.uistate.IncomingIntelligenceStatusToneEnum
import jp.hotdrop.orion.ui.incoming.uistate.IncomingIntelligenceUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IncomingIntelligenceStatusPresentationTest {
    @Test
    fun driveNotConfigured_takesPriority() {
        val status = IncomingIntelligenceUiState(
            isSyncing = true,
            isOffline = true,
            errorMessage = "error",
        ).toStatusUiState()

        assertEquals("UPLINK STANDBY", status?.code)
        assertEquals(IncomingIntelligenceStatusToneEnum.Warning, status?.tone)
    }

    @Test
    fun syncing_takesPriorityOverErrorAndOffline() {
        val status = IncomingIntelligenceUiState(
            isDriveConfigured = true,
            isSyncing = true,
            isOffline = true,
            errorMessage = "error",
        ).toStatusUiState()

        assertEquals("UPLINK RECEIVING", status?.code)
        assertEquals(IncomingIntelligenceStatusToneEnum.Normal, status?.tone)
    }

    @Test
    fun error_takesPriorityOverOfflineAndKeepsMessage() {
        val status = IncomingIntelligenceUiState(
            isDriveConfigured = true,
            isOffline = true,
            errorMessage = "認証エラー",
        ).toStatusUiState()

        assertEquals("UPLINK ERROR", status?.code)
        assertEquals("認証エラー", status?.description)
        assertEquals(IncomingIntelligenceStatusToneEnum.Error, status?.tone)
    }

    @Test
    fun offline_usesCachedStatus() {
        val status = IncomingIntelligenceUiState(
            isDriveConfigured = true,
            isOffline = true,
        ).toStatusUiState()

        assertEquals("UPLINK OFFLINE CACHE", status?.code)
        assertEquals(IncomingIntelligenceStatusToneEnum.Warning, status?.tone)
    }

    @Test
    fun connectedIdle_hasNoPersistentStatus() {
        val status = IncomingIntelligenceUiState(
            isDriveConfigured = true,
        ).toStatusUiState()

        assertNull(status)
    }
}
