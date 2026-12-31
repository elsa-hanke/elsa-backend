package fi.elsapalvelu.elsa.cleanup

import fi.elsapalvelu.elsa.domain.kayttaja.Opintooikeus
import fi.elsapalvelu.elsa.repository.kayttaja.OpintooikeusRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

@Component
class OpintooikeusCleanupService(
    private val opintooikeusRepository: OpintooikeusRepository,
    private val erikoistuvaLaakariCleanupService: ErikoistuvaLaakariCleanupService,
    private val koulutusSuunnitelmaCleanupService: KoulutusSuunnitelmaCleanupService,
    private val opintosuorituksetCleanupService: OpintosuorituksetCleanupService,
    private val teoriakoulutusCleanupService: TeoriakoulutusCleanupService,
    private val tyoskentelyjaksoCleanupService: TyoskentelyjaksoCleanupService,
    private val koejaksonAloituskeskusteluCleanupService: KoejaksonAloituskeskusteluCleanupService,
    private val koejaksonValiArviointiCleanupService: KoejaksonValiArviointiCleanupService,
    private val koejaksonVastuuhenkilonArvioCleanupService: KoejaksonVastuuhenkilonArvioCleanupService,
    private val koulutussopimuksenCleanupService: KoulutussopimuksenCleanupService

) {

    private val log = LoggerFactory.getLogger(OpintooikeusCleanupService::class.java)
    @Transactional(propagation = Propagation.MANDATORY, readOnly = false)
    fun clearOpintooikeus(opintooikeus: Opintooikeus) {




        val start = System.currentTimeMillis()
        opintooikeus.koulutussuunnitelma?.let { koulutusSuunnitelmaCleanupService.clearKoulutusSuunnitelma(it) }
        log.debug("Koulutussuunnitelma cleared for opintooikeus in ${System.currentTimeMillis() - start} ms")
        // opintooikeus.opintoopas?

        opintooikeus.opintosuoritukset?.let { opintosuorituksetCleanupService.cleanOpintosuoritukset(it) }
        log.debug("Opintosuoritukset cleared for opintooikeus in ${System.currentTimeMillis() - start} ms")

        opintooikeus.opiskelijatunnus = ""
        //opintooikeus.teoriakoulutukset?.let { teoriakoulutusCleanupService.cleanTeoriakoulutukset(it) }
        teoriakoulutusCleanupService.cleanTeoriakoulutusByOpintoOikeus(opintooikeus.id ?: return)
        log.debug("Teoriakoulutukset cleared for opintooikeus in ${System.currentTimeMillis() - start} ms")

        // opintooikeus.tyoskentelyjaksot?.let { tyoskentelyjaksoCleanupService.cleanTyoskentelyjaksot(it) }
        tyoskentelyjaksoCleanupService.cleanTyoskentelyjaksotByOpintoOikeusId(opintooikeus.id ?: return)
        log.debug("Tyoskentelyjaksot cleared for opintooikeus in ${System.currentTimeMillis() - start} ms")
        koejaksonAloituskeskusteluCleanupService.cleanKoejaksonAloituskeskustelu(opintooikeus.id ?: return)
        log.debug("Koejakson aloituskeskustelu cleared for opintooikeus in ${System.currentTimeMillis() - start} ms")
        koejaksonValiArviointiCleanupService.cleanKoejaksonValiArviointi(opintooikeus.id ?: return)
        log.debug("Koejakson vali arviointi cleared for opintooikeus in ${System.currentTimeMillis() - start} ms")
        koulutussopimuksenCleanupService.cleanup(opintooikeus.id ?: return)
        log.debug("Koulutussopimuksen cleared for opintooikeus in ${System.currentTimeMillis() - start} ms")
        koejaksonVastuuhenkilonArvioCleanupService.cleanupKoejaksonVastuuhenkilonArvio(opintooikeus.id ?: return)
        log.debug("Koejakson vastuuhenkilon arvio cleared for opintooikeus in ${System.currentTimeMillis() - start} ms")
        opintooikeus.isCleared = true
        opintooikeusRepository.save(opintooikeus)
        val end = System.currentTimeMillis()
        log.debug("Cleared content for opintooikeus with id: ${opintooikeus.id} in ${end - start} ms")
    }

}
