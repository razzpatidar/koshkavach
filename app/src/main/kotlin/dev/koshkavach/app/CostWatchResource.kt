package dev.koshkavach.app

import dev.koshkavach.core.demo.DemoStory
import dev.koshkavach.core.engine.Verdict
import dev.koshkavach.core.model.Budget
import dev.koshkavach.core.model.ProjectId
import dev.koshkavach.core.model.Thresholds
import dev.koshkavach.core.model.Usd
import io.smallrye.common.annotation.Blocking
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.DELETE
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.PUT
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.Context
import jakarta.ws.rs.core.HttpHeaders
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import jakarta.ws.rs.core.SecurityContext
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path as NioPath
import java.time.YearMonth
import java.util.Optional
import org.eclipse.microprofile.config.inject.ConfigProperty

@Path("/api")
@ApiAuthenticated
@Produces(MediaType.APPLICATION_JSON)
class CostWatchResource(
    private val store: CostWatchStore,
    private val checkService: CheckService,
    private val ingestService: IngestService,
    @ConfigProperty(name = "kavach.data-dir")
    private val configuredDataDir: Optional<String>
) {

    @GET
    @Path("/session")
    fun session(@Context security: SecurityContext): Response = Response.ok(
        SessionDto(RoleFilter.actorName(security).uppercase())
    ).header(HttpHeaders.CACHE_CONTROL, "no-store").build()

    @GET
    @Path("/state")
    fun state(
        @QueryParam("month") monthParam: String?,
        @HeaderParam(HttpHeaders.IF_NONE_MATCH) ifNoneMatch: String?
    ): Response {
        val cleanMonth = monthParam?.takeIf { it.isNotBlank() }
        val requestedMonth = cleanMonth?.let { YearMonth.parse(it) }
        val evaluation = checkService.snapshot()
        val mutationVersion = store.mutationVersion
        val tag = "\"${store.ledger.version}-${evaluation.version}-${ingestService.version}-${mutationVersion}-${cleanMonth ?: "latest"}\""
        if (ifNoneMatch == tag) {
            return Response.notModified().header(HttpHeaders.ETAG, tag)
                .header(HttpHeaders.CACHE_CONTROL, "no-store").build()
        }
        return Response.ok(buildState(requestedMonth, evaluation, mutationVersion))
            .header(HttpHeaders.ETAG, tag).header(HttpHeaders.CACHE_CONTROL, "no-store").build()
    }

    @GET
    @Path("/ingest/status")
    fun ingestStatus(): Response {
        val evaluation = checkService.snapshot()
        return Response.ok(IngestProgressDto(ingestService.status.toDto(), store.ledger.recordCount,
            evaluation.reportVersion, evaluation.version, store.mutationVersion))
            .header(HttpHeaders.CACHE_CONTROL, "no-store").build()
    }

    @GET
    @Path("/budgets")
    fun listBudgets(): List<BudgetDto> = store.budgets.all().map { it.toDto() }

    @PUT
    @Path("/budgets/{project}")
    @Consumes(MediaType.APPLICATION_JSON)
    fun saveBudget(
        @PathParam("project") project: String,
        body: BudgetBody,
        @Context security: SecurityContext
    ): Ack {
        val name = project.trim()
        val budget = Budget(ProjectId(name), Usd.of(body.limit), Thresholds(body.warnPercent, body.criticalPercent))
        store.budgets.save(budget)
        store.audit.record("BUDGET_SAVED", RoleFilter.actorName(security), "${budget.project}: ${budget.monthlyLimit}")
        checkService.runCheck()
        return Ack(true, "saved ${budget.project}")
    }

    @DELETE
    @Path("/budgets/{project}")
    fun deleteBudget(
        @PathParam("project") project: String,
        @Context security: SecurityContext
    ): Response {
        val name = project.trim()
        val removed = store.budgets.delete(ProjectId(name))
        if (!removed) {
            return Response.status(Response.Status.NOT_FOUND).entity(ErrorDto("no budget for $name")).build()
        }
        store.audit.record("BUDGET_DELETED", RoleFilter.actorName(security), name)
        checkService.runCheck()
        return Response.ok(Ack(true, "removed $name")).build()
    }

    @POST
    @Path("/check")
    fun runCheckNow(@Context security: SecurityContext): Ack {
        val pulsed = store.liveSimulation && store.ledger.recordCount > 0L
        checkService.runCheck(includeLivePulse = pulsed)
        val detail = if (pulsed) "manual evaluation with live usage pulse" else "manual evaluation completed"
        store.audit.record("CHECK_RUN", RoleFilter.actorName(security), detail)
        store.bumpVersion()
        return Ack(true, if (pulsed) "check completed (+live usage)" else "check completed")
    }

    @POST
    @Path("/demo")
    @Consumes(MediaType.APPLICATION_JSON)
    fun loadDemo(request: DemoRequest, @Context security: SecurityContext): Response {
        val month = request.month?.let { YearMonth.parse(it) } ?: YearMonth.now()
        val toDay = minOf(request.toDay, month.lengthOfMonth())
        require(request.recordsPerDay > 0) { "recordsPerDay must be positive" }
        require(request.fromDay in 1..toDay) { "fromDay must be between 1 and $toDay" }
        if (ingestService.status.running) throw ConflictException("an ingest is already running")

        val actor = RoleFilter.actorName(security)
        if (request.live) {
            store.liveSimulation = true
        }
        if (request.reset) {
            store.alerts.clear()
            store.dlq.clear()
            DemoStory.budgets.forEach { store.budgets.save(it) }
            checkService.clear()
        } else {
            DemoStory.budgets.filter { store.budgets.find(it.project) == null }.forEach { store.budgets.save(it) }
        }
        store.audit.record("DEMO_TRIGGERED", actor, "days ${request.fromDay}-$toDay of $month (reset=${request.reset})")

        val started = ingestService.startDemo(
            label = "demo days ${request.fromDay}-$toDay of $month",
            reset = request.reset,
            month = month,
            fromDay = request.fromDay,
            toDay = toDay,
            recordsPerDay = request.recordsPerDay,
            actor = actor
        )
        if (!started) throw ConflictException("an ingest is already running")
        return Response.status(Response.Status.ACCEPTED).entity(Ack(true, "loading demo data")).build()
    }

    @POST
    @Path("/ingest/file")
    @Consumes(MediaType.APPLICATION_JSON)
    fun ingestFile(request: FileIngestRequest, @Context security: SecurityContext): Response {
        val path = resolveSafeFile(request.path)
        val started = ingestService.startFile(
            label = "file ${path.fileName}",
            path = path,
            reset = request.reset,
            actor = RoleFilter.actorName(security)
        )
        if (!started) throw ConflictException("an ingest is already running")
        return Response.status(Response.Status.ACCEPTED).entity(Ack(true, "ingesting ${path.fileName}")).build()
    }

    @POST
    @Path("/ingest/s3")
    @Consumes(MediaType.APPLICATION_JSON)
    fun ingestS3(request: S3IngestRequest, @Context security: SecurityContext): Response {
        if (!ingestService.startS3(request.key, request.reset, RoleFilter.actorName(security))) {
            throw ConflictException("an ingest is already running")
        }
        return Response.status(Response.Status.ACCEPTED).entity(Ack(true, "ingesting S3 object")).build()
    }

    @POST
    @Path("/ingest/upload")
    @Consumes(MediaType.WILDCARD)
    @Blocking
    fun uploadUsage(
        @QueryParam("name") name: String?,
        @QueryParam("reset") reset: Boolean?,
        @Context security: SecurityContext,
        stream: InputStream
    ): Ack {
        val label = "file ${name?.takeIf { it.isNotBlank() } ?: "upload"}"
        val counts = stream.use {
            ingestService.ingestStream(label, reset ?: true, it, RoleFilter.actorName(security))
        } ?: throw ConflictException("an ingest is already running")
        return Ack(true, "ingested ${counts.records} records (${counts.skipped} skipped)")
    }

    @POST
    @Path("/sim/live")
    @Consumes(MediaType.APPLICATION_JSON)
    fun toggleLiveSimulation(body: ToggleRequest, @Context security: SecurityContext): Ack {
        store.liveSimulation = body.enabled
        val mode = if (body.enabled) "enabled" else "disabled"
        store.audit.record("LIVE_SIMULATION", RoleFilter.actorName(security), "live usage stream $mode")
        return Ack(true, "live usage stream $mode")
    }

    @POST
    @Path("/dlq/simulate")
    @Consumes(MediaType.APPLICATION_JSON)
    fun simulateDeliveryFailure(body: SimulateFailureRequest, @Context security: SecurityContext): Ack {
        store.simulateFailure = body.fail
        val mode = if (body.fail) "enabled" else "disabled"
        store.audit.record("DLQ_SIMULATION", RoleFilter.actorName(security), "SNS outage simulation $mode")
        return Ack(true, "SNS outage simulation $mode")
    }

    @POST
    @Path("/dlq/replay")
    fun replayDlq(@Context security: SecurityContext): ReplayDto {
        val result = checkService.replayDeadLetters(RoleFilter.actorName(security))
        return result.toDto(store.dlq.all().size)
    }

    @GET
    @Path("/audit")
    fun recentAudit(): List<AuditDto> = store.audit.recent(50).map { it.toDto() }

    @POST
    @Path("/reset")
    fun resetAll(@Context security: SecurityContext): Ack {
        if (ingestService.status.running) throw ConflictException("an ingest is running; wait for it to finish")
        store.liveSimulation = false
        store.ledger.clear()
        store.alerts.clear()
        store.dlq.clear()
        checkService.clear()
        ingestService.resetTracker()
        store.audit.record("RESET", RoleFilter.actorName(security), "ledger, alerts, and DLQ cleared")
        checkService.runCheck()
        return Ack(true, "ledger, alerts, and DLQ cleared")
    }

    private fun buildState(requestedMonth: YearMonth?, evaluation: CheckSnapshot, mutationVersion: Long): StateDto {
        val result = evaluation.resultFor(requestedMonth) ?: evaluation.latest
        val alerts = store.alerts.recent(20).map { it.toDto() }
        val dlq = store.dlq.all().map { it.toDto() }
        val audit = store.audit.recent(25).map { it.toDto() }
        val months = store.ledger.months().map { it.toString() }
        val reports = result?.worstFirst().orEmpty()
        val status = ingestService.status
        return StateDto(
            month = (requestedMonth ?: result?.month)?.toString(),
            months = months,
            evaluatedAt = result?.evaluatedAt?.toString(),
            ledgerRecords = store.ledger.recordCount,
            nextCheckInSeconds = checkService.secondsToNext(),
            simulateDeliveryFailure = store.simulateFailure,
            liveSimulation = store.liveSimulation,
            totals = TotalsDto(
                spend = (result?.totalSpend ?: Usd.ZERO).dollars(),
                budget = reports.mapNotNull { it.budget?.monthlyLimit }.fold(Usd.ZERO) { a, b -> a + b }.dollars(),
                projects = reports.size,
                warning = reports.count { it.verdict is Verdict.Warning },
                critical = reports.count { it.verdict is Verdict.Breach },
                spikes = reports.sumOf { it.spikes.size }
            ),
            projects = reports.map { it.toDto() },
            alerts = alerts,
            dlq = dlq,
            audit = audit,
            reportVersion = evaluation.reportVersion,
            stateVersion = evaluation.version,
            mutationVersion = mutationVersion,
            ingest = status.toDto()
        )
    }

    private fun resolveSafeFile(rawPath: String): NioPath {
        require(rawPath.isNotBlank()) { "file path is required" }
        val path = NioPath.of(rawPath).toAbsolutePath().normalize()
        require(Files.isRegularFile(path) && Files.isReadable(path)) { "file not found: $rawPath" }
        val dataDir = configuredDataDir.orElse("").trim()
        if (dataDir.isNotEmpty()) {
            val realFile = path.toRealPath()
            val realRoot = NioPath.of(dataDir).toRealPath()
            require(realFile.startsWith(realRoot)) { "file must reside inside $realRoot" }
        }
        return path
    }
}
