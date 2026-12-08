package ru.nto.guestmanagement.mobile.ui.form

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.CreateRequestBody
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.data.SessionStorage
import ru.nto.guestmanagement.mobile.data.TimeProvider
import ru.nto.guestmanagement.mobile.data.toApi
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle

private val DATE_PATTERN = Regex("""\d{2}\.\d{2}\.\d{4}""")
private val TIME_PATTERN = Regex("""\d{2}:\d{2}""")
private val PHONE_PATTERN = Regex("""\+7\d{10}""")

private val DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.uuuu")
    .withResolverStyle(ResolverStyle.STRICT)
private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")
    .withResolverStyle(ResolverStyle.STRICT)

private const val SERVER_FULL_NAME = "fullName"
private const val SERVER_PHONE = "phone"
private const val SERVER_ORGANIZATION = "organization"
private const val SERVER_PURPOSE = "purpose"
private const val SERVER_VALID_FROM = "validFrom"
private const val SERVER_VALID_TO = "validTo"

enum class FormField {
    FULL_NAME,
    PHONE,
    ORGANIZATION,
    PURPOSE,
    DATE,
    VALID_FROM,
    VALID_TO,
}

data class FormUiState(
    val fullName: String = "",
    val phone: String = "",
    val organization: String = "",
    val purpose: String = "",
    val date: String = "",
    val timeFrom: String = "",
    val timeTo: String = "",
    val attempted: Boolean = false,
    val submitting: Boolean = false,
    val serverErrors: Map<String, String> = emptyMap(),
    val commonError: Int? = null,
)

private data class FormValidation(
    val fullName: String,
    val phone: String,
    val organization: String?,
    val purpose: String,
    val validFrom: LocalDateTime?,
    val validTo: LocalDateTime?,
    val errors: Map<FormField, Int>,
)

class RequestFormViewModel(
    private val api: RequestsApi,
    private val session: SessionStorage,
    private val timeProvider: TimeProvider,
) : ViewModel() {

    var state by mutableStateOf(FormUiState())
        private set

    val clientErrors: Map<FormField, Int>
        get() = validate().errors

    fun onFullNameChange(value: String) {
        state = state.copy(
            fullName = value,
            serverErrors = state.serverErrors - SERVER_FULL_NAME,
            commonError = null,
        )
    }

    fun onPhoneChange(value: String) {
        state = state.copy(
            phone = value,
            serverErrors = state.serverErrors - SERVER_PHONE,
            commonError = null,
        )
    }

    fun onOrganizationChange(value: String) {
        state = state.copy(
            organization = value,
            serverErrors = state.serverErrors - SERVER_ORGANIZATION,
            commonError = null,
        )
    }

    fun onPurposeChange(value: String) {
        state = state.copy(
            purpose = value,
            serverErrors = state.serverErrors - SERVER_PURPOSE,
            commonError = null,
        )
    }

    // Правка даты НЕ сбрасывает серверные ошибки validFrom/validTo.
    fun onDateChange(value: String) {
        state = state.copy(
            date = value,
            commonError = null,
        )
    }

    fun onTimeFromChange(value: String) {
        state = state.copy(
            timeFrom = value,
            serverErrors = state.serverErrors - SERVER_VALID_FROM,
            commonError = null,
        )
    }

    fun onTimeToChange(value: String) {
        state = state.copy(
            timeTo = value,
            serverErrors = state.serverErrors - SERVER_VALID_TO,
            commonError = null,
        )
    }

    fun submit(onCreated: () -> Unit, onSessionExpired: () -> Unit) {
        if (state.submitting) return

        val validation = validate()

        state = state.copy(
            attempted = true,
            serverErrors = emptyMap(),
            commonError = null,
        )

        if (validation.errors.isNotEmpty()) return

        val validFrom = validation.validFrom ?: return
        val validTo = validation.validTo ?: return

        val body = CreateRequestBody(
            fullName = validation.fullName,
            phone = validation.phone,
            organization = validation.organization,
            purpose = validation.purpose,
            validFrom = validFrom.toApi(),
            validTo = validTo.toApi(),
        )

        state = state.copy(submitting = true)

        viewModelScope.launch {
            val code = session.current()
            if (code == null) {
                state = state.copy(submitting = false)
                onSessionExpired()
                return@launch
            }

            when (val result = api.create(code, body)) {
                is ApiResult.Success -> {
                    state = state.copy(submitting = false)
                    onCreated()
                }

                ApiResult.Unauthorized -> {
                    session.clear()
                    state = state.copy(submitting = false)
                    onSessionExpired()
                }

                is ApiResult.Conflict -> {
                    state = state.copy(
                        submitting = false,
                        commonError = R.string.form_error_duplicate,
                    )
                }

                is ApiResult.FieldErrors -> {
                    state = state.copy(
                        submitting = false,
                        serverErrors = result.errors,
                    )
                }

                ApiResult.Network -> {
                    state = state.copy(
                        submitting = false,
                        commonError = R.string.form_error_network,
                    )
                }

                else -> {
                    state = state.copy(
                        submitting = false,
                        commonError = R.string.form_error_other,
                    )
                }
            }
        }
    }

    private fun validate(): FormValidation {
        val fullName = state.fullName.trim()
        val phone = state.phone.trim()
        val organizationText = state.organization.trim()
        val purpose = state.purpose.trim()
        val dateText = state.date.trim()
        val fromText = state.timeFrom.trim()
        val toText = state.timeTo.trim()

        val errors = linkedMapOf<FormField, Int>()

        if (fullName.length !in 5..150) {
            errors[FormField.FULL_NAME] = R.string.form_error_full_name
        }
        if (!PHONE_PATTERN.matches(phone)) {
            errors[FormField.PHONE] = R.string.form_error_phone
        }
        if (organizationText.length > 150) {
            errors[FormField.ORGANIZATION] = R.string.form_error_organization
        }
        if (purpose.length !in 5..200) {
            errors[FormField.PURPOSE] = R.string.form_error_purpose
        }

        val date = parseDate(dateText)
        if (date == null) {
            errors[FormField.DATE] = R.string.form_error_date
        }

        val fromTime = parseTime(fromText)
        if (fromTime == null) {
            errors[FormField.VALID_FROM] = R.string.form_error_time_from_format
        }

        val toTime = parseTime(toText)
        if (toTime == null) {
            errors[FormField.VALID_TO] = R.string.form_error_time_to_format
        }

        val validFrom = if (date != null && fromTime != null) {
            LocalDateTime.of(date, fromTime)
        } else {
            null
        }
        val validTo = if (date != null && toTime != null) {
            LocalDateTime.of(date, toTime)
        } else {
            null
        }

        if (validFrom != null && validFrom.isBefore(timeProvider.now())) {
            errors[FormField.VALID_FROM] = R.string.form_error_time_from_past
        }
        if (validFrom != null && validTo != null && !validTo.isAfter(validFrom)) {
            errors[FormField.VALID_TO] = R.string.form_error_time_to_order
        }

        return FormValidation(
            fullName = fullName,
            phone = phone,
            organization = organizationText.ifEmpty { null },
            purpose = purpose,
            validFrom = validFrom,
            validTo = validTo,
            errors = errors,
        )
    }

    private fun parseDate(value: String): LocalDate? {
        if (!DATE_PATTERN.matches(value)) return null
        return try {
            LocalDate.parse(value, DATE_FORMAT)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    private fun parseTime(value: String): LocalTime? {
        if (!TIME_PATTERN.matches(value)) return null
        return try {
            LocalTime.parse(value, TIME_FORMAT)
        } catch (_: DateTimeParseException) {
            null
        }
    }
}

@Composable
fun RequestFormScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onCreated: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val viewModel: RequestFormViewModel = containerViewModel {
        RequestFormViewModel(
            api = RequestsApi(container.httpClient),
            session = container.session,
            timeProvider = container.timeProvider,
        )
    }

    val state = viewModel.state
    val clientErrors = if (state.attempted) viewModel.clientErrors else emptyMap()
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.form_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            TextButton(
                onClick = onBack,
                modifier = Modifier.testTag(TestIds.FORM_BACK),
            ) {
                Text(stringResource(R.string.action_back))
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = state.fullName,
                onValueChange = viewModel::onFullNameChange,
                label = { Text(stringResource(R.string.form_full_name)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TestIds.FORM_FULL_NAME),
            )
            FieldError(
                resId = clientErrors[FormField.FULL_NAME],
                server = state.serverErrors[SERVER_FULL_NAME],
                tag = TestIds.FORM_ERROR_FULL_NAME,
            )

            OutlinedTextField(
                value = state.phone,
                onValueChange = viewModel::onPhoneChange,
                label = { Text(stringResource(R.string.form_phone)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TestIds.FORM_PHONE),
            )
            FieldError(
                resId = clientErrors[FormField.PHONE],
                server = state.serverErrors[SERVER_PHONE],
                tag = TestIds.FORM_ERROR_PHONE,
            )

            OutlinedTextField(
                value = state.organization,
                onValueChange = viewModel::onOrganizationChange,
                label = { Text(stringResource(R.string.form_organization)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TestIds.FORM_ORGANIZATION),
            )
            FieldError(
                resId = clientErrors[FormField.ORGANIZATION],
                server = state.serverErrors[SERVER_ORGANIZATION],
                tag = TestIds.FORM_ERROR_ORGANIZATION,
            )

            OutlinedTextField(
                value = state.purpose,
                onValueChange = viewModel::onPurposeChange,
                label = { Text(stringResource(R.string.form_purpose)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TestIds.FORM_PURPOSE),
            )
            FieldError(
                resId = clientErrors[FormField.PURPOSE],
                server = state.serverErrors[SERVER_PURPOSE],
                tag = TestIds.FORM_ERROR_PURPOSE,
            )

            OutlinedTextField(
                value = state.date,
                onValueChange = viewModel::onDateChange,
                label = { Text(stringResource(R.string.form_date)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TestIds.FORM_DATE),
            )
            FieldError(
                resId = clientErrors[FormField.DATE],
                server = state.serverErrors["date"],
                tag = TestIds.FORM_ERROR_DATE,
            )

            OutlinedTextField(
                value = state.timeFrom,
                onValueChange = viewModel::onTimeFromChange,
                label = { Text(stringResource(R.string.form_time_from)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TestIds.FORM_TIME_FROM),
            )
            FieldError(
                resId = clientErrors[FormField.VALID_FROM],
                server = state.serverErrors[SERVER_VALID_FROM],
                tag = TestIds.FORM_ERROR_VALID_FROM,
            )

            OutlinedTextField(
                value = state.timeTo,
                onValueChange = viewModel::onTimeToChange,
                label = { Text(stringResource(R.string.form_time_to)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TestIds.FORM_TIME_TO),
            )
            FieldError(
                resId = clientErrors[FormField.VALID_TO],
                server = state.serverErrors[SERVER_VALID_TO],
                tag = TestIds.FORM_ERROR_VALID_TO,
            )

            state.commonError?.let { errorRes ->
                Text(
                    text = stringResource(errorRes),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag(TestIds.FORM_ERROR_COMMON),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.submitting) {
                CircularProgressIndicator(
                    modifier = Modifier.testTag(TestIds.FORM_LOADING),
                )
            }
            Button(
                onClick = { viewModel.submit(onCreated, onSessionExpired) },
                enabled = !state.submitting,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TestIds.FORM_SUBMIT),
            ) {
                Text(stringResource(R.string.form_submit))
            }
        }
    }
}

@Composable
private fun FieldError(
    resId: Int?,
    server: String?,
    tag: String,
) {
    val text = server ?: resId?.let { stringResource(it) }
    if (text != null) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.testTag(tag),
        )
    }
}
