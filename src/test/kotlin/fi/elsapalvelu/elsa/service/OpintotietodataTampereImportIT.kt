package fi.elsapalvelu.elsa.service

import fi.elsapalvelu.elsa.ElsaBackendApp
import fi.elsapalvelu.elsa.config.PAATTYNEEN_OPINTOOIKEUDEN_KATSELUAIKA_KUUKAUDET
import fi.elsapalvelu.elsa.domain.kayttaja.OpintooikeudenTila
import fi.elsapalvelu.elsa.domain.perustiedot.YliopistoEnum
import fi.elsapalvelu.elsa.repository.kayttaja.OpintooikeusRepository
import fi.elsapalvelu.elsa.service.dto.koulutus.OpintotietoOpintooikeusDataDTO
import fi.elsapalvelu.elsa.service.dto.koulutus.OpintotietodataDTO
import fi.elsapalvelu.elsa.service.koulutus.OpintotietodataPersistenceService
import fi.elsapalvelu.elsa.web.rest.helpers.ErikoistuvaLaakariHelper
import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate

@SpringBootTest(classes = [ElsaBackendApp::class])
@Transactional
class OpintotietodataTampereImportIT {

    @Autowired private lateinit var service: OpintotietodataPersistenceService
    @Autowired private lateinit var repository: OpintooikeusRepository
    @Autowired private lateinit var em: EntityManager
    @Autowired private lateinit var clock: Clock

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = [SISU_STUDY_RIGHT_ID, "other-study-right"])
    fun shouldOnlyUpdateMatchingStudyRightWhenSpecialisationIsMissing(storedStudyRightId: String?) {
        val initialEndDate = LocalDate.now(clock).plusYears(2)
        val erikoistuvaLaakari = ErikoistuvaLaakariHelper.createEntity(
            em, opintooikeudenPaattymispaiva = initialEndDate, yliopistoOpintooikeusId = storedStudyRightId
        )
        val userId = requireNotNull(erikoistuvaLaakari.kayttaja?.user?.id)
        val originalRight = erikoistuvaLaakari.opintooikeudet.single()
        val newEndDate = initialEndDate.plusYears(8)
        val importedRight = OpintotietoOpintooikeusDataDTO(
            id = SISU_STUDY_RIGHT_ID,
            opintooikeudenAlkamispaiva = originalRight.opintooikeudenMyontamispaiva,
            opintooikeudenPaattymispaiva = newEndDate,
            asetus = originalRight.asetus?.nimi,
            erikoisalaTunnisteList = null,
            tila = OpintooikeudenTila.AKTIIVINEN,
            yliopisto = YliopistoEnum.TAMPEREEN_YLIOPISTO
        )

        service.createOrUpdateOpintotieto(userId, OpintotietodataDTO(erikoistuvaLaakari.syntymaaika, listOf(importedRight)))
        em.flush()
        em.clear()

        val expectedEndDate = if (storedStudyRightId == SISU_STUDY_RIGHT_ID) newEndDate else initialEndDate
        val storedRight = repository.findAllByErikoistuvaLaakariKayttajaUserId(userId).single()
        assertThat(storedRight.id).isEqualTo(originalRight.id)
        assertThat(storedRight.yliopistoOpintooikeusId).isEqualTo(storedStudyRightId)
        assertThat(storedRight.erikoisala?.id).isEqualTo(originalRight.erikoisala?.id)
        assertThat(storedRight.opintooikeudenPaattymispaiva).isEqualTo(expectedEndDate)
        assertThat(storedRight.viimeinenKatselupaiva)
            .isEqualTo(expectedEndDate.plusMonths(PAATTYNEEN_OPINTOOIKEUDEN_KATSELUAIKA_KUUKAUDET))
    }

    companion object {
        private const val SISU_STUDY_RIGHT_ID = "test-sisu-study-right"
    }
}
