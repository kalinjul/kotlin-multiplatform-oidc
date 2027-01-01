package org.publicvalue.multiplatform.oauth.compose.circuit

import com.slack.circuit.runtime.CircuitUiState
import com.slack.circuit.runtime.presenter.Presenter
import kotlinx.coroutines.flow.MutableStateFlow

interface ErrorPresenter<UiState : CircuitUiState>: Presenter<UiState> {
    var errorMessage: MutableStateFlow<String?>

    fun resetErrorMessage() {
        this.errorMessage.value = null
    }

    fun setErrorMessage(value: String) {
        this.errorMessage.value = value
    }
}

suspend fun <T : ErrorPresenter<UiState>, UiState : CircuitUiState> T.catchErrorMessage(block: suspend T.() -> Unit) {
    try {
        block()
    } catch (t: Throwable) {
        t.printStackTrace()
        errorMessage.value = t.message
    }
}
