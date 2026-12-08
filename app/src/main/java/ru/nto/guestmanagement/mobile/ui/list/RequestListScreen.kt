package ru.nto.guestmanagement.mobile.ui.list

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.RequestStatus
import ru.nto.guestmanagement.mobile.data.RequestSummary
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.data.SessionStorage
import ru.nto.guestmanagement.mobile.data.formatDate
import ru.nto.guestmanagement.mobile.data.formatInterval
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.StatusLabel
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel
import ru.nto.guestmanagement.mobile.ui.refresh.RefreshGate
import ru.nto.guestmanagement.mobile.ui.refresh.ResumeEffect

data class RequestListUiState(
    val items: List<RequestSummary>? = null,
    val selectedFilter: RequestStatus? = null,
    val loading: Boolean = false,
    val initialError: Boolean = false,
    val offline: Boolean = false,
)

class RequestListViewModel(
    private val api: RequestsApi,
    private val session: SessionStorage,
) : ViewModel() {

    private val gate = RefreshGate()

    private val _state = MutableStateFlow(RequestListUiState())
    val state = _state.asStateFlow()

    private var requestId = 0

    fun onResume(onSessionExpired: () -> Unit) {
        val current = _state.value
        if (current.items == null && !current.loading) {
            _state.update {
                it.copy(loading = true, initialError = false, offline = false)
            }
        }
        load(onSessionExpired)
    }

    fun refresh(onSessionExpired: () -> Unit) {
        val current = _state.value
        if (current.items == null && !current.loading) {
            _state.update {
                it.copy(loading = true, initialError = false, offline = false)
            }
        }
        load(onSessionExpired)
    }

    fun selectFilter(filter: RequestStatus?, onSessionExpired: () -> Unit) {
        if (filter == _state.value.selectedFilter) return

        requestId++
        gate.cancel()

        _state.update {
            it.copy(
                selectedFilter = filter,
                items = null,
                loading = true,
                initialError = false,
                offline = false,
            )
        }

        load(onSessionExpired)
    }

    fun logout(onLoggedOut: () -> Unit) {
        requestId++
        gate.cancel()

        viewModelScope.launch {
            session.clear()
            onLoggedOut()
        }
    }

    private fun load(onSessionExpired: () -> Unit) {
        val filter = _state.value.selectedFilter

        gate.launch(viewModelScope) {
            val request = ++requestId

            val code = session.current()
            if (code == null) {
                _state.update { it.copy(loading = false) }
                onSessionExpired()
                return@launch
            }

            when (val result = api.list(code, filter)) {
                is ApiResult.Success -> {
                    if (request != requestId) return@launch
                    _state.update {
                        it.copy(
                            items = result.value,
                            loading = false,
                            initialError = false,
                            offline = false,
                        )
                    }
                }

                ApiResult.Unauthorized -> {
                    session.clear()
                    _state.update { it.copy(loading = false) }
                    onSessionExpired()
                }

                else -> {
                    if (request != requestId) return@launch
                    _state.update {
                        if (it.items == null) {
                            it.copy(
                                loading = false,
                                initialError = true,
                                offline = false,
                            )
                        } else {
                            it.copy(
                                loading = false,
                                initialError = false,
                                offline = true,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun RequestListScreen(
    container: AppContainer,
    onOpenDetails: (Long) -> Unit,
    onAddRequest: () -> Unit,
    onLogout: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val viewModel: RequestListViewModel = containerViewModel {
        RequestListViewModel(
            api = RequestsApi(container.httpClient),
            session = container.session,
        )
    }

    val state by viewModel.state.collectAsStateWithLifecycle()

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
                .padding(start = 16.dp, end = 4.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.list_title),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            TextButton(
                onClick = { viewModel.logout(onLogout) },
                modifier = Modifier.testTag(TestIds.REQUESTS_LOGOUT),
            ) {
                Text(stringResource(R.string.action_logout))
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { viewModel.refresh(onSessionExpired) },
                modifier = Modifier
                    .weight(1f)
                    .testTag(TestIds.REQUESTS_REFRESH),
            ) {
                Text(stringResource(R.string.action_refresh))
            }
            Button(
                onClick = onAddRequest,
                modifier = Modifier
                    .weight(1f)
                    .testTag(TestIds.REQUESTS_ADD),
            ) {
                Text(stringResource(R.string.action_add))
            }
        }

        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.selectedFilter == null,
                onClick = { viewModel.selectFilter(null, onSessionExpired) },
                label = { Text(stringResource(R.string.filter_all)) },
                modifier = Modifier.testTag(TestIds.REQUESTS_FILTER_ALL),
            )
            FilterChip(
                selected = state.selectedFilter == RequestStatus.PENDING,
                onClick = { viewModel.selectFilter(RequestStatus.PENDING, onSessionExpired) },
                label = { Text(stringResource(R.string.filter_pending)) },
                modifier = Modifier.testTag(TestIds.REQUESTS_FILTER_PENDING),
            )
            FilterChip(
                selected = state.selectedFilter == RequestStatus.APPROVED,
                onClick = { viewModel.selectFilter(RequestStatus.APPROVED, onSessionExpired) },
                label = { Text(stringResource(R.string.filter_approved)) },
                modifier = Modifier.testTag(TestIds.REQUESTS_FILTER_APPROVED),
            )
            FilterChip(
                selected = state.selectedFilter == RequestStatus.REJECTED,
                onClick = { viewModel.selectFilter(RequestStatus.REJECTED, onSessionExpired) },
                label = { Text(stringResource(R.string.filter_rejected)) },
                modifier = Modifier.testTag(TestIds.REQUESTS_FILTER_REJECTED),
            )
            FilterChip(
                selected = state.selectedFilter == RequestStatus.CANCELLED,
                onClick = { viewModel.selectFilter(RequestStatus.CANCELLED, onSessionExpired) },
                label = { Text(stringResource(R.string.filter_cancelled)) },
                modifier = Modifier.testTag(TestIds.REQUESTS_FILTER_CANCELLED),
            )
        }

        val items = state.items

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (state.offline && items != null) {
                    Text(
                        text = stringResource(R.string.offline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .testTag(TestIds.REQUESTS_OFFLINE),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    when {
                        state.initialError -> CenteredMessage(
                            text = stringResource(R.string.list_error),
                            tag = TestIds.REQUESTS_ERROR,
                        )

                        items == null -> Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }

                        items.isEmpty() -> CenteredMessage(
                            text = stringResource(R.string.list_empty),
                            tag = TestIds.REQUESTS_EMPTY,
                        )

                        else -> LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = 16.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(
                                items = items,
                                key = { _, item -> item.id },
                            ) { index, item ->
                                RequestCard(
                                    item = item,
                                    index = index,
                                    openDetails = { onOpenDetails(item.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CenteredMessage(text: String, tag: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            modifier = Modifier.testTag(tag),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun RequestCard(
    item: RequestSummary,
    index: Int,
    openDetails: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(TestIds.requestsPos(index))
            .semantics {
                onClick {
                    openDetails()
                    true
                }
            },
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
            shape = shape,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface,
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.fullName,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(TestIds.REQUEST_NAME),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(8.dp))
                    StatusLabel(item.status, TestIds.REQUEST_STATUS)
                }

                Spacer(Modifier.height(6.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = formatDate(item.validFrom),
                        modifier = Modifier.testTag(TestIds.REQUEST_DATE),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = formatInterval(item.validFrom, item.validTo),
                        modifier = Modifier.testTag(TestIds.REQUEST_TIME),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Отдельный прозрачный слой: клик не объединяет семантику текстов карточки.
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable(onClick = openDetails),
        )
    }
}
