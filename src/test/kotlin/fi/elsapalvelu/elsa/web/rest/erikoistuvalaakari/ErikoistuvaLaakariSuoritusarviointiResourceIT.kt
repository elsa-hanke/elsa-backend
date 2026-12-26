package fi.elsapalvelu.elsa.web.rest.erikoistuvalaakari

import fi.elsapalvelu.elsa.web.rest.helpers.Testisuhteet
import fi.elsapalvelu.elsa.web.rest.helpers.ArvioitavanKokonaisuudenKategoriaHelper
import com.fasterxml.jackson.databind.ObjectMapper
import fi.elsapalvelu.elsa.ElsaBackendApp
import fi.elsapalvelu.elsa.domain.*
import fi.elsapalvelu.elsa.domain.koejakso.*
import fi.elsapalvelu.elsa.domain.tyoskentely.*
import fi.elsapalvelu.elsa.domain.arviointi.*
import fi.elsapalvelu.elsa.domain.suoritteet.*
import fi.elsapalvelu.elsa.domain.koulutus.*
import fi.elsapalvelu.elsa.domain.seuranta.*
import fi.elsapalvelu.elsa.domain.valmistuminen.*
import fi.elsapalvelu.elsa.domain.kayttaja.*
import fi.elsapalvelu.elsa.domain.perustiedot.*
import fi.elsapalvelu.elsa.repository.*
import fi.elsapalvelu.elsa.repository.koejakso.*
import fi.elsapalvelu.elsa.repository.tyoskentely.*
import fi.elsapalvelu.elsa.repository.arviointi.*
import fi.elsapalvelu.elsa.repository.suoritteet.*
import fi.elsapalvelu.elsa.repository.koulutus.*
import fi.elsapalvelu.elsa.repository.seuranta.*
import fi.elsapalvelu.elsa.repository.valmistuminen.*
import fi.elsapalvelu.elsa.repository.kayttaja.*
import fi.elsapalvelu.elsa.repository.perustiedot.*
import fi.elsapalvelu.elsa.security.ERIKOISTUVA_LAAKARI
import fi.elsapalvelu.elsa.service.mapper.arviointi.SuoritusarviointiMapper
import fi.elsapalvelu.elsa.web.rest.common.KayttajaResourceWithMockUserIT
import fi.elsapalvelu.elsa.web.rest.convertObjectToJsonBytes
import fi.elsapalvelu.elsa.web.rest.findAll
import fi.elsapalvelu.elsa.web.rest.helpers.*
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.MockitoAnnotations
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.security.core.authority.SimpleGrantedAuthority
import fi.elsapalvelu.elsa.security.testSamlPrincipal
import org.springframework.security.saml2.provider.service.authentication.Saml2Authentication
import org.springframework.security.test.context.TestSecurityContextHolder
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.*
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.ZoneId
import jakarta.persistence.EntityManager
import org.springframework.mock.web.MockMultipartFile
import java.io.File
import kotlin.test.assertNotNull

@AutoConfigureMockMvc
@SpringBootTest(classes = [ElsaBackendApp::class])
class ErikoistuvaLaakariSuoritusarviointiResourceIT {

    @Autowired
    private lateinit var suoritusarviointiRepository: SuoritusarviointiRepository

    @Autowired
    private lateinit var suoritusarviointiMapper: SuoritusarviointiMapper

    @Autowired
    private lateinit var erikoistuvaLaakariRepository: ErikoistuvaLaakariRepository

    @Autowired
    private lateinit var em: EntityManager

    @Autowired
    private lateinit var restSuoritusarviointiMockMvc: MockMvc

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    private lateinit var suoritusarviointi: Suoritusarviointi

    private lateinit var user: User

    private lateinit var tempFile: File

    @BeforeEach
    fun setup() {
        MockitoAnnotations.openMocks(this)

        val kategoria = ArvioitavanKokonaisuudenKategoriaHelper.createEntity(
            em, erikoisala = Testisuhteet.akuuttilaaketiede(em)
        ).also(em::persist)

        // Lisätään voimassaoleva EPA-osaamisalue ja päättymistä ei määritetty
        em.persist(ArvioitavaKokonaisuusHelper.createEntity(em, LocalDate.ofEpochDay(0L), null, kategoria = kategoria))
        // Lisätään voimassaoleva EPA-osaamisalue ja päättyminen määritetty
        em.persist(
            ArvioitavaKokonaisuusHelper.createEntity(
                em,
                LocalDate.ofEpochDay(0L),
                LocalDate.ofEpochDay(20L),
                kategoria = kategoria
            )
        )
        // Lisätään EPA-osaamisalue jonka voimassaolo ei ole alkanut vielä
        em.persist(
            ArvioitavaKokonaisuusHelper.createEntity(
                em,
                LocalDate.ofEpochDay(15L),
                LocalDate.ofEpochDay(20L),
                kategoria = kategoria
            )
        )
        // Lisätään EPA-osaamisalue, jonka voimassaolo on jo päättynyt
        em.persist(
            ArvioitavaKokonaisuusHelper.createEntity(
                em,
                LocalDate.ofEpochDay(0L),
                LocalDate.ofEpochDay(5L),
                kategoria = kategoria
            )
        )

        em.flush()
    }

    @Test
    @Transactional
    fun createSuoritusarviointi() {
        initTest()

        val databaseSizeBeforeCreate = suoritusarviointiRepository.findAll().size

        val suoritusarviointiDTO = suoritusarviointiMapper.toDto(suoritusarviointi).apply {
            arvioinninAntaja = null
        }
        restSuoritusarviointiMockMvc.perform(
            post("/api/erikoistuva-laakari/suoritusarvioinnit/arviointipyynto")
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(suoritusarviointiDTO))
                .with(csrf())
        ).andExpect(status().isCreated)

        val suoritusarviointiList = suoritusarviointiRepository.findAll()
        assertThat(suoritusarviointiList).hasSize(databaseSizeBeforeCreate + 1)
        val testSuoritusarviointi = suoritusarviointiList[suoritusarviointiList.size - 1]
        assertThat(testSuoritusarviointi.arvioinninAntaja?.id).isEqualTo(suoritusarviointiDTO.arvioinninAntajaId)
        assertThat(testSuoritusarviointi.tapahtumanAjankohta).isEqualTo(DEFAULT_TAPAHTUMAN_AJANKOHTA)
        assertThat(testSuoritusarviointi.arvioitavaTapahtuma).isEqualTo(DEFAULT_ARVIOITAVA_TAPAHTUMA)
        assertThat(testSuoritusarviointi.lisatiedot).isEqualTo(DEFAULT_LISATIEDOT)
    }

    @Test
    @Transactional
    fun updateSuoritusarviointi() {
        initTest()
        initMockFile()

        suoritusarviointiRepository.saveAndFlush(suoritusarviointi)

        val databaseSizeBeforeUpdate = suoritusarviointiRepository.findAll().size

        val id = suoritusarviointi.id
        assertNotNull(id)
        val updatedSuoritusarviointi = suoritusarviointiRepository.findById(id).get()
        em.detach(updatedSuoritusarviointi)
        updatedSuoritusarviointi.tapahtumanAjankohta = UPDATED_TAPAHTUMAN_AJANKOHTA
        updatedSuoritusarviointi.arvioitavaTapahtuma = UPDATED_ARVIOITAVA_TAPAHTUMA
        updatedSuoritusarviointi.pyynnonAika = UPDATED_PYYNNON_AIKA
        updatedSuoritusarviointi.lisatiedot = UPDATED_LISATIEDOT
        val suoritusarviointiDTO = suoritusarviointiMapper.toDto(updatedSuoritusarviointi)
        // Käytettyä arviointiasteikkoa ei voi päivittää.
        suoritusarviointiDTO.arviointiasteikko = null

        val updatedSuoritusarviointiJson = objectMapper.writeValueAsString(suoritusarviointiDTO)

        restSuoritusarviointiMockMvc.perform(
            multipart("/api/erikoistuva-laakari/suoritusarvioinnit")
                .file(
                    MockMultipartFile(
                    "arviointiFiles",
                    AsiakirjaHelper.ASIAKIRJA_PDF_NIMI,
                    AsiakirjaHelper.ASIAKIRJA_PDF_TYYPPI,
                    tempFile.readBytes())
                )
                .param("suoritusarviointiJson", updatedSuoritusarviointiJson)
                .with { it.method = "PUT"; it }
                .with(csrf())
        ).andExpect(status().isOk)

        val opintooikeus = em.findAll(Opintooikeus::class)[0]
        val suoritusarviointiList = suoritusarviointiRepository.findAll()
        assertThat(suoritusarviointiList).hasSize(databaseSizeBeforeUpdate)
        val testSuoritusarviointi = suoritusarviointiList[suoritusarviointiList.size - 1]
        assertThat(testSuoritusarviointi.tapahtumanAjankohta).isEqualTo(UPDATED_TAPAHTUMAN_AJANKOHTA)
        assertThat(testSuoritusarviointi.arvioitavaTapahtuma).isEqualTo(UPDATED_ARVIOITAVA_TAPAHTUMA)
        assertThat(testSuoritusarviointi.lisatiedot).isEqualTo(UPDATED_LISATIEDOT)
        assertThat(testSuoritusarviointi.arviointiasteikko).isEqualTo(opintooikeus.opintoopas?.arviointiasteikko)
    }

    @Test
    @Transactional
    fun updateSuoritusarviointiRejectsEmptyRichTextSelfAssessment() {
        initTest()
        val id = requireNotNull(suoritusarviointiRepository.saveAndFlush(suoritusarviointi).id)
        val dto = suoritusarviointiMapper.toDto(suoritusarviointi).apply {
            arviointiasteikko = null
            arvioitavaTapahtuma = UPDATED_ARVIOITAVA_TAPAHTUMA
            sanallinenItsearviointi = "<p>&nbsp;<br /></p>"
        }

        restSuoritusarviointiMockMvc.perform(
            multipart(HttpMethod.PUT, "/api/erikoistuva-laakari/suoritusarvioinnit")
                .param("suoritusarviointiJson", objectMapper.writeValueAsString(dto))
                .with(csrf())
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.message").value("error.dataillegal.sanallinen-arviointi-pakollinen"))

        em.clear()
        val stored = suoritusarviointiRepository.findById(id).orElseThrow()
        assertThat(stored.sanallinenItsearviointi).isNull()
        assertThat(stored.itsearviointiAika).isNull()
        assertThat(stored.arvioitavaTapahtuma).isEqualTo(DEFAULT_ARVIOITAVA_TAPAHTUMA)
    }

    @Test
    @Transactional
    fun getAllSuoritusarvioinnit() {
        initTest()

        suoritusarviointiRepository.saveAndFlush(suoritusarviointi)

        restSuoritusarviointiMockMvc.perform(get("/api/erikoistuva-laakari/suoritusarvioinnit"))
            .andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
    }

    @Test
    @Transactional
    fun getAllSuoritusarvioinnitShouldReturnOnlyForOpintooikeusKaytossa() {
        initTest()

        suoritusarviointiRepository.saveAndFlush(suoritusarviointi)

        val erikoistuvaLaakari = erikoistuvaLaakariRepository.findOneByKayttajaUserId(user.id!!)
        requireNotNull(erikoistuvaLaakari)
        val newOpintooikeus =
            OpintooikeusHelper.addOpintooikeusForErikoistuvaLaakari(em, erikoistuvaLaakari)
        OpintooikeusHelper.setOpintooikeusKaytossa(erikoistuvaLaakari, newOpintooikeus)

        val suoritusarviointiForAnotherOpintooikeus = createEntity(em)
        val tyoskentelyjakso = TyoskentelyjaksoHelper.createEntity(em, user)
        em.persist(tyoskentelyjakso)

        suoritusarviointiForAnotherOpintooikeus.tyoskentelyjakso = tyoskentelyjakso
        suoritusarviointiForAnotherOpintooikeus.arviointiasteikko =
            erikoistuvaLaakari.getOpintooikeusKaytossa()?.opintoopas?.arviointiasteikko

        em.persist(suoritusarviointiForAnotherOpintooikeus)

        restSuoritusarviointiMockMvc.perform(get("/api/erikoistuva-laakari/suoritusarvioinnit"))
            .andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$").value(Matchers.hasSize<Any>(1)))
            .andExpect(jsonPath("$[0].id").value(suoritusarviointiForAnotherOpintooikeus.id))
    }

    @Test
    @Transactional
    fun getSuoritusarviointi() {
        initTest()

        suoritusarviointiRepository.saveAndFlush(suoritusarviointi)

        val id = suoritusarviointi.id
        assertNotNull(id)

        val opintooikeus = em.findAll(Opintooikeus::class)[0]

        restSuoritusarviointiMockMvc.perform(
            get(
                "/api/erikoistuva-laakari/suoritusarvioinnit/{id}",
                id
            )
        )
            .andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$.id").value(suoritusarviointi.id!!))
            .andExpect(jsonPath("$.tapahtumanAjankohta").value(DEFAULT_TAPAHTUMAN_AJANKOHTA.toString()))
            .andExpect(jsonPath("$.arvioitavaTapahtuma").value(DEFAULT_ARVIOITAVA_TAPAHTUMA))
            .andExpect(jsonPath("$.pyynnonAika").value(DEFAULT_PYYNNON_AIKA.toString()))
            .andExpect(jsonPath("$.lisatiedot").value(DEFAULT_LISATIEDOT))
            .andExpect(jsonPath("$.arviointiasteikko.id").value(opintooikeus.opintoopas?.arviointiasteikko?.id))
    }

    @Test
    @Transactional
    fun deleteSuoritusarviointi() {
        initTest()

        suoritusarviointiRepository.saveAndFlush(suoritusarviointi)

        val databaseSizeBeforeDelete = suoritusarviointiRepository.findAll().size

        restSuoritusarviointiMockMvc.perform(
            delete("/api/erikoistuva-laakari/suoritusarvioinnit/{id}", suoritusarviointi.id)
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf())
        ).andExpect(status().isNoContent)

        val suoritusarviointiList = suoritusarviointiRepository.findAll()
        assertThat(suoritusarviointiList).hasSize(databaseSizeBeforeDelete - 1)
    }

    @Test
    @Transactional
    fun getSuoritusarvioinnitRajaimet() {
        initTest()

        restSuoritusarviointiMockMvc.perform(get("/api/erikoistuva-laakari/suoritusarvioinnit-rajaimet"))
            .andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$.tyoskentelyjaksot").value(Matchers.hasSize<Any>(1)))
            .andExpect(jsonPath("$.arvioitavatKokonaisuudet").value(Matchers.hasSize<Any>(2))) // 2 voimassaolevaa
            .andExpect(jsonPath("$.tapahtumat").value(Matchers.hasSize<Any>(0)))
            .andExpect(jsonPath("$.kouluttajatAndVastuuhenkilot").value(Matchers.hasSize<Any>(0)))
    }

    @Test
    @Transactional
    fun getArviointipyyntoForm() {
        initTest()

        restSuoritusarviointiMockMvc.perform(get("/api/erikoistuva-laakari/arviointipyynto-lomake"))
            .andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$.tyoskentelyjaksot").value(Matchers.hasSize<Any>(1)))
            .andExpect(jsonPath("$.kunnat").value(Matchers.hasSize<Any>(478)))
            .andExpect(jsonPath("$.erikoisalat").value(Matchers.hasSize<Any>(61)))
            .andExpect(
                jsonPath("$.arvioitavanKokonaisuudenKategoriat").value(
                    Matchers.hasSize<Any>(
                        1
                    )
                )
            )
            .andExpect(
                jsonPath("$.arvioitavanKokonaisuudenKategoriat.[0].arvioitavatKokonaisuudet").value(
                    Matchers.hasSize<Any>(
                        2
                    )
                )
            ) // 2 voimassaolevaa
            .andExpect(jsonPath("$.kouluttajatAndVastuuhenkilot").value(Matchers.hasSize<Any>(0)))
    }

    @Test
    @Transactional
    fun getArvioitavatKokonaisuudet() {
        initTest()

        restSuoritusarviointiMockMvc.perform(get("/api/erikoistuva-laakari/arvioitavatkokonaisuudet"))
            .andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$").value(Matchers.hasSize<Int>(2)))
    }

    fun initMockFile() {
        tempFile = File.createTempFile("file", "pdf")
        tempFile.writeBytes(AsiakirjaHelper.ASIAKIRJA_PDF_DATA)
        tempFile.deleteOnExit()
    }

    fun initTest() {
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

        suoritusarviointi = createEntity(em)

        // Lisätään pakollinen tieto
        val tyoskentelyjakso: Tyoskentelyjakso
        if (em.findAll(Tyoskentelyjakso::class).isEmpty()) {
            tyoskentelyjakso = TyoskentelyjaksoHelper.createEntity(em, user)
            em.persist(tyoskentelyjakso)
            em.flush()
        } else {
            tyoskentelyjakso = em.findAll(Tyoskentelyjakso::class)[0]
        }
        suoritusarviointi.tyoskentelyjakso = tyoskentelyjakso
        suoritusarviointi.arviointiasteikko =
            tyoskentelyjakso.opintooikeus?.opintoopas?.arviointiasteikko
    }

    companion object {

        private val DEFAULT_TAPAHTUMAN_AJANKOHTA: LocalDate = LocalDate.ofEpochDay(0L)
        private val UPDATED_TAPAHTUMAN_AJANKOHTA: LocalDate = LocalDate.now(ZoneId.systemDefault())

        private const val DEFAULT_ARVIOITAVA_TAPAHTUMA = "AAAAAAAAAA"
        private const val UPDATED_ARVIOITAVA_TAPAHTUMA = "BBBBBBBBBB"

        private val DEFAULT_PYYNNON_AIKA: LocalDate = LocalDate.ofEpochDay(0L)
        private val UPDATED_PYYNNON_AIKA: LocalDate = LocalDate.now(ZoneId.systemDefault())

        private const val DEFAULT_LISATIEDOT = "AAAAAAAAAA"
        private const val UPDATED_LISATIEDOT = "BBBBBBBBBB"

        @JvmStatic
        fun createEntity(em: EntityManager): Suoritusarviointi {
            val suoritusarviointi = Suoritusarviointi(
                tapahtumanAjankohta = DEFAULT_TAPAHTUMAN_AJANKOHTA,
                arvioitavaTapahtuma = DEFAULT_ARVIOITAVA_TAPAHTUMA,
                pyynnonAika = DEFAULT_PYYNNON_AIKA,
                lisatiedot = DEFAULT_LISATIEDOT
            )

            // Lisätään pakollinen tieto
            val kayttaja: Kayttaja
            if (em.findAll(Kayttaja::class).isEmpty()) {
                kayttaja = KayttajaHelper.createEntity(em)
                em.persist(kayttaja)
                em.flush()
            } else {
                kayttaja = em.findAll(Kayttaja::class)[0]
            }
            suoritusarviointi.arvioinninAntaja = kayttaja

            // Lisätään pakollinen tieto
            val arvioitavaKokonaisuus: ArvioitavaKokonaisuus
            if (em.findAll(ArvioitavaKokonaisuus::class).isEmpty()) {
                arvioitavaKokonaisuus = ArvioitavaKokonaisuusHelper.createEntity(em)
                em.persist(arvioitavaKokonaisuus)
                em.flush()
            } else {
                arvioitavaKokonaisuus = em.findAll(ArvioitavaKokonaisuus::class)[0]
            }
            val suoritusarvioinninArvioitavaKokonaisuus =
                SuoritusarvioinninArvioitavaKokonaisuus(arvioitavaKokonaisuus = arvioitavaKokonaisuus, suoritusarviointi = suoritusarviointi)
            suoritusarviointi.arvioitavatKokonaisuudet = mutableSetOf(suoritusarvioinninArvioitavaKokonaisuus)

            return suoritusarviointi
        }

        @JvmStatic
        fun createUpdatedEntity(em: EntityManager): Suoritusarviointi {
            val suoritusarviointi = Suoritusarviointi(
                tapahtumanAjankohta = UPDATED_TAPAHTUMAN_AJANKOHTA,
                arvioitavaTapahtuma = UPDATED_ARVIOITAVA_TAPAHTUMA,
                pyynnonAika = UPDATED_PYYNNON_AIKA,
                lisatiedot = UPDATED_LISATIEDOT
            )

            // Lisätään pakollinen tieto
            val kayttaja: Kayttaja
            if (em.findAll(Kayttaja::class).isEmpty()) {
                kayttaja = KayttajaHelper.createUpdatedEntity(em)
                em.persist(kayttaja)
                em.flush()
            } else {
                kayttaja = em.findAll(Kayttaja::class)[0]
            }
            suoritusarviointi.arvioinninAntaja = kayttaja

            // Lisätään pakollinen tieto
            val arvioitavaKokonaisuus: ArvioitavaKokonaisuus
            if (em.findAll(ArvioitavaKokonaisuus::class).isEmpty()) {
                arvioitavaKokonaisuus = ArvioitavaKokonaisuusHelper.createUpdatedEntity(em)
                em.persist(arvioitavaKokonaisuus)
                em.flush()
            } else {
                arvioitavaKokonaisuus = em.findAll(ArvioitavaKokonaisuus::class)[0]
            }
            val suoritusarvioinninArvioitavaKokonaisuus =
                SuoritusarvioinninArvioitavaKokonaisuus(arvioitavaKokonaisuus = arvioitavaKokonaisuus, suoritusarviointi = suoritusarviointi)
            suoritusarviointi.arvioitavatKokonaisuudet = mutableSetOf(suoritusarvioinninArvioitavaKokonaisuus)

            return suoritusarviointi
        }
    }
}
