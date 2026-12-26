package fi.elsapalvelu.elsa.web.rest.erikoistuvalaakari

import fi.elsapalvelu.elsa.ElsaBackendApp
import fi.elsapalvelu.elsa.domain.koulutus.Koulutussuunnitelma
import fi.elsapalvelu.elsa.domain.kayttaja.User
import fi.elsapalvelu.elsa.repository.koulutus.KoulutussuunnitelmaRepository
import fi.elsapalvelu.elsa.security.ERIKOISTUVA_LAAKARI
import fi.elsapalvelu.elsa.security.KOULUTTAJA
import fi.elsapalvelu.elsa.web.rest.common.KayttajaResourceWithMockUserIT
import fi.elsapalvelu.elsa.web.rest.helpers.ErikoistuvaLaakariHelper
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.DEFAULT_ELAMANKENTTA
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.DEFAULT_ELAMANKENTTA_YKSITYINEN
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.DEFAULT_FILE
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.DEFAULT_MOTIVAATIOKIRJE
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.DEFAULT_MOTIVAATIOKIRJE_YKSITYINEN
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.DEFAULT_OPISKELU_JA_TYOHISTORIA
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.DEFAULT_OPISKELU_JA_TYOHISTORIA_YKSITYINEN
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.DEFAULT_OSAAMISEN_KARTUTTAMINEN
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.DEFAULT_OSAAMISEN_KARTUTTAMINEN_YKSITYINEN
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.DEFAULT_TULEVAISUUDEN_VISIOINTI
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.DEFAULT_TULEVAISUUDEN_VISIOINTI_YKSITYINEN
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.DEFAULT_VAHVUUDET
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.DEFAULT_VAHVUUDET_YKSITYINEN
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.UPDATED_ELAMANKENTTA_YKSITYINEN
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.UPDATED_MOTIVAATIOKIRJE_YKSITYINEN
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.UPDATED_OPISKELU_JA_TYOHISTORIA_YKSITYINEN
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.UPDATED_OSAAMISEN_KARTUTTAMINEN_YKSITYINEN
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.UPDATED_TULEVAISUUDEN_VISIOINTI_YKSITYINEN
import fi.elsapalvelu.elsa.web.rest.helpers.KoulutussuunnitelmaHelper.UPDATED_VAHVUUDET_YKSITYINEN
import org.assertj.core.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.MockitoAnnotations
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.security.core.authority.SimpleGrantedAuthority
import fi.elsapalvelu.elsa.security.testSamlPrincipal
import org.springframework.security.saml2.provider.service.authentication.Saml2Authentication
import org.springframework.security.test.context.TestSecurityContextHolder
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.*
import org.springframework.transaction.annotation.Transactional
import jakarta.persistence.EntityManager
import kotlin.test.assertNotNull


@AutoConfigureMockMvc
@SpringBootTest(classes = [ElsaBackendApp::class])
class ErikoistuvaLaakariKoulutussuunnitelmaResourceIT {

    @Autowired
    private lateinit var koulutussuunnitelmaRepository: KoulutussuunnitelmaRepository

    @Autowired
    private lateinit var em: EntityManager

    @Autowired
    private lateinit var restKoulutussuunnitelmaMockMvc: MockMvc

    private lateinit var koulutussuunnitelma: Koulutussuunnitelma

    private lateinit var user: User

    @BeforeEach
    fun setup() {
        MockitoAnnotations.openMocks(this)
    }

    @Test
    @Transactional
    fun getKoulutussuunnitelma() {
        initTest()

        koulutussuunnitelma.opiskeluJaTyohistoria = UNSANITIZED_OPISKELU_JA_TYOHISTORIA
        koulutussuunnitelma.vahvuudet = UNSANITIZED_VAHVUUDET
        koulutussuunnitelma.tulevaisuudenVisiointi = UNSANITIZED_TULEVAISUUDEN_VISIOINTI
        koulutussuunnitelma.osaamisenKartuttaminen = UNSANITIZED_OSAAMISEN_KARTUTTAMINEN
        koulutussuunnitelma.elamankentta = UNSANITIZED_ELAMANKENTTA
        koulutussuunnitelma.motivaatiokirje = UNSANITIZED_MOTIVAATIOKIRJE
        koulutussuunnitelmaRepository.saveAndFlush(koulutussuunnitelma)

        val id = koulutussuunnitelma.id
        assertNotNull(id)

        restKoulutussuunnitelmaMockMvc.perform(get("/api/erikoistuva-laakari/koulutussuunnitelma"))
            .andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$.id").value(koulutussuunnitelma.id?.toInt()))
            .andExpect(jsonPath("$.motivaatiokirje").value(RICH_MOTIVATION_LETTER))
            .andExpect(jsonPath("$.motivaatiokirjeYksityinen").value(DEFAULT_MOTIVAATIOKIRJE_YKSITYINEN))
            .andExpect(jsonPath("$.opiskeluJaTyohistoria").value(RICH_WORK_HISTORY))
            .andExpect(
                jsonPath("$.opiskeluJaTyohistoriaYksityinen").value(
                    DEFAULT_OPISKELU_JA_TYOHISTORIA_YKSITYINEN
                )
            )
            .andExpect(jsonPath("$.vahvuudet").value(RICH_STRENGTHS))
            .andExpect(jsonPath("$.vahvuudetYksityinen").value(DEFAULT_VAHVUUDET_YKSITYINEN))
            .andExpect(jsonPath("$.tulevaisuudenVisiointi").value(RICH_FUTURE_VISION))
            .andExpect(
                jsonPath("$.tulevaisuudenVisiointiYksityinen").value(
                    DEFAULT_TULEVAISUUDEN_VISIOINTI_YKSITYINEN
                )
            )
            .andExpect(jsonPath("$.osaamisenKartuttaminen").value(RICH_COMPETENCE_DEVELOPMENT))
            .andExpect(
                jsonPath("$.osaamisenKartuttaminenYksityinen").value(
                    DEFAULT_OSAAMISEN_KARTUTTAMINEN_YKSITYINEN
                )
            )
            .andExpect(jsonPath("$.elamankentta").value(RICH_LIFE_SITUATION))
            .andExpect(jsonPath("$.elamankenttaYksityinen").value(DEFAULT_ELAMANKENTTA_YKSITYINEN))
    }

    @Test
    @Transactional
    fun getLegacyWorkHistoryWithoutConvertingStoredText() {
        initTest()
        val legacyText = "Työ &#39;123&#39;\r\nOpinnot"
        koulutussuunnitelma.opiskeluJaTyohistoria = legacyText
        val id = koulutussuunnitelmaRepository.saveAndFlush(koulutussuunnitelma).id

        restKoulutussuunnitelmaMockMvc.perform(get("/api/erikoistuva-laakari/koulutussuunnitelma"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.opiskeluJaTyohistoria").value("Työ &#39;123&#39;\nOpinnot"))

        em.clear()
        Assertions.assertThat(koulutussuunnitelmaRepository.findById(checkNotNull(id)).orElseThrow().opiskeluJaTyohistoria)
            .isEqualTo(legacyText)
    }

    @Test
    @Transactional
    fun getNonExistingKoulutussuunnitelma() {
        user = KayttajaResourceWithMockUserIT.createEntity()
        em.persist(user)
        em.flush()
        val userDetails = emptyMap<String, List<Any>>()
        val authorities = listOf(SimpleGrantedAuthority(ERIKOISTUVA_LAAKARI))
        val authentication = Saml2Authentication(
            testSamlPrincipal(user.id, userDetails),
            "test",
            authorities
        )
        TestSecurityContextHolder.getContext().authentication = authentication

        val erikoistuvaLaakari = ErikoistuvaLaakariHelper.createEntity(em, user)
        em.persist(erikoistuvaLaakari)

        restKoulutussuunnitelmaMockMvc.perform(get("/api/erikoistuva-laakari/koulutussuunnitelma"))
            .andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$.id").exists())
            .andExpect(jsonPath("$.motivaatiokirje").isEmpty)
            .andExpect(jsonPath("$.motivaatiokirjeYksityinen").value(false))
            .andExpect(jsonPath("$.opiskeluJaTyohistoria").isEmpty)
            .andExpect(jsonPath("$.opiskeluJaTyohistoriaYksityinen").value(false))
            .andExpect(jsonPath("$.vahvuudet").isEmpty)
            .andExpect(jsonPath("$.vahvuudetYksityinen").value(false))
            .andExpect(jsonPath("$.tulevaisuudenVisiointi").isEmpty)
            .andExpect(jsonPath("$.tulevaisuudenVisiointiYksityinen").value(false))
            .andExpect(jsonPath("$.osaamisenKartuttaminen").isEmpty)
            .andExpect(jsonPath("$.osaamisenKartuttaminenYksityinen").value(false))
            .andExpect(jsonPath("$.elamankentta").isEmpty)
            .andExpect(jsonPath("$.elamankenttaYksityinen").value(false))
    }

    @Test
    @Transactional
    fun getKoulutussuunnitelmaWithoutErikoistuvaLaakariRole() {
        user = KayttajaResourceWithMockUserIT.createEntity()
        em.persist(user)
        em.flush()
        val userDetails = emptyMap<String, List<Any>>()
        val authorities = listOf(SimpleGrantedAuthority(KOULUTTAJA))
        val authentication = Saml2Authentication(
            testSamlPrincipal(user.id, userDetails),
            "test",
            authorities
        )
        TestSecurityContextHolder.getContext().authentication = authentication

        koulutussuunnitelma = KoulutussuunnitelmaHelper.createEntity(em, user)
        koulutussuunnitelmaRepository.saveAndFlush(koulutussuunnitelma)

        val id = koulutussuunnitelma.id
        assertNotNull(id)

        restKoulutussuunnitelmaMockMvc.perform(get("/api/erikoistuva-laakari/koulutussuunnitelma"))
            .andExpect(status().isForbidden)
    }

    @Test
    @Transactional
    fun getKoulutussuunnitelmaWithoutOpintooikeus() {
        user = KayttajaResourceWithMockUserIT.createEntity()
        em.persist(user)
        em.flush()
        val userDetails = emptyMap<String, List<Any>>()
        val authorities = listOf(SimpleGrantedAuthority(ERIKOISTUVA_LAAKARI))
        val authentication = Saml2Authentication(
            testSamlPrincipal(user.id, userDetails),
            "test",
            authorities
        )
        TestSecurityContextHolder.getContext().authentication = authentication

        val koulutussuunnitelma = Koulutussuunnitelma(
            motivaatiokirje = DEFAULT_MOTIVAATIOKIRJE,
            motivaatiokirjeYksityinen = DEFAULT_MOTIVAATIOKIRJE_YKSITYINEN,
            opiskeluJaTyohistoria = DEFAULT_OPISKELU_JA_TYOHISTORIA,
            opiskeluJaTyohistoriaYksityinen = DEFAULT_OPISKELU_JA_TYOHISTORIA_YKSITYINEN,
            vahvuudet = DEFAULT_VAHVUUDET,
            vahvuudetYksityinen = DEFAULT_VAHVUUDET_YKSITYINEN,
            tulevaisuudenVisiointi = DEFAULT_TULEVAISUUDEN_VISIOINTI,
            tulevaisuudenVisiointiYksityinen = DEFAULT_TULEVAISUUDEN_VISIOINTI_YKSITYINEN,
            osaamisenKartuttaminen = DEFAULT_OSAAMISEN_KARTUTTAMINEN,
            osaamisenKartuttaminenYksityinen = DEFAULT_OSAAMISEN_KARTUTTAMINEN_YKSITYINEN,
            elamankentta = DEFAULT_ELAMANKENTTA,
            elamankenttaYksityinen = DEFAULT_ELAMANKENTTA_YKSITYINEN,
        )

        // Koulutussuunnitelma kuuluu toiselle opinto-oikeudelle
        val erikoistuvaLaakari = ErikoistuvaLaakariHelper.createEntity(em)
        em.persist(erikoistuvaLaakari)
        em.flush()
        koulutussuunnitelma.opintooikeus = erikoistuvaLaakari.getOpintooikeusKaytossa()

        koulutussuunnitelmaRepository.saveAndFlush(koulutussuunnitelma)

        val id = koulutussuunnitelma.id
        assertNotNull(id)

        restKoulutussuunnitelmaMockMvc.perform(get("/api/erikoistuva-laakari/koulutussuunnitelma"))
            .andExpect(status().is5xxServerError)
    }

    @Test
    @Transactional
    fun putKoulutussuunnitelma() {
        initTest()

        koulutussuunnitelmaRepository.saveAndFlush(koulutussuunnitelma)

        val databaseSizeBeforeUpdate = koulutussuunnitelmaRepository.findAll().size

        restKoulutussuunnitelmaMockMvc.perform(multipart("/api/erikoistuva-laakari/koulutussuunnitelma")
                .file(MockMultipartFile("koulutussuunnitelmaFile", "koulutussuunnitelma.pdf", "application/pdf", DEFAULT_FILE))
                .file(MockMultipartFile("motivaatiokirjeFile", "motivaatiokirje.pdf", "application/pdf", DEFAULT_FILE))
                .param("id", koulutussuunnitelma.id.toString())
                .param("motivaatiokirje", UNSANITIZED_MOTIVAATIOKIRJE)
                .param("motivaatiokirjeYksityinen", if (UPDATED_MOTIVAATIOKIRJE_YKSITYINEN) "true" else "false")
                .param("opiskeluJaTyohistoria", UNSANITIZED_OPISKELU_JA_TYOHISTORIA)
                .param("opiskeluJaTyohistoriaYksityinen", UPDATED_OPISKELU_JA_TYOHISTORIA_YKSITYINEN.toString())
                .param("vahvuudet", UNSANITIZED_VAHVUUDET)
                .param("vahvuudetYksityinen", UPDATED_VAHVUUDET_YKSITYINEN.toString())
                .param("tulevaisuudenVisiointi", UNSANITIZED_TULEVAISUUDEN_VISIOINTI)
                .param("tulevaisuudenVisiointiYksityinen", UPDATED_TULEVAISUUDEN_VISIOINTI_YKSITYINEN.toString())
                .param("osaamisenKartuttaminen", UNSANITIZED_OSAAMISEN_KARTUTTAMINEN)
                .param("osaamisenKartuttaminenYksityinen", UPDATED_OSAAMISEN_KARTUTTAMINEN_YKSITYINEN.toString())
                .param("elamankentta", UNSANITIZED_ELAMANKENTTA)
                .param("elamankenttaYksityinen", UPDATED_ELAMANKENTTA_YKSITYINEN.toString())
                .param("koulutussuunnitelmaAsiakirjaUpdated", true.toString())
                .param("motivaatiokirjeAsiakirjaUpdated", true.toString())
                .with { it.method = "PUT"; it }
                .with(SecurityMockMvcRequestPostProcessors.csrf())
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.opiskeluJaTyohistoria").value(RICH_WORK_HISTORY))
            .andExpect(jsonPath("$.vahvuudet").value(RICH_STRENGTHS))
            .andExpect(jsonPath("$.tulevaisuudenVisiointi").value(RICH_FUTURE_VISION))
            .andExpect(jsonPath("$.osaamisenKartuttaminen").value(RICH_COMPETENCE_DEVELOPMENT))
            .andExpect(jsonPath("$.elamankentta").value(RICH_LIFE_SITUATION))
            .andExpect(jsonPath("$.motivaatiokirje").value(RICH_MOTIVATION_LETTER))

        val koulutussuunnitelmaList = koulutussuunnitelmaRepository.findAll()
        Assertions.assertThat(koulutussuunnitelmaList).hasSize(databaseSizeBeforeUpdate)
        val testKoulutussuunnitelma = koulutussuunnitelmaList[koulutussuunnitelmaList.size - 1]
        Assertions.assertThat(testKoulutussuunnitelma.motivaatiokirje).isEqualTo(RICH_MOTIVATION_LETTER)
        Assertions.assertThat(testKoulutussuunnitelma.motivaatiokirjeYksityinen)
            .isEqualTo(UPDATED_MOTIVAATIOKIRJE_YKSITYINEN)
        Assertions.assertThat(testKoulutussuunnitelma.opiskeluJaTyohistoria)
            .isEqualTo(RICH_WORK_HISTORY)
        Assertions.assertThat(testKoulutussuunnitelma.opiskeluJaTyohistoriaYksityinen)
            .isEqualTo(UPDATED_OPISKELU_JA_TYOHISTORIA_YKSITYINEN)
        Assertions.assertThat(testKoulutussuunnitelma.vahvuudet).isEqualTo(RICH_STRENGTHS)
        Assertions.assertThat(testKoulutussuunnitelma.vahvuudetYksityinen).isEqualTo(UPDATED_VAHVUUDET_YKSITYINEN)
        Assertions.assertThat(testKoulutussuunnitelma.tulevaisuudenVisiointi).isEqualTo(RICH_FUTURE_VISION)
        Assertions.assertThat(testKoulutussuunnitelma.tulevaisuudenVisiointiYksityinen)
            .isEqualTo(UPDATED_TULEVAISUUDEN_VISIOINTI_YKSITYINEN)
        Assertions.assertThat(testKoulutussuunnitelma.osaamisenKartuttaminen).isEqualTo(RICH_COMPETENCE_DEVELOPMENT)
        Assertions.assertThat(testKoulutussuunnitelma.osaamisenKartuttaminenYksityinen)
            .isEqualTo(UPDATED_OSAAMISEN_KARTUTTAMINEN_YKSITYINEN)
        Assertions.assertThat(testKoulutussuunnitelma.elamankentta).isEqualTo(RICH_LIFE_SITUATION)
        Assertions.assertThat(testKoulutussuunnitelma.elamankenttaYksityinen).isEqualTo(UPDATED_ELAMANKENTTA_YKSITYINEN)
        Assertions.assertThat(testKoulutussuunnitelma.koulutussuunnitelmaAsiakirja).isNotNull
        Assertions.assertThat(
            testKoulutussuunnitelma.koulutussuunnitelmaAsiakirja?.asiakirjaData?.data
        ).isEqualTo(DEFAULT_FILE)
        Assertions.assertThat(testKoulutussuunnitelma.motivaatiokirjeAsiakirja).isNotNull
        Assertions.assertThat(
            testKoulutussuunnitelma.motivaatiokirjeAsiakirja?.asiakirjaData?.data
        ).isEqualTo(DEFAULT_FILE)
    }

    fun initTest(userId: String? = null) {
        user = KayttajaResourceWithMockUserIT.createEntity()
        em.persist(user)
        em.flush()
        val userDetails = emptyMap<String, List<Any>>()
        val authorities = listOf(SimpleGrantedAuthority(ERIKOISTUVA_LAAKARI))
        val authentication = Saml2Authentication(
            testSamlPrincipal(userId ?: user.id, userDetails),
            "test",
            authorities
        )
        TestSecurityContextHolder.getContext().authentication = authentication

        koulutussuunnitelma = KoulutussuunnitelmaHelper.createEntity(em, user)
    }

    companion object {
        private const val RICH_WORK_HISTORY = "<p><strong>Työ</strong><br />Opinnot &amp;#39;</p>"
        private const val UNSANITIZED_OPISKELU_JA_TYOHISTORIA =
            """<p style="color:red"><strong>Työ</strong><br />Opinnot &amp;#39;</p><img alt="Poistetaan">"""
        private const val RICH_STRENGTHS = "<p><strong>Vahva kuuntelija</strong><br />Tieto-osaaminen</p>"
        private const val UNSANITIZED_VAHVUUDET =
            """<p style="color:red"><strong>Vahva kuuntelija</strong><br />Tieto-osaaminen</p><img alt="Poistetaan">"""
        private const val RICH_FUTURE_VISION = "<p><strong>♦ Tavoite</strong><br />→ Seuraava askel</p>"
        private const val UNSANITIZED_TULEVAISUUDEN_VISIOINTI =
            """<p style="color:red"><strong>♦ Tavoite</strong><br />→ Seuraava askel</p><img alt="Poistetaan">"""
        private const val RICH_COMPETENCE_DEVELOPMENT = "<p><strong>Kehitän osaamista</strong><br />Opiskelu jatkuu</p>"
        private const val UNSANITIZED_OSAAMISEN_KARTUTTAMINEN =
            """<p style="color:red"><strong>Kehitän osaamista</strong><br />Opiskelu jatkuu</p><img alt="Poistetaan">"""
        private const val RICH_LIFE_SITUATION = "<table><tbody><tr><td>Viikonloppu</td><td>Retkeily</td></tr></tbody></table>"
        private const val UNSANITIZED_ELAMANKENTTA =
            """<table style="color:red"><tbody><tr><td>Viikonloppu</td><td>Retkeily</td></tr></tbody></table><img alt="Poistetaan">"""
        private const val RICH_MOTIVATION_LETTER = "<p><strong>Motivaatio</strong><br />Haluan oppia lisää</p>"
        private const val UNSANITIZED_MOTIVAATIOKIRJE =
            """<p style="color:red"><strong>Motivaatio</strong><br />Haluan oppia lisää</p><img alt="Poistetaan">"""
    }
}
