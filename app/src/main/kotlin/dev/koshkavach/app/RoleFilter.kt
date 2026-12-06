package dev.koshkavach.app

import jakarta.inject.Singleton
import jakarta.ws.rs.NameBinding
import jakarta.ws.rs.container.ContainerRequestContext
import jakarta.ws.rs.container.ContainerRequestFilter
import jakarta.ws.rs.core.HttpHeaders
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import jakarta.ws.rs.core.SecurityContext
import jakarta.ws.rs.ext.Provider
import kotlinx.serialization.json.Json
import java.security.Principal

@NameBinding
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class ApiAuthenticated

@Provider
@Singleton
@ApiAuthenticated
class RoleFilter(
    private val store: CostWatchStore,
    private val json: Json,
    private val policy: AccessPolicy
) : ContainerRequestFilter {
    override fun filter(requestContext: ContainerRequestContext) {
        val path = requestContext.uriInfo.path.trimStart('/')
        val role = policy.authenticate(requestContext.getHeaderString(HttpHeaders.AUTHORIZATION),
            requestContext.getHeaderString(ROLE_HEADER))
        if (role == null) {
            abort(requestContext, Response.Status.UNAUTHORIZED, "A valid access token is required")
            return
        }
        val original = requestContext.securityContext
        requestContext.securityContext = object : SecurityContext {
            override fun getUserPrincipal(): Principal = Principal { role.name.lowercase() }
            override fun isUserInRole(name: String): Boolean = role.name.equals(name, ignoreCase = true)
            override fun isSecure(): Boolean = original?.isSecure ?: false
            override fun getAuthenticationScheme(): String = "Bearer"
        }
        val method = requestContext.method
        if (role == AccessRole.VIEWER && method !in setOf("GET", "HEAD", "OPTIONS")) {
            store.audit.record("ACCESS_DENIED", "viewer", "$method /$path")
            store.bumpVersion()
            abort(requestContext, Response.Status.FORBIDDEN, "Viewer role is read-only; Admin role required")
        }
    }

    private fun abort(ctx: ContainerRequestContext, status: Response.Status, message: String) {
        val response = Response.status(status).type(MediaType.APPLICATION_JSON)
            .header(HttpHeaders.CACHE_CONTROL, "no-store")
            .entity(json.encodeToString(ErrorDto.serializer(), ErrorDto(message)))
        if (status == Response.Status.UNAUTHORIZED) response.header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
        ctx.abortWith(response.build())
    }

    companion object {
        const val ROLE_HEADER = "X-Kavach-Role"
        fun actorName(context: SecurityContext): String = context.userPrincipal?.name ?: "anonymous"
    }
}
