package dev.koshkavach.app

import jakarta.ws.rs.GET
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType

/** Public health probe; every operation in CostWatchResource is authentication-bound. */
@Path("/api/health")
@Produces(MediaType.APPLICATION_JSON)
class HealthResource {
    @GET
    fun health(): Ack = Ack(true, "up")
}
