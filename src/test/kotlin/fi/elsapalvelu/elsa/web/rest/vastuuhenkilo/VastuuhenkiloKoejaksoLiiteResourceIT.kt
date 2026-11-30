package fi.elsapalvelu.elsa.web.rest.vastuuhenkilo

import fi.elsapalvelu.elsa.ElsaBackendApp
import fi.elsapalvelu.elsa.domain.kayttaja.Asiakirja
import fi.elsapalvelu.elsa.domain.kayttaja.Opintooikeus
import fi.elsapalvelu.elsa.domain.koejakso.KoejaksonVastuuhenkilonArvio
import fi.elsapalvelu.elsa.domain.perustiedot.Erikoisala
import fi.elsapalvelu.elsa.domain.perustiedot.YliopistoEnum
import fi.elsapalvelu.elsa.security.VASTUUHENKILO
import fi.elsapalvelu.elsa.web.rest.ResourceIntegrationTestBase
import fi.elsapalvelu.elsa.web.rest.helpers.AsiakirjaHelper
import fi.elsapalvelu.elsa.web.rest.helpers.Testisuhteet
import fi.elsapalvelu.elsa.web.rest.helpers.TyoskentelyjaksoHelper
import fi.elsapalvelu.elsa.web.rest.vastuuhenkilo.VastuuhenkiloKoejaksoResourceIT.Companion.createVastuuhenkilonArvio
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType.APPLICATION_PDF
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Transactional

private const val TYOSKENTELYJAKSO_LIITE_URL =
    "/api/vastuuhenkilo/koejakso/vastuuhenkilonarvio/{id}/tyoskentelyjakso-liite/{asiakirjaId}"

@SpringBootTest(classes = [ElsaBackendApp::class])
@Transactional
class VastuuhenkiloKoejaksoLiiteResourceIT : ResourceIntegrationTestBase() {

    private lateinit var opintooikeus: Opintooikeus
    private lateinit var arvio: KoejaksonVastuuhenkilonArvio

    @BeforeEach
    fun initTest() {
        val erikoistuva = initErikoistuvaLaakari(yliopisto = Testisuhteet.yliopisto(em, YliopistoEnum.TAMPEREEN_YLIOPISTO))
        opintooikeus = requireNotNull(erikoistuva.getOpintooikeusKaytossa())
        vastuuhenkilo = createVastuuhenkiloForKoejakso(erikoistuva)
        setSecurityContext(requireNotNull(vastuuhenkilo.user?.id), VASTUUHENKILO)
        arvio = createVastuuhenkilonArvio(erikoistuva, vastuuhenkilo).also(::persistAndFlush)
    }

    @Test
    fun downloadsAttachmentForSameStudyRight() {
        val asiakirja = persistTyoskentelyjaksoLiite(opintooikeus)

        testMockMvc.perform(get(TYOSKENTELYJAKSO_LIITE_URL, arvio.id, asiakirja.id))
            .andExpect(status().isOk)
            .andExpect(content().contentTypeCompatibleWith(APPLICATION_PDF))
            .andExpect(content().bytes(AsiakirjaHelper.ASIAKIRJA_PDF_DATA))
    }

    @ParameterizedTest
    @EnumSource(YliopistoEnum::class, names = ["TAMPEREEN_YLIOPISTO", "HELSINGIN_YLIOPISTO"])
    fun rejectsAttachmentForOtherStudyRight(yliopisto: YliopistoEnum) {
        val toinenErikoistuva = initErikoistuvaLaakari(
            yliopisto = Testisuhteet.yliopisto(em, yliopisto),
            erikoisala = opintooikeus.erikoisala
        )
        val asiakirja = persistTyoskentelyjaksoLiite(requireNotNull(toinenErikoistuva.getOpintooikeusKaytossa()))

        assertLiiteForbidden(arvio.id, asiakirja.id)
    }

    @Test
    fun rejectsAttachmentForPeriodOutsideKoejakso() {
        val asiakirja = persistTyoskentelyjaksoLiite(opintooikeus, liitettyKoejaksoon = false)

        assertLiiteForbidden(arvio.id, asiakirja.id)
    }

    @Test
    fun rejectsDocumentWithoutWorkPeriod() {
        val asiakirja = AsiakirjaHelper.createEntity(em, opintooikeus = opintooikeus).also(::persistAndFlush)

        assertLiiteForbidden(arvio.id, asiakirja.id)
    }

    @Test
    fun rejectsMissingAttachment() {
        assertLiiteForbidden(arvio.id, Long.MAX_VALUE)
    }

    @Test
    fun rejectsAssessmentFromOtherUniversity() {
        val toinenErikoistuva = initErikoistuvaLaakari(
            yliopisto = Testisuhteet.yliopisto(em, YliopistoEnum.HELSINGIN_YLIOPISTO),
            erikoisala = opintooikeus.erikoisala
        )
        val toinenVastuuhenkilo = createVastuuhenkiloForKoejakso(toinenErikoistuva)
        val toinenArvio = createVastuuhenkilonArvio(toinenErikoistuva, toinenVastuuhenkilo).also(em::persist)
        val asiakirja = persistTyoskentelyjaksoLiite(requireNotNull(toinenArvio.opintooikeus))

        assertLiiteForbidden(toinenArvio.id, asiakirja.id)
    }

    @Test
    fun rejectsReviewerWithOtherSpecialtyInSameUniversity() {
        val toinenErikoisala = requireNotNull(em.find(Erikoisala::class.java, 5L))
        vastuuhenkilo.yliopistotAndErikoisalat.single().erikoisala = toinenErikoisala
        val asiakirja = persistTyoskentelyjaksoLiite(opintooikeus)

        assertLiiteForbidden(arvio.id, asiakirja.id)
    }

    @Test
    fun rejectsReviewerWithoutKoejaksoApprovalTask() {
        vastuuhenkilo.yliopistotAndErikoisalat.single().vastuuhenkilonTehtavat.clear()
        val asiakirja = persistTyoskentelyjaksoLiite(opintooikeus)

        assertLiiteForbidden(arvio.id, asiakirja.id)
    }

    private fun assertLiiteForbidden(arvioId: Long?, asiakirjaId: Long?) {
        testMockMvc.perform(get(TYOSKENTELYJAKSO_LIITE_URL, requireNotNull(arvioId), requireNotNull(asiakirjaId)))
            .andExpect(status().isForbidden)
            .andExpect(content().bytes(byteArrayOf()))
    }

    private fun persistTyoskentelyjaksoLiite(opintooikeus: Opintooikeus, liitettyKoejaksoon: Boolean = true): Asiakirja {
        val jakso = TyoskentelyjaksoHelper.createEntity(em, opintooikeus = opintooikeus).apply {
            this.liitettyKoejaksoon = liitettyKoejaksoon
        }
        em.persist(jakso)
        return AsiakirjaHelper.createEntity(em, tyoskentelyjakso = jakso).also(::persistAndFlush)
    }
}
