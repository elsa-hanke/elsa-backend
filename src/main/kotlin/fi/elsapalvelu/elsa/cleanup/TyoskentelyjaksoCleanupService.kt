package fi.elsapalvelu.elsa.cleanup

import fi.elsapalvelu.elsa.domain.tyoskentely.Tyoskentelyjakso

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

interface TyoskentelyjaksoCleanupService {

    fun cleanTyoskentelyjaksot(tyoskentelyjaksot: Set<Tyoskentelyjakso>)

    fun cleanTyoskentelyjakso(tyoskentelyjakso: Tyoskentelyjakso)
    fun cleanTyoskentelyjaksotByOpintoOikeusId(opintoOikeusId: Long)
}

@Component
class TyoskentelyjaksoCleanupServiceImpl(
    private val koulutusjaksoCleanupService: KoulutusjaksoCleanupService,
    private val asiakirjaCleanupService: AsiakirjaCleanupService,
    private val keskeytysCleanupService: KeskeytysCleanupService,
    private val suoritemerkintaCleanupService: SuoritemerkintaCleanupService,
    private val suoritusarviointiCleanupService: SuoritusarviointiCleanupService,
    private val tyoskentelypaikkaCleanupService: TyoskentelypaikkaCleanupService
) : TyoskentelyjaksoCleanupService {

    private final val log = LoggerFactory.getLogger(TyoskentelyjaksoCleanupServiceImpl::class.java)

    override fun cleanTyoskentelyjaksot(tyoskentelyjaksot: Set<Tyoskentelyjakso>) {
        tyoskentelyjaksot.forEach {
            log.info("Cleaning tyoskentelyjakso with id: ${it.id}")
            cleanTyoskentelyjakso(it) }
    }

    override fun cleanTyoskentelyjakso(tyoskentelyjakso: Tyoskentelyjakso) {
        log.debug("Cleaning tyoskentelyjakso with id: ${tyoskentelyjakso.id}")
        val start = System.currentTimeMillis()
        koulutusjaksoCleanupService.cleanKoulutusjaksot(tyoskentelyjakso.koulutusjaksot)
        log.info("Cleaned koulutusjaksot in ${System.currentTimeMillis() - start} milliseconds")
        asiakirjaCleanupService.cleanAsiakirjaContentByTyoskentelyjakso(tyoskentelyjakso.id ?: return)
        log.info("Cleaned asiakirjat in ${System.currentTimeMillis() - start} milliseconds")

        // asiakirjaCleanupService.cleanAsiakirjaContents(tyoskentelyjakso.asiakirjat)
        keskeytysCleanupService.cleanKeskeytysajat(tyoskentelyjakso.keskeytykset)
        log.info("Cleaned keskeytykset in ${System.currentTimeMillis() - start} milliseconds")

        suoritemerkintaCleanupService.cleanSuorieMerkintayTyoskentelyjakso(tyoskentelyjakso.id ?: return)
        log.info("Cleaned suoritemerkinnat in ${System.currentTimeMillis() - start} milliseconds")
        suoritusarviointiCleanupService.cleanSuoritusarvioinnit(tyoskentelyjakso.suoritusarvioinnit)
        log.info("Cleaned suoritusarvioinnit in ${System.currentTimeMillis() - start} milliseconds")
        tyoskentelypaikkaCleanupService.cleanTyoskentelypaikka(tyoskentelyjakso.tyoskentelypaikka)
        log.info("Cleaned tyoskentelypaikka in ${System.currentTimeMillis() - start} milliseconds")
        log.debug("Finished cleaning tyoskentelyjakso with id: ${tyoskentelyjakso.id}")
        log.info("Cleaned tyoskentelyjakso in ${System.currentTimeMillis() - start} milliseconds")

    }
    override fun cleanTyoskentelyjaksotByOpintoOikeusId(opintoOikeusId: Long) {
        log.debug("Cleaning tyoskentelyjaksot by opintoOikeus with id: $opintoOikeusId")

        // koulutusjaksoCleanupService.cleanKoulutusjaksotByTyoskentyjakso(tyoskentelyjakso.koulutusjaksot)


    }
}
