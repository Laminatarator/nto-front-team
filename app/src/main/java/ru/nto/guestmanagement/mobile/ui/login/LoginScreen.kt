package ru.nto.guestmanagement.mobile.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.data.SessionStorage
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel

private val CODE_PATTERN = Regex("[A-Za-z0-9]{4}")

class LoginViewModel(
    private val api: RequestsApi,
    private val session: SessionStorage,
) : ViewModel() {

    var code by mutableStateOf("")
        private set

    var isLoading by mutableStateOf(false)
        private set

    var errorRes by mutableStateOf<Int?>(null)
        private set

    val isCodeValid: Boolean
        get() = code.matches(CODE_PATTERN)

    val canSubmit: Boolean
        get() = isCodeValid && !isLoading

    fun onCodeChange(newValue: String) {
        code = newValue
        errorRes = null
    }

    fun submit(onSuccess: () -> Unit) {
        if (!canSubmit) return

        errorRes = null
        isLoading = true

        val submittedCode = code

        viewModelScope.launch {
            when (val result = api.auth(submittedCode)) {
                is ApiResult.Success -> {
                    session.save(submittedCode)
                    onSuccess()
                }

                ApiResult.Unauthorized ->
                    errorRes = R.string.login_error_unknown_code

                ApiResult.Network ->
                    errorRes = R.string.login_error_network

                else ->
                    errorRes = R.string.login_error_other
            }

            isLoading = false
        }
    }
}

@Composable
fun LoginScreen(
    container: AppContainer,
    sessionExpired: Boolean,
    onLoggedIn: () -> Unit,
) {
    val viewModel: LoginViewModel = containerViewModel {
        LoginViewModel(
            api = RequestsApi(container.httpClient),
            session = container.session,
        )
    }

    LaunchedEffect(sessionExpired) {
        if (!sessionExpired && container.session.current() != null) {
            onLoggedIn()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (sessionExpired) {
            Text(
                text = stringResource(R.string.login_session_expired),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag(TestIds.AUTH_SESSION_EXPIRED),
            )
            Spacer(Modifier.height(16.dp))
        }

        OutlinedTextField(
            value = viewModel.code,
            onValueChange = viewModel::onCodeChange,
            label = { Text(stringResource(R.string.login_code_label)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(TestIds.AUTH_CODE),
        )

        Spacer(Modifier.height(16.dp))

        if (viewModel.isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.testTag(TestIds.AUTH_LOADING),
            )
            Spacer(Modifier.height(16.dp))
        }

        Button(
            onClick = { viewModel.submit(onLoggedIn) },
            enabled = viewModel.canSubmit,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(TestIds.AUTH_SUBMIT),
        ) {
            Text(stringResource(R.string.login_submit))
        }

        viewModel.errorRes?.let { errorRes ->
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(errorRes),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag(TestIds.AUTH_ERROR),
            )
        }
    }
}
