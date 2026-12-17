package ar.edu.dai.robotmonitor.data

import android.database.SQLException
import ar.edu.dai.robotmonitor.domain.FleetSnapshot
import ar.edu.dai.robotmonitor.domain.OperationOutcome
import ar.edu.dai.robotmonitor.domain.OperatorInfo
import ar.edu.dai.robotmonitor.domain.OperatorResult
import ar.edu.dai.robotmonitor.domain.RefreshResult
import ar.edu.dai.robotmonitor.domain.Robot
import ar.edu.dai.robotmonitor.local.RobotDao
import ar.edu.dai.robotmonitor.local.RobotEntity
import ar.edu.dai.robotmonitor.local.SyncInfoEntity
import ar.edu.dai.robotmonitor.mock.OperatorSource
import ar.edu.dai.robotmonitor.remote.ApiClient
import ar.edu.dai.robotmonitor.remote.RobotDto
import com.google.gson.JsonParseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException

class RobotRepository(
    private val dao: RobotDao,
    private val client: ApiClient,
    private val clock: () -> Long = System::currentTimeMillis
) {
    fun observarFlota(): Flow<FleetSnapshot> =
        combine(dao.observarTodos(), dao.observarSync()) { entities, sync ->
            FleetSnapshot(entities.map { it.toDomain() }, sync?.lastSuccessAt)
        }

    // si falla no se toca la base, así quedan los últimos datos buenos
    suspend fun actualizarFlota(): RefreshResult = try {
        val dtos = client.api.obtenerRobots()
        val entities = validarFlota(dtos)
        dao.reemplazarFlota(entities, SyncInfoEntity(lastSuccessAt = clock(), robotCount = entities.size))
        RefreshResult.Success(entities.size)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        RefreshResult.Failure(describir(e))
    }

    suspend fun solicitarOperacion(id: String): OperationOutcome = try {
        val reply = client.api.solicitarOperacion(id)
        val detail = (reply.detail as String?).orEmpty()
        if (reply.accepted) OperationOutcome.Accepted(detail) else OperationOutcome.Rejected(detail)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // timeout o error de red: no sabemos si llegó
        OperationOutcome.Unknown(describir(e))
    }

    suspend fun consultarOperador(): OperatorResult = try {
        val publico = client.operatorSource() == OperatorSource.PUBLIC
        val origen = if (publico) "HTTPS público" else "Mock local"
        val api = if (publico) client.publicOperator else client.mockOperator
        val ficha = api.consultarOperador()
        OperatorResult.Success(
            OperatorInfo(origen, (ficha.name as String?).orEmpty(), (ficha.username as String?).orEmpty())
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        OperatorResult.Failure("No se pudo consultar el operador: ${describir(e)}")
    }

    private fun validarFlota(dtos: List<RobotDto>): List<RobotEntity> {
        val entities = dtos.mapIndexed { index, dto ->
            try {
                val id = requireNotNull(dto.id as String?) { "id nulo" }
                require(id.isNotBlank()) { "id vacío" }
                val name = requireNotNull(dto.name as String?) { "name nulo" }
                val sector = requireNotNull(dto.sector as String?) { "sector nulo" }
                val status = requireNotNull(dto.status as String?) { "status nulo" }
                require(dto.battery in 0..100) { "batería fuera de rango" }
                require(dto.updatedAt > 0) { "updatedAt inválido" }
                RobotEntity(id, name, sector, dto.battery, status, dto.updatedAt)
            } catch (e: Exception) {
                throw InvalidFleetException("robot #$index: ${e.message}")
            }
        }
        if (entities.map { it.id }.toSet().size != entities.size) throw InvalidFleetException("IDs duplicados")
        return entities
    }

    private fun describir(e: Throwable): String = when (e) {
        is HttpException -> "Error HTTP ${e.code()}"
        is SocketTimeoutException -> "Tiempo de espera agotado"
        is InvalidFleetException -> "Respuesta inválida (${e.message})"
        is JsonParseException -> "Respuesta con formato inválido"
        is SQLException -> "Error al guardar los datos locales"
        is IOException -> "Error de comunicación: ${e.message ?: e.javaClass.simpleName}"
        else -> "Error inesperado: ${e.message ?: e.javaClass.simpleName}"
    }

    private class InvalidFleetException(message: String) : Exception(message)
}

private fun RobotEntity.toDomain() = Robot(id, name, sector, battery, status, updatedAt)
