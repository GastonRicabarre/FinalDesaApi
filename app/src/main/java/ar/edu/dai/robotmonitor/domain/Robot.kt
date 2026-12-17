package ar.edu.dai.robotmonitor.domain

data class Robot(
    val id: String,
    val name: String,
    val sector: String,
    val battery: Int,
    val status: String,
    val updatedAt: Long
)

data class FleetSnapshot(
    val robots: List<Robot>,
    val lastSuccessAt: Long?
) {
    val hasStoredData: Boolean get() = lastSuccessAt != null || robots.isNotEmpty()
}

sealed interface OperationOutcome {
    data class Accepted(val detail: String) : OperationOutcome
    data class Rejected(val detail: String) : OperationOutcome
    data class Unknown(val reason: String) : OperationOutcome
}

sealed interface RefreshResult {
    data class Success(val count: Int) : RefreshResult
    data class Failure(val message: String) : RefreshResult
}

data class OperatorInfo(val origin: String, val name: String, val username: String)

sealed interface OperatorResult {
    data class Success(val info: OperatorInfo) : OperatorResult
    data class Failure(val message: String) : OperatorResult
}
