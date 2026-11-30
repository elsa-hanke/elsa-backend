package fi.elsapalvelu.elsa.scheduler.jobs

<<<<<<< HEAD
class ScheduledDataDeletion {



=======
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
>>>>>>> ff512ba0c9dcd582ed25b0693dbc2c1b7dba8028
}
