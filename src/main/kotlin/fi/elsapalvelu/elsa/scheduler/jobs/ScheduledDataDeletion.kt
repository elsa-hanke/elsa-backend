package fi.elsapalvelu.elsa.scheduler.jobs


import fi.elsapalvelu.elsa.cleanup.OpintooikeusCleanupOrchestrator
import org.springframework.stereotype.Component

@Component
class ScheduledDataDeletion(
    val opintooikeusCleanupOrchestrator: OpintooikeusCleanupOrchestrator
) {

/*
    @Scheduled(cron = "0 0 2 * * 1", zone = "Europe/Helsinki")
    @SchedulerLock(name = "cleanExpiredOpintooikeusData", lockAtLeastFor = "2H", lockAtMostFor = "4H")
*/
    fun deleteExpiredOpintoikeusData() {
        opintooikeusCleanupOrchestrator.clearExpiredOpintooikeusContent()
    }

}
