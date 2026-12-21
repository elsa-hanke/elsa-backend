package fi.elsapalvelu.elsa.web.rest.virkailija

import fi.elsapalvelu.elsa.ElsaBackendApp
import fi.elsapalvelu.elsa.config.YEK_ERIKOISALA_ID
import fi.elsapalvelu.elsa.domain.kayttaja.Asiakirja
import fi.elsapalvelu.elsa.domain.kayttaja.AsiakirjaData
import fi.elsapalvelu.elsa.domain.kayttaja.Authority
import fi.elsapalvelu.elsa.domain.kayttaja.ErikoistuvaLaakari
import fi.elsapalvelu.elsa.domain.kayttaja.Kayttaja
import fi.elsapalvelu.elsa.domain.kayttaja.KayttajaYliopistoErikoisala
import fi.elsapalvelu.elsa.domain.kayttaja.Opintooikeus
import fi.elsapalvelu.elsa.domain.koulutus.Opintoopas
import fi.elsapalvelu.elsa.domain.perustiedot.VastuuhenkilonTehtavatyyppi
import fi.elsapalvelu.elsa.domain.perustiedot.VastuuhenkilonTehtavatyyppiEnum
import fi.elsapalvelu.elsa.domain.perustiedot.Yliopisto
import fi.elsapalvelu.elsa.domain.perustiedot.YliopistoEnum
import fi.elsapalvelu.elsa.domain.valmistuminen.Valmistumispyynto
import fi.elsapalvelu.elsa.domain.valmistuminen.ValmistumispyynnonTarkistus
import fi.elsapalvelu.elsa.repository.valmistuminen.ValmistumispyyntoRepository
import fi.elsapalvelu.elsa.security.OPINTOHALLINNON_VIRKAILIJA
import fi.elsapalvelu.elsa.security.VASTUUHENKILO
import fi.elsapalvelu.elsa.security.testSamlPrincipal
import fi.elsapalvelu.elsa.service.mapper.valmistuminen.ValmistumispyynnonTarkistusMapper
import fi.elsapalvelu.elsa.web.rest.ResourceIntegrationTestBase
import fi.elsapalvelu.elsa.web.rest.common.KayttajaResourceWithMockUserIT
import fi.elsapalvelu.elsa.web.rest.findAll
import fi.elsapalvelu.elsa.web.rest.helpers.AsiakirjaHelper
import fi.elsapalvelu.elsa.web.rest.helpers.KayttajaHelper
import fi.elsapalvelu.elsa.web.rest.helpers.OpintooikeusHelper
import fi.elsapalvelu.elsa.web.rest.helpers.ValmistumispyyntoHelper
import fi.elsapalvelu.elsa.web.rest.helpers.YliopistoHelper
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.mock.web.MockMultipartFile
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.saml2.provider.service.authentication.Saml2Authentication
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

private const val ENDPOINT_BASE_URL = "/api/virkailija"
private const val TARKISTUS_ENDPOINT = "/valmistumispyynnon-tarkistus"

@SpringBootTest(classes = [ElsaBackendApp::class])
@Transactional
class VirkailijaValmistumispyyntoRegressionIT : ResourceIntegrationTestBase() {

    @Autowired
    private lateinit var valmistumispyyntoRepository: ValmistumispyyntoRepository

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    @MockitoSpyBean
    private lateinit var tarkistusMapper: ValmistumispyynnonTarkistusMapper

    private lateinit var opintooikeus: Opintooikeus
    private lateinit var erikoistuvaLaakari: ErikoistuvaLaakari

    @Test
    fun updateValmistumispyynnonTarkistusUpdatesLicensingInformation() {
        initOfficer()
        val valmistumispyynto = ValmistumispyyntoHelper
            .createValmistumispyyntoOdottaaVirkailijanTarkastusta(
                opintooikeus,
                vastuuhenkilo
            )
        em.persist(valmistumispyynto)
        val licensingDate = LocalDate.of(2020, 2, 3)
        val certificateData = javaClass.getResourceAsStream("/fixtures/valid.pdf")!!.readBytes()
        val certificate = MockMultipartFile(
            "laillistamistodistus",
            "laillistamistodistus.pdf",
            MediaType.APPLICATION_PDF_VALUE,
            certificateData
        )

        testMockMvc.perform(
            multipart(
                "$ENDPOINT_BASE_URL$TARKISTUS_ENDPOINT/{id}",
                valmistumispyynto.id
            )
                .file(certificate)
                .param("laillistamispaiva", licensingDate.toString())
                .param("keskenerainen", "true")
                .with { it.method = "PUT"; it }
                .with(csrf())
        ).andExpect(status().isOk)

        em.flush()
        em.clear()
        val updated = em.find(ErikoistuvaLaakari::class.java, erikoistuvaLaakari.id)
        assertThat(updated.laillistamispaiva).isEqualTo(licensingDate)
        assertThat(updated.laillistamispaivanLiitetiedostonNimi)
            .isEqualTo("laillistamistodistus.pdf")
        assertThat(updated.laillistamispaivanLiitetiedostonTyyppi)
            .isEqualTo(MediaType.APPLICATION_PDF_VALUE)
        assertThat(updated.laillistamistodistus?.data).isEqualTo(certificateData)
    }

    @Test
    fun ackYekValmistumispyynnonTarkistusSendsRequestToFinalApproval() {
        initOfficer(yek = true)
        val valmistumispyynto = Valmistumispyynto(
            opintooikeus = opintooikeus,
            erikoistujanKuittausaika = LocalDate.now()
        )
        em.persist(valmistumispyynto)

        testMockMvc.perform(
            multipart(
                "$ENDPOINT_BASE_URL$TARKISTUS_ENDPOINT/{id}",
                valmistumispyynto.id
            )
                .param("keskenerainen", "false")
                .param("virkailijanYhteenveto", "YEK-tarkistus valmis")
                .with { it.method = "PUT"; it }
                .with(csrf())
        )
            .andExpect(status().isOk)
            .andExpect(
                jsonPath("$.valmistumispyynto.virkailijanKuittausaika")
                    .value(LocalDate.now().toString())
            )

        em.flush()
        em.clear()
        val updated = valmistumispyyntoRepository.findById(valmistumispyynto.id!!).orElseThrow()
        assertThat(updated.virkailija?.id).isEqualTo(virkailija.id)
        assertThat(updated.virkailijanKuittausaika).isEqualTo(LocalDate.now())
        assertThat(updated.opintooikeus?.erikoisala?.id).isEqualTo(YEK_ERIKOISALA_ID)
        assertThat(updated.valmistumispyynnonTarkistus?.virkailijanYhteenveto)
            .isEqualTo("YEK-tarkistus valmis")
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun concurrentPutsUseTheReviewAndStatusSavedByTheFirstRequest(firstIsDraft: Boolean) {
        val id = requireNotNull(transactionTemplate.execute {
            val yliopisto = YliopistoHelper.createReferenceData(em, YliopistoEnum.TAMPEREEN_YLIOPISTO)
            initOfficer(traineeUniversity = yliopisto)
            val pyynto = ValmistumispyyntoHelper
                .createValmistumispyyntoOdottaaVirkailijanTarkastusta(opintooikeus, vastuuhenkilo)
            em.persist(pyynto)
            pyynto.id
        })
        val firstBackend = CompletableFuture<Int>()
        val releaseFirst = CountDownLatch(1)
        val firstSummary = "Ensimmäinen tarkistus"
        val secondSummary = "Toinen tarkistus"
        val executor = Executors.newFixedThreadPool(2)
        try {
            doAnswer { invocation ->
                val tarkistus = invocation.getArgument<ValmistumispyynnonTarkistus>(0)
                if (tarkistus.valmistumispyynto?.id == id && tarkistus.virkailijanYhteenveto == firstSummary) {
                    firstBackend.complete(jdbc.queryForObject("select pg_backend_pid()", Int::class.java)!!)
                    check(releaseFirst.await(30, TimeUnit.SECONDS))
                }
                invocation.callRealMethod()
            }.whenever(tarkistusMapper).toDto(any<ValmistumispyynnonTarkistus>())

            val first = executor.submit<Int> { putReview(id, firstIsDraft, firstSummary).status }
            val firstPid = firstBackend.get(15, TimeUnit.SECONDS)
            val second = executor.submit<MockHttpServletResponse> { putReview(id, true, secondSummary) }

            await().atMost(Duration.ofSeconds(10)).until {
                jdbc.queryForObject(
                    "select exists (select 1 from pg_locks where not granted and ? = any(pg_blocking_pids(pid)))",
                    Boolean::class.java,
                    firstPid
                ) == true
            }
            releaseFirst.countDown()

            assertThat(first.get(15, TimeUnit.SECONDS)).isEqualTo(200)
            val secondResponse = second.get(15, TimeUnit.SECONDS)
            assertThat(secondResponse.status).isEqualTo(if (firstIsDraft) 200 else 400)
            if (!firstIsDraft) {
                assertThat(objectMapper.readTree(secondResponse.contentAsString).path("message").asText())
                    .isEqualTo("error.dataillegal.valmistumispyynto-ei-ole-muokattavissa")
            }
            transactionTemplate.executeWithoutResult {
                val saved = valmistumispyyntoRepository.findById(id).orElseThrow()
                assertThat(saved.valmistumispyynnonTarkistus?.virkailijanYhteenveto)
                    .isEqualTo(if (firstIsDraft) secondSummary else firstSummary)
                assertThat(saved.virkailijanKuittausaika)
                    .isEqualTo(if (firstIsDraft) null else LocalDate.now())
            }
        } finally {
            releaseFirst.countDown()
            executor.shutdown()
            try {
                check(executor.awaitTermination(15, TimeUnit.SECONDS))
            } finally {
                deleteCommittedFixture(id)
            }
        }
    }

    private fun putReview(id: Long, draft: Boolean, summary: String) = testMockMvc.perform(
        multipart("$ENDPOINT_BASE_URL$TARKISTUS_ENDPOINT/{id}", id)
            .param("keskenerainen", draft.toString())
            .param("virkailijanYhteenveto", summary)
            .with { it.method = "PUT"; it }
            .with(csrf())
            .with(authentication(Saml2Authentication(
                testSamlPrincipal(requireNotNull(virkailija.user?.id), emptyMap()),
                "test",
                listOf(SimpleGrantedAuthority(OPINTOHALLINNON_VIRKAILIJA))
            )))
    ).andReturn().response

    private fun deleteCommittedFixture(id: Long) {
        transactionTemplate.executeWithoutResult {
            val laakari = em.find(ErikoistuvaLaakari::class.java, erikoistuvaLaakari.id)
            val oikeus = em.find(Opintooikeus::class.java, opintooikeus.id)
            val opas = em.find(Opintoopas::class.java, opintooikeus.opintoopas?.id)
            val yliopistoId = oikeus.yliopisto?.id
            em.remove(em.find(Valmistumispyynto::class.java, id))
            em.remove(oikeus)
            em.remove(laakari)
            em.remove(opas)
            listOf(virkailija, vastuuhenkilo, erikoistuvaLaakari.kayttaja!!).forEach { fixtureUser ->
                val kayttaja = em.find(Kayttaja::class.java, fixtureUser.id)
                val user = requireNotNull(kayttaja.user)
                em.remove(kayttaja)
                em.remove(user)
            }
            em.flush()
            jdbc.update("delete from yliopisto where id = ?", yliopistoId)
        }
    }

    @Test
    fun getValmistumispyynnonAsiakirjaReturnsDocumentForOfficerFromSameUniversity() {
        initOfficer()
        val asiakirja = persistAsiakirja()
        val valmistumispyynto = ValmistumispyyntoHelper
            .createValmistumispyyntoOdottaaVirkailijanTarkastusta(
                opintooikeus,
                vastuuhenkilo
            )
            .apply { yhteenvetoAsiakirja = asiakirja }
        em.persist(valmistumispyynto)
        em.flush()

        testMockMvc.perform(
            get(
                "$ENDPOINT_BASE_URL/valmistumispyynto/{valmistumispyyntoId}/asiakirja/{asiakirjaId}",
                valmistumispyynto.id,
                asiakirja.id
            )
        )
            .andExpect(status().isOk)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PDF_VALUE))
            .andExpect(content().bytes(AsiakirjaHelper.ASIAKIRJA_PDF_DATA))
    }

    @Test
    fun getValmistumispyynnonAsiakirjaReturnsNotFoundForOfficerFromDifferentUniversity() {
        initOfficer(Yliopisto(nimi = YliopistoEnum.TURUN_YLIOPISTO))
        val asiakirja = persistAsiakirja()
        val valmistumispyynto = ValmistumispyyntoHelper
            .createValmistumispyyntoOdottaaVirkailijanTarkastusta(
                opintooikeus,
                vastuuhenkilo
            )
            .apply { yhteenvetoAsiakirja = asiakirja }
        em.persist(valmistumispyynto)
        em.flush()

        testMockMvc.perform(
            get(
                "$ENDPOINT_BASE_URL/valmistumispyynto/{valmistumispyyntoId}/asiakirja/{asiakirjaId}",
                valmistumispyynto.id,
                asiakirja.id
            )
        ).andExpect(status().isNotFound)
    }

    private fun initOfficer(
        officerUniversity: Yliopisto? = null,
        yek: Boolean = false,
        traineeUniversity: Yliopisto? = null
    ) {
        val officerUser = KayttajaResourceWithMockUserIT.createEntity(
            authority = Authority(OPINTOHALLINNON_VIRKAILIJA)
        )
        em.persist(officerUser)
        setSecurityContext(requireNotNull(officerUser.id), OPINTOHALLINNON_VIRKAILIJA)

        erikoistuvaLaakari = initErikoistuvaLaakari(yliopisto = traineeUniversity)
        opintooikeus = if (yek) {
            OpintooikeusHelper.addOpintooikeusForYekKoulutettava(em, erikoistuvaLaakari)
                .also {
                    OpintooikeusHelper.setOpintooikeusKaytossa(erikoistuvaLaakari, it)
                }
        } else {
            erikoistuvaLaakari.getOpintooikeusKaytossa()!!
        }

        vastuuhenkilo = if (yek) {
            createReviewer(VastuuhenkilonTehtavatyyppiEnum.YEK_VALMISTUMINEN)
        } else {
            createReviewer(
                VastuuhenkilonTehtavatyyppiEnum.VALMISTUMISPYYNNON_OSAAMISEN_ARVIOINTI,
                VastuuhenkilonTehtavatyyppiEnum.VALMISTUMISPYYNNON_HYVAKSYNTA
            )
        }

        virkailija = KayttajaHelper.createEntity(em, officerUser)
        officerUniversity?.let { em.persist(it) }
        virkailija.yliopistot.add(officerUniversity ?: opintooikeus.yliopisto!!)
        em.persist(virkailija)
        em.flush()
    }

    private fun createReviewer(vararg roles: VastuuhenkilonTehtavatyyppiEnum) =
        KayttajaResourceWithMockUserIT.createEntity(authority = Authority(VASTUUHENKILO))
            .also { em.persist(it) }
            .let { user ->
                KayttajaHelper.createEntity(em, user).apply {
                    yliopistotAndErikoisalat.add(
                        KayttajaYliopistoErikoisala(
                            kayttaja = this,
                            yliopisto = opintooikeus.yliopisto,
                            erikoisala = opintooikeus.erikoisala,
                            vastuuhenkilonTehtavat = em.findAll(
                                VastuuhenkilonTehtavatyyppi::class
                            ).filter { it.nimi in roles }.toMutableSet()
                        )
                    )
                    em.persist(this)
                }
            }

    private fun persistAsiakirja(): Asiakirja {
        return Asiakirja(
            opintooikeus = opintooikeus,
            nimi = AsiakirjaHelper.ASIAKIRJA_PDF_NIMI,
            tyyppi = MediaType.APPLICATION_PDF_VALUE,
            lisattypvm = LocalDateTime.now(),
            asiakirjaData = AsiakirjaData(data = AsiakirjaHelper.ASIAKIRJA_PDF_DATA)
        ).also { em.persist(it) }
    }
}
