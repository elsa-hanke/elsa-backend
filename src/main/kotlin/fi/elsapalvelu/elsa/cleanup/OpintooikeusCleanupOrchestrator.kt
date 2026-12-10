package fi.elsapalvelu.elsa.cleanup

import fi.elsapalvelu.elsa.repository.kayttaja.OpintooikeusRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class OpintooikeusCleanupOrchestrator(
    private val opintooikeusRepository: OpintooikeusRepository,
    private val cleanupTransactionService: OpintooikeusCleanupTransactionService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Transactional(readOnly = true)
    fun clearExpiredOpintooikeusContent(size: Int = 500) {
        val expiredOpintooikeusIds = opintooikeusRepository.findOpintooikeusIdsPastViewingPeriodByMoreThanOneMonth(size)
        expiredOpintooikeusIds.forEach {
            log.debug("Clearing content for expired opintooikeus with id: $it")
            clearContent(it)
            log.debug("Cleared content for expired opintooikeus with id: $it")
        }
    }

    fun clearContent(opintooikeusId: Long) {
        val start = System.currentTimeMillis()
        cleanupTransactionService.clearContent(opintooikeusId)
        val end = System.currentTimeMillis()
        log.info("Cleared content for opintooikeus with id: $opintooikeusId in ${end - start} ms")
    }
}
