package jp.hotdrop.orion.ui.incoming

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.core.net.toUri
import jp.hotdrop.orion.ui.drive.GoogleDriveAuthorizationResult
import jp.hotdrop.orion.ui.drive.rememberGoogleDriveAuthorization
import java.net.URI
import java.net.URISyntaxException

@Composable
fun IncomingIntelligenceRoute(
    onOpenSettings: () -> Unit,
    onEditMemo: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: IncomingIntelligenceViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val authorizeDrive = rememberGoogleDriveAuthorization { result ->
        when (result) {
            is GoogleDriveAuthorizationResult.Authorized -> viewModel.synchronize(result.accessToken)
            GoogleDriveAuthorizationResult.Cancelled -> viewModel.reportAuthorizationFailure()
            is GoogleDriveAuthorizationResult.Failed -> viewModel.reportAuthorizationFailure()
        }
    }

    IncomingIntelligenceScreen(
        uiState = uiState,
        onSync = {
            if (viewModel.beginSynchronization()) {
                authorizeDrive()
            }
        },
        onOpenSettings = onOpenSettings,
        onOpenDocument = { document ->
            if (openExternalDocument(context, document.webUrl)) {
                viewModel.markDocumentOpened(document.id)
            } else {
                viewModel.reportOpenFailure()
            }
        },
        onToggleFavorite = viewModel::toggleFavorite,
        onFavoritesOnlyChanged = viewModel::setFavoritesOnly,
        onEditMemo = onEditMemo,
        onRequestDelete = viewModel::requestDelete,
        onDismissDelete = viewModel::dismissDelete,
        onConfirmDelete = viewModel::confirmDelete,
        modifier = modifier,
    )
}

/** 保存済みのURLも起動前に検証し、ユーザー情報やポートを含まないDriveとDocsのHTTPSリンクに限定する。 */
internal fun isAllowedDocumentUrl(url: String): Boolean {
    val uri = try {
        URI(url)
    } catch (_: URISyntaxException) {
        return false
    }
    return uri.scheme == "https" && when (uri.rawAuthority?.lowercase()) {
        "drive.google.com", "docs.google.com" -> true
        else -> false
    }
}

private fun openExternalDocument(context: Context, url: String): Boolean {
    if (!isAllowedDocumentUrl(url)) return false

    return try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
