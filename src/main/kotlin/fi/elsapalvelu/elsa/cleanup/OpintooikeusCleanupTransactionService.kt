package fi.elsapalvelu.elsa.cleanup

import fi.elsapalvelu.elsa.repository.kayttaja.OpintooikeusRepository
import fi.elsapalvelu.elsa.service.constants.OPINTOOIKEUS_NOT_FOUND_ERROR
import jakarta.persistence.EntityNotFoundException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.time.LocalDate

@Service
class OpintooikeusCleanupTransactionService(
    private val opintooikeusCleanupService: OpintooikeusCleanupService,
    private val opintooikeusRepository: OpintooikeusRepository,
    private val erikoistuvaLaakariCleanupService: ErikoistuvaLaakariCleanupService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = [EntityNotFoundException::class, Exception::class])
    fun clearContent(opintooikeusId: Long) {
        log.info("Starting cleanup transaction for opintooikeus with id: $opintooikeusId")
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
                override fun afterCompletion(status: Int) {
                    val outcome = when (status) {
                        TransactionSynchronization.STATUS_COMMITTED -> "committed"
                        TransactionSynchronization.STATUS_ROLLED_BACK -> "rolled back"
                        else -> "completed with unknown status ($status)"
                    }
                    log.info("Cleanup transaction for opintooikeus with id: $opintooikeusId $outcome")
                }
            })
        } else {
            log.warn("No transaction synchronization active for cleanup of opintooikeus with id: $opintooikeusId")
        }

        val opintooikeus = opintooikeusRepository.findById(opintooikeusId)
            .orElseThrow { EntityNotFoundException(OPINTOOIKEUS_NOT_FOUND_ERROR) }

        val cutoffDate = LocalDate.now().minusMonths(1)
        val isBeforeCutoff = opintooikeus.viimeinenKatselupaiva?.isBefore(cutoffDate) ?: false

        if (opintooikeus.isCleared) {
            log.info("Opintooikeus with id: $opintooikeusId is already cleared, skipping cleanup.")
            return
        }

        if (!isBeforeCutoff) {
            log.warn("Opintooikeus with id: $opintooikeusId has no viimeinenKatselupaiva or it is not before the cutoff date, skipping cleanup.")
            return
        }
        opintooikeusCleanupService.clearOpintooikeus(opintooikeus)

        // TODO lisää tähän logiikka, millä tarkistetaan onko opinto-oikeuden käyttäjällä muita rooleja (vastuu / kouluttaja  jne),
        //  jos on niin ei poisteta erikoistuvan lääkärin tietoja.

        if( opintooikeus.erikoistuvaLaakari != null ) {
            log.debug("Clearing erikoistuvaLaakari content for opintooikeus with id: $opintooikeusId")
            opintooikeus.erikoistuvaLaakari?.let { erikoistuvaLaakariCleanupService.clearErikoistuvaLaakari(it) }
        }

    }
}
