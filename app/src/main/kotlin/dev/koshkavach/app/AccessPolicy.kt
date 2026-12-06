package dev.koshkavach.app

import jakarta.inject.Singleton
import org.eclipse.microprofile.config.inject.ConfigProperty
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Optional

enum class AccessRole { ADMIN, VIEWER }

/** Server-owned capability credentials. Mock identities require explicit loopback-only opt-in. */
@Singleton
class AccessPolicy(
    @ConfigProperty(name = "kavach.admin-token") adminToken: Optional<String>,
    @ConfigProperty(name = "kavach.viewer-token") viewerToken: Optional<String>,
    @ConfigProperty(name = "kavach.demo-auth", defaultValue = "false") private val demoAuth: Boolean,
    @ConfigProperty(name = "quarkus.http.host") host: String
) {
    private val admin = validate(adminToken)
    private val viewer = validate(viewerToken)

    init {
        require(admin == null || viewer == null || !MessageDigest.isEqual(admin, viewer)) {
            "Admin and Viewer credentials must be distinct"
        }
        require(!demoAuth || host in setOf("127.0.0.1", "localhost", "::1")) {
            "Demo authentication requires a loopback bind address"
        }
    }

    fun authenticate(authorization: String?, roleHeader: String?): AccessRole? {
        val header = authorization?.trim()
        if (header != null) {
            if (!header.startsWith("Bearer ", ignoreCase = true)) return null
            val token = header.substring(7).trim()
            val bytes = token.toByteArray(StandardCharsets.UTF_8)
            val isAdmin = admin?.let { MessageDigest.isEqual(it, bytes) } ?: false
            val isViewer = viewer?.let { MessageDigest.isEqual(it, bytes) } ?: false
            if (isAdmin) return AccessRole.ADMIN
            if (isViewer) return AccessRole.VIEWER
            if (demoAuth) return when (token) {
                "mock-admin" -> AccessRole.ADMIN
                "mock-viewer" -> AccessRole.VIEWER
                else -> null
            }
            return null
        }
        return if (demoAuth) when (roleHeader?.trim()?.uppercase()) {
            "ADMIN" -> AccessRole.ADMIN
            "VIEWER" -> AccessRole.VIEWER
            else -> null
        } else null
    }

    private fun validate(value: Optional<String>): ByteArray? {
        if (value.isEmpty) return null
        val token = value.get()
        require(token.length >= 32 && token.none(Char::isWhitespace)) {
            "Configured API tokens must have at least 32 characters and contain no whitespace"
        }
        return token.toByteArray(StandardCharsets.UTF_8)
    }
}
