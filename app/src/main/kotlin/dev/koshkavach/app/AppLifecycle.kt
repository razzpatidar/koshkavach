package dev.koshkavach.app

import dev.koshkavach.core.demo.DemoStory
import io.quarkus.runtime.StartupEvent
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.event.Observes
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.jboss.logging.Logger
import java.nio.file.Files
import java.nio.file.Path
import java.time.YearMonth
import java.util.Optional

@ApplicationScoped
class AppLifecycle(
    private val store: CostWatchStore,
    private val ingestService: IngestService,
    private val checkService: CheckService,
    @ConfigProperty(name = "kavach.usage-file")
    private val usageFile: Optional<String>,
    @ConfigProperty(name = "kavach.auto-demo", defaultValue = "false")
    private val autoDemo: Boolean,
    @ConfigProperty(name = "kavach.usage-s3-key")
    private val usageS3Key: Optional<String>
) {
    private val log = Logger.getLogger(AppLifecycle::class.java)

    fun onStart(@Observes event: StartupEvent) {
        val s3Key = usageS3Key.orElse("")
        require(s3Key.isEmpty() || usageFile.isEmpty) { "Configure only one startup usage source" }
        if (s3Key.isNotEmpty()) {
            ingestService.startS3(s3Key, true, "system")
            return
        }
        val fileRaw = usageFile.orElse("").trim()
        if (fileRaw.isNotEmpty()) {
            val filePath = Path.of(fileRaw).toAbsolutePath().normalize()
            if (Files.isRegularFile(filePath) && Files.isReadable(filePath)) {
                ingestService.startFile("startup ${filePath.fileName}", filePath, true, "system")
                return
            }
            log.warnf("startup usage file not found or unreadable: %s", filePath)
        } else if (autoDemo) {
            val month = YearMonth.now()
            DemoStory.budgets.forEach { store.budgets.save(it) }
            store.liveSimulation = true
            ingestService.startDemo(
                label = "demo days 1-22 of $month",
                reset = true,
                month = month,
                fromDay = 1,
                toDay = minOf(22, month.lengthOfMonth()),
                recordsPerDay = 10_000,
                actor = "system"
            )
            return
        }
        checkService.runCheck()
    }
}
