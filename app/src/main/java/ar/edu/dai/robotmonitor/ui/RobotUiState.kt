package ar.edu.dai.robotmonitor.ui

import ar.edu.dai.robotmonitor.domain.OperatorInfo
import ar.edu.dai.robotmonitor.domain.Robot

sealed interface FleetStatus {
    data object InitialLoading : FleetStatus
    data object Content : FleetStatus
    data object EmptyConfirmed : FleetStatus
    data class ErrorWithoutData(val message: String) : FleetStatus
    data class ErrorWithStoredData(val message: String) : FleetStatus
}

sealed interface OperationState {
    val at: Long
    data class InProgress(override val at: Long) : OperationState
    data class Accepted(val detail: String, override val at: Long) : OperationState
    data class Rejected(val detail: String, override val at: Long) : OperationState
    data class Unknown(val reason: String, override val at: Long) : OperationState
}

sealed interface OperatorUiState {
    data object Idle : OperatorUiState
    data object Loading : OperatorUiState
    data class Loaded(val info: OperatorInfo) : OperatorUiState
    data class Error(val message: String) : OperatorUiState
}

data class RobotItemUi(
    val robot: Robot,
    val critical: Boolean,
    val ageSeconds: Long,
    val blockReasons: List<String>,
    val operation: OperationState?
) {
    val canRequest: Boolean get() = blockReasons.isEmpty()
}

data class RobotUiState(
    val fleetStatus: FleetStatus = FleetStatus.InitialLoading,
    val isRefreshing: Boolean = false,
    val lastSuccessAt: Long? = null,
    val totalRobots: Int = 0,
    val criticalCount: Int = 0,
    val visibleRobots: List<RobotItemUi> = emptyList(),
    val criticalOnly: Boolean = false,
    val notice: String? = null,
    val operator: OperatorUiState = OperatorUiState.Idle
)
