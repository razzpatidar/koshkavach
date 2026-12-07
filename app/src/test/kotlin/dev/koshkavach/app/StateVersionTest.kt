package dev.koshkavach.app

import java.util.Optional
import kotlin.test.Test
import kotlin.test.assertEquals

class StateVersionTest {
    // traces: REQ-UI-001
    @Test
    fun mutationDuringFlagReadCannotAttachNewVersionToOldFlags() {
        val store = object : CostWatchStore() {
            override var simulateFailure: Boolean
                get() {
                    // Force a concurrent mutation at the exact old-flags/new-version boundary.
                    bumpVersion()
                    return false
                }
                set(value) { super.simulateFailure = value }
        }
        val checks = CheckService(store, 15)
        val ingest = IngestService(store, checks)
        try {
            val resource = CostWatchResource(store, checks, ingest, Optional.empty())
            val response = resource.state(null, null)
            val state = response.entity as StateDto
            assertEquals(0L, state.mutationVersion)
            assertEquals(1L, store.mutationVersion)
            assertEquals("0", response.getHeaderString("ETag").trim('"').split('-')[3])
        } finally {
            ingest.shutdown()
        }
    }
}
