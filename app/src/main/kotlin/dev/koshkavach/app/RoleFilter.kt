package dev.koshkavach.app

import jakarta.inject.Singleton
import jakarta.ws.rs.container.ContainerRequestContext
import jakarta.ws.rs.container.ContainerRequestFilter
import jakarta.ws.rs.core.HttpHeaders
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import jakarta.ws.rs.ext.Provider
import kotlinx.serialization.json.Json

enum class MockRole {
    ADMIN,
    VIEWER
}

@Provider
@Singleton
class RoleFilter(
    private val store: CostWatchStore,
    private val json: Json
) : ContainerRequestFilter {

    override fun filter(requestContext: ContainerRequestContext) {
        val path = requestContext.uriInfo.path.trimStart('/')
        if (!path.startsWith("api/")) return

        val role = parseRole(
            requestContext.getHeaderString(ROLE_HEADER),
            requestContext.getHeaderString(HttpHeaders.AUTHORIZATION)
        )
        if (role == null) {
            abort(requestContext, "Unknown role; expected Admin or Viewer")
            return
        }

        val method = requestContext.method
        if (role == MockRole.VIEWER && method != "GET" && method != "HEAD" && method != "OPTIONS") {
            store.audit.record("ACCESS_DENIED", "viewer", "$method /$path")
            store.bumpVersion()
            abort(requestContext, "Viewer role is read-only; Admin role required")
        }
    }

    private fun abort(ctx: ContainerRequestContext, message: String) {
        ctx.abortWith(
            Response.status(Response.Status.FORBIDDEN)
                .type(MediaType.APPLICATION_JSON)
                .entity(json.encodeToString(ErrorDto.serializer(), ErrorDto(message)))
                .build()
        )
    }

    companion object {
        const val ROLE_HEADER = "X-Kavach-Role"

        fun actorName(headers: HttpHeaders): String =
            (parseRole(
                headers.getHeaderString(ROLE_HEADER),
                headers.getHeaderString(HttpHeaders.AUTHORIZATION)
            ) ?: MockRole.ADMIN).name.lowercase()

        internal fun parseRole(roleHeader: String?, authHeader: String?): MockRole? {
            val header = roleHeader?.trim()
            if (!header.isNullOrEmpty()) {
                return when (header.uppercase()) {
                    "ADMIN" -> MockRole.ADMIN
                    "VIEWER" -> MockRole.VIEWER
                    else -> null
                }
            }
            val auth = authHeader?.trim()
            if (!auth.isNullOrEmpty() && auth.startsWith("Bearer ", ignoreCase = true)) {
                return when (auth.substring(7).trim().lowercase()) {
                    "mock-admin", "admin" -> MockRole.ADMIN
                    "mock-viewer", "viewer" -> MockRole.VIEWER
                    else -> null
                }
            }
            return MockRole.ADMIN
        }
    }
}
