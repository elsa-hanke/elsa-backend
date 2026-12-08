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

    @Transactional(propagation = Propagation.MANDATORY, readOnly = false)
    fun clearOpintooikeus(opintooikeus: Opintooikeus) {

        /*
            TODO Miten käsitetään annetut valtuutukset? Poistetaanko ne vai jätetäänkö ne?
            Jos poistetaan, niin miten raportoidaan, että kuinka monta erikoistuvaa vastuuhenkilöllä on
            opintooikeus.annetutValtuutukset
        */
        // opintooikeus.asetus?

        opintooikeus.koulutussuunnitelma?.let { koulutusSuunnitelmaCleanupService.clearKoulutusSuunnitelma(it) }

        // opintooikeus.opintoopas?

        opintooikeus.opintosuoritukset?.let { opintosuorituksetCleanupService.cleanOpintosuoritukset(it) }

        opintooikeus.opiskelijatunnus = ""
        opintooikeus.teoriakoulutukset?.let { teoriakoulutusCleanupService.cleanTeoriakoulutukset(it) }
        opintooikeus.tyoskentelyjaksot?.let { tyoskentelyjaksoCleanupService.cleanTyoskentelyjaksot(it) }
        opintooikeus.isCleared = true
        opintooikeusRepository.save(opintooikeus)
    }

}
