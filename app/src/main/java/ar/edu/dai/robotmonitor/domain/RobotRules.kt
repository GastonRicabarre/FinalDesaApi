package ar.edu.dai.robotmonitor.domain

object RobotRules {
    const val STATUS_IDLE = "IDLE"
    const val STATUS_ERROR = "ERROR"
    const val MIN_BATTERY = 20
    const val MAX_TELEMETRY_AGE_MS = 30_000L
    private const val FUTURE_TOLERANCE_MS = 5_000L

    // crítico: ERROR o batería < 20
    fun isCritical(robot: Robot): Boolean =
        robot.status == STATUS_ERROR || robot.battery < MIN_BATTERY

    fun telemetryAgeMs(robot: Robot, now: Long): Long = now - robot.updatedAt

    // devuelve vacío si se puede pedir la operación
    fun blockReasons(robot: Robot, now: Long, requestInProgress: Boolean): List<String> {
        val reasons = mutableListOf<String>()
        if (robot.status != STATUS_IDLE) reasons += "Estado ${robot.status} (se requiere IDLE)"
        if (robot.battery < MIN_BATTERY) reasons += "Batería ${robot.battery}% (mínimo $MIN_BATTERY%)"
        val age = telemetryAgeMs(robot, now)
        if (age > MAX_TELEMETRY_AGE_MS) {
            reasons += "Telemetría de ${age / 1000}s (máximo ${MAX_TELEMETRY_AGE_MS / 1000}s)"
        } else if (age < -FUTURE_TOLERANCE_MS) {
            reasons += "Marca de tiempo de telemetría inválida"
        }
        if (requestInProgress) reasons += "Ya hay una solicitud en curso para este robot"
        return reasons
    }

    fun matchesSearch(robot: Robot, query: String): Boolean {
        val q = query.trim()
        return q.isEmpty() || robot.name.contains(q, ignoreCase = true) || robot.id.contains(q, ignoreCase = true)
    }
}
