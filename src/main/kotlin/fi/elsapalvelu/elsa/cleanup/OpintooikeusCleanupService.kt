package fi.elsapalvelu.elsa.cleanup

import fi.elsapalvelu.elsa.domain.kayttaja.Opintooikeus
import fi.elsapalvelu.elsa.repository.kayttaja.OpintooikeusRepository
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
    private val tyoskentelyjaksoCleanupService: TyoskentelyjaksoCleanupService
) {

    private val log = org.slf4j.LoggerFactory.getLogger(OpintooikeusCleanupService::class.java)
    @Transactional(propagation = Propagation.MANDATORY, readOnly = false)
    fun clearOpintooikeus(opintooikeus: Opintooikeus) {
        val start = System.currentTimeMillis()
        /*
            TODO Miten käsitetään annetut valtuutukset? Poistetaanko ne vai jätetäänkö ne?
            Jos poistetaan, niin miten raportoidaan, että kuinka monta erikoistuvaa vastuuhenkilöllä on
            opintooikeus.annetutValtuutukset
        */
        // opintooikeus.asetus?

        opintooikeus.koulutussuunnitelma?.let { koulutusSuunnitelmaCleanupService.clearKoulutusSuunnitelma(it) }
        log.info("Koulutussuunnitelma cleared for opintooikeus in ${System.currentTimeMillis() - start} ms")
        // opintooikeus.opintoopas?

        opintooikeus.opintosuoritukset?.let { opintosuorituksetCleanupService.cleanOpintosuoritukset(it) }
        log.info("Opintosuoritukset cleared for opintooikeus in ${System.currentTimeMillis() - start} ms")

        opintooikeus.opiskelijatunnus = ""
        //opintooikeus.teoriakoulutukset?.let { teoriakoulutusCleanupService.cleanTeoriakoulutukset(it) }
        teoriakoulutusCleanupService.cleanTeoriakoulutusByOpintoOikeus(opintooikeus.id ?: return)
        log.info("Teoriakoulutukset cleared for opintooikeus in ${System.currentTimeMillis() - start} ms")

        // opintooikeus.tyoskentelyjaksot?.let { tyoskentelyjaksoCleanupService.cleanTyoskentelyjaksot(it) }
        tyoskentelyjaksoCleanupService.cleanTyoskentelyjaksotByOpintoOikeusId(opintooikeus.id ?: return)
        log.info("Tyoskentelyjaksot cleared for opintooikeus in ${System.currentTimeMillis() - start} ms")
        opintooikeus.isCleared = true
        opintooikeusRepository.save(opintooikeus)
        val end = System.currentTimeMillis()
        log.debug("Cleared content for opintooikeus with id: ${opintooikeus.id} in ${end - start} ms")
    }

}
