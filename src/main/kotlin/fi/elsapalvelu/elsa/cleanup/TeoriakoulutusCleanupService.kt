package fi.elsapalvelu.elsa.cleanup

import fi.elsapalvelu.elsa.domain.koulutus.Teoriakoulutus
import fi.elsapalvelu.elsa.repository.koulutus.TeoriakoulutusRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

interface  TeoriakoulutusCleanupService {

    fun cleanTeoriakoulutukset(teoriakoulutukset: Set<Teoriakoulutus>)

    fun cleanTeoriakoulutus(teoriakoulutus: Teoriakoulutus)
    fun cleanTeoriakoulutusByOpintoOikeus(opintoOikeusId: Long)
}

@Component
class TeoriakoulutusCleanupServiceImpl(
    private val asiakirjaCleanupService: AsiakirjaCleanupService,
    private val teoriakoulutusRepository: TeoriakoulutusRepository
) : TeoriakoulutusCleanupService {

    private final val log = LoggerFactory.getLogger(TeoriakoulutusCleanupServiceImpl::class.java)

    override fun cleanTeoriakoulutukset(teoriakoulutukset: Set<Teoriakoulutus>) {
        teoriakoulutukset.forEach { cleanTeoriakoulutus(it) }
    }

    override fun cleanTeoriakoulutus(teoriakoulutus: Teoriakoulutus) {
        log.debug("Cleaning teoriakoulutus with id: ${teoriakoulutus.id}")
        teoriakoulutus.koulutuksenNimi=""
        teoriakoulutus.koulutuksenPaikka=""
        teoriakoulutusRepository.save(teoriakoulutus)
        asiakirjaCleanupService.cleanAsiakirjaContentByTeoriakoulutus(teoriakoulutus.id ?: return)
    }

    @Transactional(propagation = Propagation.MANDATORY)
    override fun cleanTeoriakoulutusByOpintoOikeus(opintoOikeusId: Long) {
        log.debug("Cleaning teoriakoulutus by opintoOikeus with id: $opintoOikeusId")
        val start = System.currentTimeMillis()
        //cleanTeoriakoulutukset(teoriakoulutukset)
        val updatedIds = teoriakoulutusRepository.cleanTeoriakoulutukset(opintoOikeusId)
        log.info("Cleaned teoriakoulutukset in ${System.currentTimeMillis() - start} milliseconds")
        if( updatedIds.isNotEmpty() ) {
            log.info("Cleaning asiakirja content for teoriakoulutus with ids: ${updatedIds}")
            asiakirjaCleanupService.cleanAsiakirjaContentByTeoriakoulutus(updatedIds)
            log.info("Cleaned asiakirja content for teoriakoulutus with ids: ${updatedIds} in ${System.currentTimeMillis() - start} milliseconds")
        }
    }


}
