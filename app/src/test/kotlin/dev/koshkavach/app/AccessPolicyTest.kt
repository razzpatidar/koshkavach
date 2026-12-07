package dev.koshkavach.app

import java.util.Optional
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class AccessPolicyTest {
    private val admin = "test-admin-0000000000000000000000000000"
    private val viewer = "test-viewer-000000000000000000000000000"
    private fun policy(demo: Boolean = false) = AccessPolicy(Optional.of(admin), Optional.of(viewer), demo, "127.0.0.1")

    // traces: SEC-AUTH-001
    @Test
    fun productionPolicyRejectsMissingMockAndForgedRoles() {
        val policy = policy()
        assertNull(policy.authenticate(null, null))
        assertNull(policy.authenticate(null, "ADMIN"))
        assertNull(policy.authenticate("Bearer mock-admin", "ADMIN"))
        assertNull(policy.authenticate("Basic $admin", "ADMIN"))
        assertNull(policy.authenticate("Bearer ${admin}wrong", "ADMIN"))
        assertEquals(AccessRole.ADMIN, policy.authenticate("Bearer $admin", "VIEWER"))
        assertEquals(AccessRole.VIEWER, policy.authenticate("bearer $viewer", "ADMIN"))
        val empty = AccessPolicy(Optional.empty(), Optional.empty(), false, "127.0.0.1")
        assertNull(empty.authenticate("Bearer $admin", "ADMIN"))
    }

    // traces: SEC-AUTH-001
    @Test
    fun mockAuthenticationRequiresExplicitLoopbackOptIn() {
        assertEquals(AccessRole.ADMIN, policy(true).authenticate("Bearer mock-admin", null))
        assertEquals(AccessRole.VIEWER, policy(true).authenticate(null, "VIEWER"))
        assertNull(policy(true).authenticate(null, null))
        assertNull(policy(true).authenticate("Bearer invalid", "ADMIN"))
        assertFailsWith<IllegalArgumentException> {
            AccessPolicy(Optional.empty(), Optional.empty(), true, "0.0.0.0")
        }
    }

    // traces: SEC-AUTH-001
    @Test
    fun ambiguousWeakAndRetiredCredentialsAreRejected() {
        assertFailsWith<IllegalArgumentException> { AccessPolicy(Optional.of(admin), Optional.of(admin), false, "localhost") }
        assertFailsWith<IllegalArgumentException> { AccessPolicy(Optional.of("short"), Optional.empty(), false, "localhost") }
        assertFailsWith<IllegalArgumentException> { AccessPolicy(Optional.of(" ".repeat(32)), Optional.empty(), false, "localhost") }
        val rotated = AccessPolicy(Optional.of(admin.reversed()), Optional.of(viewer), false, "localhost")
        assertNull(rotated.authenticate("Bearer $admin", null))
        assertEquals(AccessRole.ADMIN, rotated.authenticate("Bearer ${admin.reversed()}", null))
    }
}
