package ru.nto.guestmanagement.mobile.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.RequestDetails
import ru.nto.guestmanagement.mobile.data.RequestStatus
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.data.SessionStorage
import ru.nto.guestmanagement.mobile.data.formatDateTime
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.StatusLabel
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel
import ru.nto.guestmanagement.mobile.ui.refresh.RefreshGate
import ru.nto.guestmanagement.mobile.ui.refresh.ResumeEffect

data class DetailsUiState(
    val details: RequestDetails? = null,
    val loading: Boolean = false,
    val initialError: Boolean = false,
    val offline: Boolean = false,
    val showCancelDialog: Boolean = false,
    val cancelling: Boolean = false,
    val cancelError: Int? = null,
)

class RequestDetailsViewModel(
    private val api: RequestsApi,
    private val session: SessionStorage,
    private val requestId: Long,
) : ViewModel() {

    private val gate = RefreshGate()

    var state by mutableStateOf(DetailsUiState())
        private set

    private var loadSeq = 0

    fun onResume(onSessionExpired: () -> Unit) {
        if (state.details == null && !state.loading) {
            state = state.copy(loading = true, initialError = false)
        }
        load(onSessionExpired)
    }

    fun refresh(onSessionExpired: () -> Unit) {
        if (state.details == null && !state.loading) {
            state = state.copy(loading = true, initialError = false)
        }
        load(onSessionExpired)
    }

    private fun load(onSessionExpired: () -> Unit) {
        gate.launch(viewModelScope) {
            val seq = ++loadSeq

            val code = session.current()
            if (code == null) {
                state = state.copy(loading = false)
                onSessionExpired()
                return@launch
            }

            when (val result = api.get(code, requestId)) {
                is ApiResult.Success -> {
                    if (seq != loadSeq) return@launch
                    state = state.copy(
                        details = result.value,
                        loading = false,
                        initialError = false,
                        offline = false,
                    )
                }

                ApiResult.Unauthorized -> {
                    session.clear()
                    state = state.copy(loading = false)
                    onSessionExpired()
                }

                else -> {
                    if (seq != loadSeq) return@launch
                    state = if (state.details == null) {
                        state.copy(
                            loading = false,
                            initialError = true,
                            offline = false,
                        )
                    } else {
                        state.copy(
                            loading = false,
                            initialError = false,
                            offline = true,
                        )
                    }
                }
            }
        }
    }

    fun openCancelDialog() {
        state = state.copy(showCancelDialog = true)
    }

    fun dismissCancelDialog() {
        state = state.copy(showCancelDialog = false)
    }

    fun confirmCancel(onSessionExpired: () -> Unit) {
        if (state.cancelling) return

        // Останавливаем возможное обновление, чтобы старый ответ
        // не перезаписал результат отмены.
        loadSeq++
        gate.cancel()

        state = state.copy(
            showCancelDialog = false,
            cancelling = true,
            cancelError = null,
        )

        viewModelScope.launch {
            val code = session.current()
            if (code == null) {
                state = state.copy(cancelling = false)
                onSessionExpired()
                return@launch
            }

            when (val result = api.cancel(code, requestId)) {
                is ApiResult.Success -> {
                    state = state.copy(
                        details = result.value,
                        cancelling = false,
                        cancelError = null,
                    )
                }

                ApiResult.Unauthorized -> {
                    session.clear()
                    state = state.copy(cancelling = false)
                    onSessionExpired()
                }

                is ApiResult.Conflict -> {
                    state = state.copy(
                        cancelling = false,
                        cancelError = R.string.details_cancel_conflict,
                    )
                    // Заявку уже рассмотрели — перечитываем актуальные детали.
                    load(onSessionExpired)
                }

                ApiResult.Network -> {
                    state = state.copy(
                        cancelling = false,
                        cancelError = R.string.details_cancel_network,
                    )
                }

                else -> {
                    state = state.copy(
                        cancelling = false,
                        cancelError = R.string.details_cancel_other,
                    )
                }
            }
        }
    }
}

@Composable
fun RequestDetailsScreen(
    container: AppContainer,
    requestId: Long,
    onBack: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val viewModel: RequestDetailsViewModel = containerViewModel {
        RequestDetailsViewModel(
            api = RequestsApi(container.httpClient),
            session = container.session,
            requestId = requestId,
        )
    }

    val state = viewModel.state

    ResumeEffect {
        viewModel.onResume(onSessionExpired)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onBack,
                modifier = Modifier.testTag(TestIds.DETAILS_BACK),
            ) {
                Text(stringResource(R.string.action_back))
            }
            Text(
                text = stringResource(R.string.details_title),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            TextButton(
                onClick = { viewModel.refresh(onSessionExpired) },
                modifier = Modifier.testTag(TestIds.DETAILS_REFRESH),
            ) {
                Text(stringResource(R.string.action_refresh))
            }
        }

        val details = state.details

        when {
            state.initialError -> {
                BoxedMessage(
                    text = stringResource(R.string.details_error),
                    tag = TestIds.DETAILS_ERROR,
                ) {
                    Button(
                        onClick = { viewModel.refresh(onSessionExpired) },
                        modifier = Modifier.testTag(TestIds.DETAILS_RETRY),
                    ) {
                        Text(stringResource(R.string.action_retry))
                    }
                }
            }

            details == null -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                }
            }

            else -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    if (state.offline) {
                        Text(
                            text = stringResource(R.string.offline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.errorContainer)
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .testTag(TestIds.DETAILS_OFFLINE),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DetailRow(
                            label = stringResource(R.string.details_label_id),
                            value = details.id.toString(),
                            tag = TestIds.DETAILS_ID,
                        )
                        DetailRow(
                            label = stringResource(R.string.details_label_name),
                            value = details.fullName,
                            tag = TestIds.DETAILS_NAME,
                        )
                        DetailRow(
                            label = stringResource(R.string.details_label_phone),
                            value = details.phone,
                            tag = TestIds.DETAILS_PHONE,
                        )
                        if (details.organization != null) {
                            DetailRow(
                                label = stringResource(R.string.details_label_organization),
                                value = details.organization,
                                tag = TestIds.DETAILS_ORGANIZATION,
                            )
                        }
                        DetailRow(
                            label = stringResource(R.string.details_label_purpose),
                            value = details.purpose,
                            tag = TestIds.DETAILS_PURPOSE,
                        )
                        DetailRow(
                            label = stringResource(R.string.details_label_from),
                            value = formatDateTime(details.validFrom),
                            tag = TestIds.DETAILS_VALID_FROM,
                        )
                        DetailRow(
                            label = stringResource(R.string.details_label_to),
                            value = formatDateTime(details.validTo),
                            tag = TestIds.DETAILS_VALID_TO,
                        )

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(R.string.details_label_status),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(4.dp))
                            StatusLabel(details.status, TestIds.DETAILS_STATUS)
                        }

                        DetailRow(
                            label = stringResource(R.string.details_label_created),
                            value = formatDateTime(details.createdAt),
                            tag = TestIds.DETAILS_CREATED_AT,
                        )
                        DetailRow(
                            label = stringResource(R.string.details_label_updated),
                            value = formatDateTime(details.updatedAt),
                            tag = TestIds.DETAILS_UPDATED_AT,
                        )

                        if (details.status == RequestStatus.REJECTED && details.comment != null) {
                            DetailRow(
                                label = stringResource(R.string.details_label_comment),
                                value = details.comment,
                                tag = TestIds.DETAILS_COMMENT,
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.cancelError?.let { errorRes ->
                            Text(
                                text = stringResource(errorRes),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.testTag(TestIds.DETAILS_CANCEL_ERROR),
                            )
                        }

                        if (details.status == RequestStatus.PENDING) {
                            Button(
                                onClick = viewModel::openCancelDialog,
                                enabled = !state.cancelling,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(TestIds.DETAILS_CANCEL),
                            ) {
                                Text(stringResource(R.string.details_cancel))
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.showCancelDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissCancelDialog,
            title = { Text(stringResource(R.string.details_cancel_title)) },
            text = { Text(stringResource(R.string.details_cancel_text)) },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.confirmCancel(onSessionExpired) },
                    modifier = Modifier.testTag(TestIds.DETAILS_CANCEL_CONFIRM),
                ) {
                    Text(stringResource(R.string.details_cancel))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::dismissCancelDialog,
                    modifier = Modifier.testTag(TestIds.DETAILS_CANCEL_DISMISS),
                ) {
                    Text(stringResource(R.string.action_back))
                }
            },
        )
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    tag: String,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.testTag(tag),
        )
    }
}

@Composable
private fun BoxedMessage(
    text: String,
    tag: String,
    action: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = text,
            modifier = Modifier.testTag(tag),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        action()
    }
}
