package dev.koshkavach.core

import dev.koshkavach.core.ingest.UsageParser
import dev.koshkavach.core.model.ProjectId
import kotlin.test.*

class ProjectIdTest {
    // traces: DERIVED-AWS-001
    @Test
    fun acceptedUnicodeIdentifiersFitTheByteBudget() {
        assertEquals(4096, ProjectId("p".repeat(4096)).value.length)
        assertEquals(2048, ProjectId("α".repeat(2048)).value.length)
        ProjectId("\uD83D\uDE80".repeat(1024))
        for (raw in listOf("p".repeat(4097), "α".repeat(2049), "\uD83D\uDE80".repeat(1025), "\uD800", "\uDC00", " ")) {
            assertFalse(ProjectId.isValid(raw))
            assertFailsWith<IllegalArgumentException> { ProjectId(raw) }
        }
    }

    // traces: DERIVED-AWS-001
    @Test
    fun oversizedImportIdentifiersAreSkippedInsteadOfAbortingTheImport() {
        val project = "p".repeat(4097)
        assertNull(UsageParser.parseCsvLine("2026-12-01,$project,s3,1"))
        assertNull(UsageParser.parseJsonLine("""{"ts":"2026-12-01","project":"$project","service":"s3","cost_usd":1}"""))
        assertNotNull(UsageParser.parseCsvLine("2026-12-01,${"α".repeat(2048)},s3,1"))
    }
}
