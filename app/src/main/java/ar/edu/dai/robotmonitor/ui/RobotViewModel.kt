package ar.edu.dai.robotmonitor.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ar.edu.dai.robotmonitor.RobotApp
import ar.edu.dai.robotmonitor.data.RobotRepository
import ar.edu.dai.robotmonitor.domain.FleetSnapshot
import ar.edu.dai.robotmonitor.domain.OperationOutcome
import ar.edu.dai.robotmonitor.domain.OperatorResult
import ar.edu.dai.robotmonitor.domain.RefreshResult
import ar.edu.dai.robotmonitor.domain.RobotRules
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class RefreshState(val isRefreshing: Boolean = false, val lastError: String? = null)
internal data class Filters(val criticalOnly: Boolean, val search: String)
internal data class Feedback(
    val operations: Map<String, OperationState>,
    val notice: String?,
    val operator: OperatorUiState
)

class RobotViewModel(
    private val repository: RobotRepository,
    private val savedState: SavedStateHandle,
    private val clock: () -> Long = System::currentTimeMillis
) : ViewModel() {
    private val fleet: StateFlow<FleetSnapshot?> =
        repository.observarFlota().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val refresh = MutableStateFlow(RefreshState())
    private val operations = MutableStateFlow<Map<String, OperationState>>(emptyMap())
    private val notice = MutableStateFlow<String?>(null)
    private val operator = MutableStateFlow<OperatorUiState>(OperatorUiState.Idle)

    private val criticalOnly: StateFlow<Boolean> = savedState.getStateFlow(KEY_CRITICAL_ONLY, false)

    var search by mutableStateOf(savedState.get<String>(KEY_SEARCH) ?: "")
        private set

    // cada 1s para que la antigüedad se actualice sola
    private val ticker = flow {
        while (true) {
            emit(clock())
            delay(1_000)
        }
    }

    private val filters = combine(criticalOnly, snapshotFlow { search }) { c, s -> Filters(c, s) }
    private val feedback = combine(operations, notice, operator) { o, n, op -> Feedback(o, n, op) }

    val uiState: StateFlow<RobotUiState> =
        combine(fleet, refresh, filters, feedback, ticker) { snapshot, refreshState, f, fb, now ->
            buildState(snapshot, refreshState, f, fb, now)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RobotUiState())

    init {
        // carga inicial (una sola vez por ViewModel)
        actualizar()
    }

    fun actualizar() {
        if (refresh.value.isRefreshing) return
        refresh.update { it.copy(isRefreshing = true) }
        viewModelScope.launch {
            val result = repository.actualizarFlota()
            refresh.value = when (result) {
                is RefreshResult.Success -> RefreshState(isRefreshing = false, lastError = null)
                is RefreshResult.Failure -> RefreshState(isRefreshing = false, lastError = result.message)
            }
        }
    }

    fun setCriticalOnly(value: Boolean) {
        savedState[KEY_CRITICAL_ONLY] = value
    }

    fun onSearchChange(value: String) {
        search = value
        savedState[KEY_SEARCH] = value
    }

    fun dismissNotice() {
        notice.value = null
    }

    // se vuelve a validar acá además de en el botón
    fun solicitarOperacion(robotId: String) {
        val now = clock()
        val robot = fleet.value?.robots?.firstOrNull { it.id == robotId }
        val inProgress = operations.value[robotId] is OperationState.InProgress
        val reasons = if (robot == null) listOf("El robot no está en la flota almacenada")
        else RobotRules.blockReasons(robot, now, inProgress)
        if (reasons.isNotEmpty()) {
            notice.value = "No se envió la solicitud para $robotId: ${reasons.joinToString("; ")}"
            return
        }
        notice.value = null
        operations.update { it + (robotId to OperationState.InProgress(now)) }
        viewModelScope.launch {
            val outcome = repository.solicitarOperacion(robotId)
            val at = clock()
            val state = when (outcome) {
                is OperationOutcome.Accepted -> OperationState.Accepted(outcome.detail, at)
                is OperationOutcome.Rejected -> OperationState.Rejected(outcome.detail, at)
                is OperationOutcome.Unknown -> OperationState.Unknown(outcome.reason, at)
            }
            operations.update { it + (robotId to state) }
        }
    }

    fun consultarOperador() {
        if (operator.value is OperatorUiState.Loading) return
        operator.value = OperatorUiState.Loading
        viewModelScope.launch {
            operator.value = when (val r = repository.consultarOperador()) {
                is OperatorResult.Success -> OperatorUiState.Loaded(r.info)
                is OperatorResult.Failure -> OperatorUiState.Error(r.message)
            }
        }
    }

    private fun buildState(
        snapshot: FleetSnapshot?,
        refreshState: RefreshState,
        f: Filters,
        fb: Feedback,
        now: Long
    ): RobotUiState {
        val robots = snapshot?.robots.orEmpty()
        val hasData = snapshot?.hasStoredData == true
        val error = refreshState.lastError
        val status = when {
            error != null && !refreshState.isRefreshing ->
                if (hasData) FleetStatus.ErrorWithStoredData(error) else FleetStatus.ErrorWithoutData(error)
            !hasData -> FleetStatus.InitialLoading
            robots.isEmpty() -> FleetStatus.EmptyConfirmed
            else -> FleetStatus.Content
        }
        val visible = robots
            .filter { RobotRules.matchesSearch(it, f.search) }
            .filter { !f.criticalOnly || RobotRules.isCritical(it) }
            .map { robot ->
                val op = fb.operations[robot.id]
                RobotItemUi(
                    robot = robot,
                    critical = RobotRules.isCritical(robot),
                    ageSeconds = (RobotRules.telemetryAgeMs(robot, now) / 1000).coerceAtLeast(0),
                    blockReasons = RobotRules.blockReasons(robot, now, op is OperationState.InProgress),
                    operation = op
                )
            }
        return RobotUiState(
            fleetStatus = status,
            isRefreshing = refreshState.isRefreshing,
            lastSuccessAt = snapshot?.lastSuccessAt,
            totalRobots = robots.size,
            criticalCount = robots.count(RobotRules::isCritical),
            visibleRobots = visible,
            criticalOnly = f.criticalOnly,
            notice = fb.notice,
            operator = fb.operator
        )
    }

    companion object {
        private const val KEY_CRITICAL_ONLY = "critical_only"
        private const val KEY_SEARCH = "search"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as RobotApp
                RobotViewModel(app.repository, createSavedStateHandle())
            }
        }
    }
}
