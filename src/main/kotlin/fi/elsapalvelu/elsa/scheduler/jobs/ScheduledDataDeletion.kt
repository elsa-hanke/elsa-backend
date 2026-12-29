package fi.elsapalvelu.elsa.scheduler.jobs


import fi.elsapalvelu.elsa.cleanup.OpintooikeusCleanupOrchestrator
import fi.elsapalvelu.elsa.scheduler.AbstractTriggerableJob
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock
import org.springframework.stereotype.Component

@Component
class ScheduledDataDeletion(
    val opintooikeusCleanupOrchestrator: OpintooikeusCleanupOrchestrator
) : AbstractTriggerableJob() {

    override val jobName = "cleanExpiredOpintooikeusData"

/*
    @Scheduled(cron = "0 0 2 * * 1", zone = "Europe/Helsinki")
*/
    @SchedulerLock(name = "cleanExpiredOpintooikeusData", lockAtLeastFor = "1M", lockAtMostFor = "4H")
    override fun runJob() {
        opintooikeusCleanupOrchestrator.clearExpiredOpintooikeusContent()
    }

}
