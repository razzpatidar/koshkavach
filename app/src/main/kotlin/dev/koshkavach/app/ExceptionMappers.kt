package dev.koshkavach.app

import jakarta.inject.Singleton
import jakarta.ws.rs.WebApplicationException
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import kotlinx.serialization.SerializationException
import org.jboss.logging.Logger
import org.jboss.resteasy.reactive.server.ServerExceptionMapper
import java.time.format.DateTimeParseException

class ConflictException(message: String) : RuntimeException(message)

@Singleton
class ExceptionMappers {
    private val log = Logger.getLogger(ExceptionMappers::class.java)

    @ServerExceptionMapper
    fun mapConflict(cause: ConflictException): Response =
        error(Response.Status.CONFLICT.statusCode, cause.message ?: "conflict")

    @ServerExceptionMapper
    fun mapDateTime(cause: DateTimeParseException): Response =
        error(Response.Status.BAD_REQUEST.statusCode, "bad date: ${cause.parsedString}")

    @ServerExceptionMapper
    fun mapIllegalArgument(cause: IllegalArgumentException): Response =
        error(Response.Status.BAD_REQUEST.statusCode, cause.message ?: "bad request")

    @ServerExceptionMapper
    fun mapSerialization(cause: SerializationException): Response =
        error(Response.Status.BAD_REQUEST.statusCode, "invalid JSON payload")

    @ServerExceptionMapper
    fun mapWeb(cause: WebApplicationException): Response {
        val code = cause.response?.status ?: Response.Status.BAD_REQUEST.statusCode
        val fallback = Response.Status.fromStatusCode(code)?.reasonPhrase ?: "bad request"
        return error(code, cause.message ?: fallback)
    }

    @ServerExceptionMapper
    fun mapUnexpected(cause: Throwable): Response {
        if (cause.cause is SerializationException) {
            return error(Response.Status.BAD_REQUEST.statusCode, "invalid JSON payload")
        }
        log.error("unhandled error", cause)
        return error(Response.Status.INTERNAL_SERVER_ERROR.statusCode, "internal error")
    }

    private fun error(statusCode: Int, message: String): Response =
        Response.status(statusCode)
            .type(MediaType.APPLICATION_JSON)
            .entity(ErrorDto(message))
            .build()
}
