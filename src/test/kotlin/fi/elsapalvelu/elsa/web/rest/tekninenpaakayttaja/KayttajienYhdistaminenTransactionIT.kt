package fi.elsapalvelu.elsa.web.rest.tekninenpaakayttaja

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import fi.elsapalvelu.elsa.ElsaBackendApp
import fi.elsapalvelu.elsa.audit.AuditLoggingWrapper
import fi.elsapalvelu.elsa.domain.arviointi.Arviointityokalu
import fi.elsapalvelu.elsa.domain.arviointi.ArviointityokalunTila
import fi.elsapalvelu.elsa.domain.kayttaja.Authority
import fi.elsapalvelu.elsa.domain.kayttaja.Kayttaja
import fi.elsapalvelu.elsa.domain.kayttaja.User
import fi.elsapalvelu.elsa.domain.kayttaja.VerificationToken
import fi.elsapalvelu.elsa.repository.koejakso.KoejaksonValiarviointiRepository
import fi.elsapalvelu.elsa.security.ADMIN
import fi.elsapalvelu.elsa.security.ERIKOISTUVA_LAAKARI
import fi.elsapalvelu.elsa.security.KOULUTTAJA
import fi.elsapalvelu.elsa.security.OPINTOHALLINNON_VIRKAILIJA
import fi.elsapalvelu.elsa.security.TEKNINEN_PAAKAYTTAJA
import fi.elsapalvelu.elsa.security.VASTUUHENKILO
import fi.elsapalvelu.elsa.service.dto.kayttajahallinta.KayttajienYhdistaminenDTO
import fi.elsapalvelu.elsa.web.rest.common.KayttajaResourceWithMockUserIT
import fi.elsapalvelu.elsa.web.rest.convertObjectToJsonBytes
import fi.elsapalvelu.elsa.web.rest.helpers.KayttajaHelper
import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mockito.doThrow
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.security.core.authority.SimpleGrantedAuthority
import fi.elsapalvelu.elsa.security.testSamlPrincipal
import org.springframework.security.saml2.provider.service.authentication.Saml2Authentication
import org.springframework.security.test.context.TestSecurityContextHolder
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant

// Deliberately not @Transactional: the HTTP request must commit or roll back its own transaction.
@AutoConfigureMockMvc
@SpringBootTest(classes = [ElsaBackendApp::class])
class KayttajienYhdistaminenTransactionIT {
    @Autowired
    private lateinit var em: EntityManager

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var mockMvc: MockMvc

    @MockitoSpyBean
    private lateinit var midtermRepository: KoejaksonValiarviointiRepository

    private lateinit var sailytettavaKayttaja: Kayttaja
    private lateinit var poistettavaKayttaja: Kayttaja
    private lateinit var paakayttaja: Kayttaja
    private lateinit var tool: Arviointityokalu
    private lateinit var token: VerificationToken
    private val auditLogger = LoggerFactory.getLogger(AuditLoggingWrapper::class.java) as Logger
    private val auditEvents = ListAppender<ILoggingEvent>()

    @BeforeEach
    fun setupCommittedFixture() {
        transactionTemplate.executeWithoutResult {
            sailytettavaKayttaja = luoKayttaja(ERIKOISTUVA_LAAKARI)
            poistettavaKayttaja = luoKayttaja(KOULUTTAJA)
            paakayttaja = luoKayttaja(TEKNINEN_PAAKAYTTAJA)
            token = VerificationToken(user = poistettavaKayttaja.user).also { verificationToken -> em.persist(verificationToken) }
            tool = Arviointityokalu(
                kayttaja = poistettavaKayttaja,
                nimi = "Tool belonging to the source account",
                tila = ArviointityokalunTila.JULKAISTU,
                luontiaika = Instant.parse("2025-01-15T10:00:00Z"),
                muokkausaika = Instant.parse("2025-01-16T11:00:00Z")
            ).also { evaluationTool -> em.persist(evaluationTool) }
        }
        TestSecurityContextHolder.getContext().authentication = Saml2Authentication(
            testSamlPrincipal(paakayttaja.user!!.id, emptyMap()),
            "test",
            listOf(SimpleGrantedAuthority(TEKNINEN_PAAKAYTTAJA))
        )
        auditEvents.start()
        auditLogger.addAppender(auditEvents)
    }

    @AfterEach
    fun cleanupCommittedFixture() {
        auditLogger.detachAppender(auditEvents)
        auditEvents.stop()
        transactionTemplate.executeWithoutResult {
            em.find(Arviointityokalu::class.java, tool.id)?.let { evaluationTool -> em.remove(evaluationTool) }
            em.find(VerificationToken::class.java, token.id)?.let { verificationToken -> em.remove(verificationToken) }
            em.flush()
            listOf(poistettavaKayttaja, sailytettavaKayttaja, paakayttaja).forEach { account ->
                em.find(Kayttaja::class.java, account.id)?.let { em.remove(it) }
            }
            em.flush()
            listOf(poistettavaKayttaja, sailytettavaKayttaja, paakayttaja).forEach { account ->
                em.find(User::class.java, account.user!!.id)?.let { em.remove(it) }
            }
        }
        TestSecurityContextHolder.clearContext()
    }

    @Test
    fun shouldCommitTheMergeAndMakeItVisibleInANewTransaction() {
        yhdistaKayttajatilit("committed.merge@example.com")
            .andExpect(status().isOk)
            .andExpect(jsonPath("$[*].onnistui").value(Matchers.everyItem(Matchers.equalTo(true))))

        transactionTemplate.executeWithoutResult {
            assertThat(em.find(Kayttaja::class.java, poistettavaKayttaja.id)).isNull()
            assertThat(em.find(User::class.java, poistettavaKayttaja.user!!.id)).isNull()
            assertThat(em.find(VerificationToken::class.java, token.id)).isNull()
            val saved = em.find(User::class.java, sailytettavaKayttaja.user!!.id)
            assertThat(saved.email).isEqualTo("committed.merge@example.com")
            assertThat(saved.authorities.map { authority -> authority.name }).containsExactlyInAnyOrder(ERIKOISTUVA_LAAKARI, KOULUTTAJA)
            assertThat(em.find(Arviointityokalu::class.java, tool.id).kayttaja?.id).isEqualTo(sailytettavaKayttaja.id)
        }
        assertThat(yhdistamisenAuditViestit()).containsExactly(
            "Käyttäjätilit yhdistetty: yhdistäjä ${paakayttaja.user!!.id}, säilytetty ${sailytettavaKayttaja.id}, poistettu ${poistettavaKayttaja.id}"
        )
    }

    @Test
    fun shouldRollBackDeletedAccountsAndTransferredReferencesWhenTheFinalEmailWriteFails() {
        // DTO validation accepts this value. The User column/validation rejects it at flush/commit,
        // after the service has transferred references and explicitly flushed the source deletion.
        yhdistaKayttajatilit("a".repeat(255) + "@example.com")
            .andExpect(status().is5xxServerError)

        varmistaEttaAlkuperaisetTilitSailyivat()
        assertThat(yhdistamisenAuditViestit()).isEmpty()
    }

    @ParameterizedTest
    @CsvSource(
        "$TEKNINEN_PAAKAYTTAJA, true", "$TEKNINEN_PAAKAYTTAJA, false",
        "$OPINTOHALLINNON_VIRKAILIJA, true", "$OPINTOHALLINNON_VIRKAILIJA, false",
        "$VASTUUHENKILO, true", "$VASTUUHENKILO, false",
        "$ADMIN, true", "$ADMIN, false"
    )
    fun yhdistaminenEstetaanJosJommallakummallaTilillaOnSuojattuRooli(rooli: String, sailytettavallaTililla: Boolean) {
        val suojatunTilinId = (if (sailytettavallaTililla) sailytettavaKayttaja else poistettavaKayttaja).user!!.id
        transactionTemplate.executeWithoutResult {
            em.find(User::class.java, suojatunTilinId).authorities.add(Authority(rooli))
        }

        yhdistaKayttajatilit("protected.merge@example.com")
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.message").value("error.invalidauthorities"))

        varmistaEttaAlkuperaisetTilitSailyivat(
            sailytettavanTilinLisaarooli = rooli.takeIf { sailytettavallaTililla },
            poistettavanTilinLisaarooli = rooli.takeUnless { sailytettavallaTililla }
        )
        assertThat(yhdistamisenAuditViestit()).isEmpty()
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun yhdistaminenEstetaanJosSahkopostiOnToisenTilinKaytossa(eriKirjainkoko: Boolean) {
        val olemassaOlevaSahkoposti = paakayttaja.user!!.email!!
        yhdistaKayttajatilit(if (eriKirjainkoko) olemassaOlevaSahkoposti.uppercase() else olemassaOlevaSahkoposti)
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.message").value("error.dataillegal.samalla-sahkopostilla-loytyy-jo-toinen-kayttaja"))

        varmistaEttaAlkuperaisetTilitSailyivat()
        assertThat(yhdistamisenAuditViestit()).isEmpty()
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun yhdistamisessaVoiKayttaaKummanTahansaTilinSahkopostia(kaytaPoistettavanTilinSahkopostia: Boolean) {
        val sahkoposti = (if (kaytaPoistettavanTilinSahkopostia) poistettavaKayttaja else sailytettavaKayttaja).user!!.email!!
        yhdistaKayttajatilit(sahkoposti).andExpect(status().isOk)

        transactionTemplate.executeWithoutResult {
            assertThat(em.find(User::class.java, sailytettavaKayttaja.user!!.id).email).isEqualTo(sahkoposti)
            assertThat(em.find(User::class.java, poistettavaKayttaja.user!!.id)).isNull()
        }
    }

    @Test
    fun shouldStopTheMergeInsteadOfReturningSuccessWhenAnIntermediateStepFails() {
        // A failure without a database rollback-only marker used to be swallowed, allowing
        // deletion and later steps to continue. The repository otherwise remains real.
        doThrow(IllegalStateException("Simulated failure while loading midterm assessments"))
            .`when`(midtermRepository)
            .findAllByLahikouluttajaIdOrLahiesimiesId(poistettavaKayttaja.id!!, poistettavaKayttaja.id!!)

        yhdistaKayttajatilit("failed.merge@example.com")
            .andExpect(status().is5xxServerError)

        varmistaEttaAlkuperaisetTilitSailyivat()
    }

    private fun varmistaEttaAlkuperaisetTilitSailyivat(sailytettavanTilinLisaarooli: String? = null, poistettavanTilinLisaarooli: String? = null) {
        transactionTemplate.executeWithoutResult {
            assertThat(em.find(Kayttaja::class.java, poistettavaKayttaja.id)).isNotNull
            val tallennettuPoistettava = em.find(User::class.java, poistettavaKayttaja.user!!.id)
            assertThat(tallennettuPoistettava.email).isEqualTo(poistettavaKayttaja.user!!.email)
            assertThat(tallennettuPoistettava.authorities.map { authority -> authority.name })
                .containsExactlyInAnyOrderElementsOf(listOfNotNull(KOULUTTAJA, poistettavanTilinLisaarooli))
            val tallennettuSailytettava = em.find(User::class.java, sailytettavaKayttaja.user!!.id)
            assertThat(tallennettuSailytettava.email).isEqualTo(sailytettavaKayttaja.user!!.email)
            assertThat(tallennettuSailytettava.authorities.map { authority -> authority.name })
                .containsExactlyInAnyOrderElementsOf(listOfNotNull(ERIKOISTUVA_LAAKARI, sailytettavanTilinLisaarooli))
            assertThat(em.find(VerificationToken::class.java, token.id).user?.id).isEqualTo(poistettavaKayttaja.user!!.id)
            val savedTool = em.find(Arviointityokalu::class.java, tool.id)
            assertThat(savedTool.kayttaja?.id).isEqualTo(poistettavaKayttaja.id)
            assertThat(savedTool.nimi).isEqualTo(tool.nimi)
            assertThat(savedTool.muokkausaika).isEqualTo(tool.muokkausaika)
        }
    }

    private fun yhdistamisenAuditViestit() = auditEvents.list.map { it.formattedMessage }
        .filter { it.startsWith("Käyttäjätilit yhdistetty:") }

    private fun yhdistaKayttajatilit(sahkoposti: String) = mockMvc.perform(
        patch("/api/tekninen-paakayttaja/yhdista-kayttajatilit")
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(convertObjectToJsonBytes(KayttajienYhdistaminenDTO(sailytettavaKayttaja.id, poistettavaKayttaja.id, sahkoposti)))
    )

    private fun luoKayttaja(rooli: String): Kayttaja {
        val user = KayttajaResourceWithMockUserIT.createEntity(authority = Authority(rooli)).apply {
            activeAuthority = Authority(rooli)
        }
        em.persist(user)
        return KayttajaHelper.createEntity(em, user).also { em.persist(it) }
    }
}
