package fi.elsapalvelu.elsa.web.rest.yekkoulutettava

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
import fi.elsapalvelu.elsa.domain.koulutus.KaytannonKoulutusTyyppi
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
import fi.elsapalvelu.elsa.security.VASTUUHENKILO
import fi.elsapalvelu.elsa.security.YEK_KOULUTETTAVA
import fi.elsapalvelu.elsa.service.dto.tyoskentely.TyoskentelyjaksoDTO
import fi.elsapalvelu.elsa.service.mapper.perustiedot.ErikoisalaMapper
import fi.elsapalvelu.elsa.service.mapper.perustiedot.KuntaMapper
import fi.elsapalvelu.elsa.service.mapper.tyoskentely.TyoskentelyjaksoMapper
import fi.elsapalvelu.elsa.web.rest.common.KayttajaResourceWithMockUserIT
import fi.elsapalvelu.elsa.web.rest.convertObjectToJsonBytes
import fi.elsapalvelu.elsa.web.rest.findAll
import fi.elsapalvelu.elsa.web.rest.helpers.*
import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers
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
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.*
import org.springframework.transaction.annotation.Transactional
import java.io.File
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

@AutoConfigureMockMvc
@SpringBootTest(classes = [ElsaBackendApp::class])
class YekKoulutettavaTyoskentelyjaksoResourceIT {

    @Autowired private lateinit var tyoskentelyjaksoRepository: TyoskentelyjaksoRepository
    @Autowired private lateinit var suoritusarviointiRepository: SuoritusarviointiRepository
    @Autowired private lateinit var keskeytysaikaRepository: KeskeytysaikaRepository
    @Autowired private lateinit var erikoistuvaLaakariRepository: ErikoistuvaLaakariRepository
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var kayttajaRepository: KayttajaRepository
    @Autowired private lateinit var kayttajaYliopistoErikoisalaRepository: KayttajaYliopistoErikoisalaRepository
    @Autowired private lateinit var opintooikeusRepository: OpintooikeusRepository
    @Autowired private lateinit var asiakirjaRepository: AsiakirjaRepository
    @Autowired private lateinit var tyoskentelyjaksoMapper: TyoskentelyjaksoMapper
    @Autowired private lateinit var kuntaMapper: KuntaMapper
    @Autowired private lateinit var erikoisalaMapper: ErikoisalaMapper
    @Autowired private lateinit var em: EntityManager
    @Autowired private lateinit var restTyoskentelyjaksoMockMvc: MockMvc
    @Autowired private lateinit var objectMapper: ObjectMapper

    private lateinit var tyoskentelyjakso: Tyoskentelyjakso
    private lateinit var keskeytysaika: Keskeytysaika
    private lateinit var tempFile1: File
    private lateinit var tempFile2: File
    private lateinit var mockMultipartFile1: MockMultipartFile
    private lateinit var mockMultipartFile2: MockMultipartFile
    private lateinit var user: User

    @BeforeEach
    fun setup() {
        MockitoAnnotations.openMocks(this)
        // Lisätään voimassaoleva poissaolon syy ja päättymistä ei määritetty
        em.persist(PoissaolonSyyHelper.createEntity(LocalDate.ofEpochDay(0L), null))
        // Lisätään voimassaoleva poissaolon syy ja päättyminen määritetty
        em.persist(PoissaolonSyyHelper.createEntity(LocalDate.ofEpochDay(0L), LocalDate.ofEpochDay(20L)))
        // Lisätään poissaolon syy, jonka voimassaolo ei ole alkanut vielä
        em.persist(PoissaolonSyyHelper.createEntity(LocalDate.ofEpochDay(15L), LocalDate.ofEpochDay(20L)))
        // Lisätään poissaolon syy, jonka voimassaolo on jo päättynyt
        em.persist(PoissaolonSyyHelper.createEntity(LocalDate.ofEpochDay(0L), LocalDate.ofEpochDay(5L)))
        em.flush()
    }

    @Test
    @Transactional
    fun createTyoskentelyjakso() {
        initTest()
        initMockFiles()

        val tyoskentelyjaksoTableSizeBeforeCreate = tyoskentelyjaksoRepository.findAll().size
        val tyoskentelyjaksoDTO = tyoskentelyjaksoMapper.toDto(tyoskentelyjakso)
        val tyoskentelyjaksoJson = objectMapper.writeValueAsString(tyoskentelyjaksoDTO)

        val response = restTyoskentelyjaksoMockMvc.perform(multipart("/api/yek-koulutettava/tyoskentelyjaksot").file(mockMultipartFile1).file(mockMultipartFile2)
                .param("tyoskentelyjaksoJson", tyoskentelyjaksoJson).with(csrf())).andExpect(status().isCreated).andReturn().response
        val createdId = requireNotNull(objectMapper.readTree(response.contentAsString).get("id")).asLong()

        val kirjautunutErikoistuvaLaakari = erikoistuvaLaakariRepository.findOneByKayttajaUserId(user.id!!)
        requireNotNull(kirjautunutErikoistuvaLaakari)

        val defaultTyoskentelypaikka = TyoskentelypaikkaHelper.createEntity(em)
        val tyoskentelyjaksoList = tyoskentelyjaksoRepository.findAll()
        assertThat(tyoskentelyjaksoList).hasSize(tyoskentelyjaksoTableSizeBeforeCreate + 1)
        val testTyoskentelyjakso = tyoskentelyjaksoRepository.findById(createdId).orElseThrow()
        assertThat(testTyoskentelyjakso.opintooikeus?.id).isEqualTo(kirjautunutErikoistuvaLaakari.getOpintooikeusKaytossa()?.id)
        assertThat(testTyoskentelyjakso.tyoskentelypaikka?.nimi).isEqualTo(defaultTyoskentelypaikka.nimi)
        assertThat(testTyoskentelyjakso.tyoskentelypaikka?.tyyppi).isEqualTo(defaultTyoskentelypaikka.tyyppi)
        assertThat(testTyoskentelyjakso.tyoskentelypaikka?.muuTyyppi).isNull()
        assertThat(testTyoskentelyjakso.tyoskentelypaikka?.kunta).isEqualTo(defaultTyoskentelypaikka.kunta)
        assertThat(testTyoskentelyjakso.alkamispaiva).isEqualTo(YekKoulutettavaTyoskentelyjaksoHelper.DEFAULT_ALKAMISPAIVA)
        assertThat(testTyoskentelyjakso.paattymispaiva).isEqualTo(YekKoulutettavaTyoskentelyjaksoHelper.DEFAULT_PAATTYMISPAIVA)
        assertThat(testTyoskentelyjakso.osaaikaprosentti).isEqualTo(YekKoulutettavaTyoskentelyjaksoHelper.DEFAULT_OSAAIKAPROSENTTI)
        assertThat(testTyoskentelyjakso.kaytannonKoulutus).isEqualTo(YekKoulutettavaTyoskentelyjaksoHelper.DEFAULT_KAYTANNON_KOULUTUS)
        assertThat(testTyoskentelyjakso.omaaErikoisalaaTukeva).isNull()
        assertThat(testTyoskentelyjakso.hyvaksyttyAiempaanErikoisalaan).isEqualTo(YekKoulutettavaTyoskentelyjaksoHelper.DEFAULT_HYVAKSYTTY_AIEMPAAN_ERIKOISALAAN)
        val asiakirjaList = testTyoskentelyjakso.asiakirjat
        assertThat(asiakirjaList).hasSize(2)

        val testAsiakirja = asiakirjaList.first()
        assertThat(testAsiakirja.id).isNotNull
        assertThat(testAsiakirja.nimi).isEqualTo(AsiakirjaHelper.ASIAKIRJA_PDF_NIMI)
        assertThat(testAsiakirja.lisattypvm?.toLocalDate()).isEqualTo(LocalDate.now())
        assertThat(testAsiakirja.tyyppi).isEqualTo(AsiakirjaHelper.ASIAKIRJA_PDF_TYYPPI)
        assertThat(testAsiakirja.asiakirjaData?.data).isEqualTo(AsiakirjaHelper.ASIAKIRJA_PDF_DATA)

        val testAsiakirja2 = asiakirjaList.last()
        assertThat(testAsiakirja2.id).isNotNull
        assertThat(testAsiakirja2.nimi).isEqualTo(AsiakirjaHelper.ASIAKIRJA_PNG_NIMI)
        assertThat(testAsiakirja2.lisattypvm?.toLocalDate()).isEqualTo(LocalDate.now())
        assertThat(testAsiakirja2.tyyppi).isEqualTo(AsiakirjaHelper.ASIAKIRJA_PNG_TYYPPI)
        assertThat(testAsiakirja2.asiakirjaData?.data).isEqualTo(AsiakirjaHelper.ASIAKIRJA_PNG_DATA)
    }

    @Test
    @Transactional
    fun createTyoskentelyjaksoWithExistingId() {
        initTest()

        val tyoskentelyjaksoTableSizeBeforeCreate = tyoskentelyjaksoRepository.findAll().size
        tyoskentelyjakso.id = 1L
        val tyoskentelyjaksoDTO = tyoskentelyjaksoMapper.toDto(tyoskentelyjakso)
        val tyoskentelyjaksoJson = objectMapper.writeValueAsString(tyoskentelyjaksoDTO)
        restTyoskentelyjaksoMockMvc.perform(multipart("/api/yek-koulutettava/tyoskentelyjaksot").param("tyoskentelyjaksoJson", tyoskentelyjaksoJson)
                .with(csrf())).andExpect(status().isBadRequest)

        val tyoskentelyjaksoList = tyoskentelyjaksoRepository.findAll()
        assertThat(tyoskentelyjaksoList).hasSize(tyoskentelyjaksoTableSizeBeforeCreate)
    }

    @Test
    @Transactional
    fun createTyoskentelyjaksoWithExistingTyoskentelypaikkaId() {
        initTest()

        val tyoskentelyjaksoTableSizeBeforeCreate = tyoskentelyjaksoRepository.findAll().size
        tyoskentelyjakso.tyoskentelypaikka!!.id = 1L
        val tyoskentelyjaksoDTO = tyoskentelyjaksoMapper.toDto(tyoskentelyjakso)
        val tyoskentelyjaksoJson = objectMapper.writeValueAsString(tyoskentelyjaksoDTO)

        restTyoskentelyjaksoMockMvc.perform(multipart("/api/yek-koulutettava/tyoskentelyjaksot").param("tyoskentelyjaksoJson", tyoskentelyjaksoJson)
                .with(csrf())).andExpect(status().isBadRequest)

        val tyoskentelyjaksoList = tyoskentelyjaksoRepository.findAll()
        assertThat(tyoskentelyjaksoList).hasSize(tyoskentelyjaksoTableSizeBeforeCreate)
    }

    @Test
    @Transactional
    fun createTyoskentelyjaksoWithInvalidDates() {
        initTest()

        val tyoskentelyjaksoTableSizeBeforeCreate = tyoskentelyjaksoRepository.findAll().size
        tyoskentelyjakso.alkamispaiva = LocalDate.of(2020, 1, 25)
        tyoskentelyjakso.paattymispaiva = LocalDate.of(2020, 1, 5)
        val tyoskentelyjaksoDTO = tyoskentelyjaksoMapper.toDto(tyoskentelyjakso)
        val tyoskentelyjaksoJson = objectMapper.writeValueAsString(tyoskentelyjaksoDTO)

        restTyoskentelyjaksoMockMvc.perform(multipart("/api/yek-koulutettava/tyoskentelyjaksot").param("tyoskentelyjaksoJson", tyoskentelyjaksoJson)
                .with(csrf())).andExpect(status().isBadRequest)

        val tyoskentelyjaksoList = tyoskentelyjaksoRepository.findAll()
        assertThat(tyoskentelyjaksoList).hasSize(tyoskentelyjaksoTableSizeBeforeCreate)
    }

    @Test
    @Transactional
    fun getTyoskentelyjakso() {
        initTest()

        tyoskentelyjakso.asiakirjat.add(AsiakirjaHelper.createEntity(em, user, tyoskentelyjakso))
        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)
        val id = tyoskentelyjakso.id
        assertNotNull(id)

        restTyoskentelyjaksoMockMvc.perform(get("/api/yek-koulutettava/tyoskentelyjaksot/{id}", id)).andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE)).andExpect(jsonPath("$.id").value(tyoskentelyjakso.id as Any))
            .andExpect(jsonPath("$.alkamispaiva").value(YekKoulutettavaTyoskentelyjaksoHelper.DEFAULT_ALKAMISPAIVA.toString()))
            .andExpect(jsonPath("$.paattymispaiva").value(YekKoulutettavaTyoskentelyjaksoHelper.DEFAULT_PAATTYMISPAIVA.toString()))
            .andExpect(jsonPath("$.osaaikaprosentti").value(YekKoulutettavaTyoskentelyjaksoHelper.DEFAULT_OSAAIKAPROSENTTI))
            .andExpect(jsonPath("$.kaytannonKoulutus").value(YekKoulutettavaTyoskentelyjaksoHelper.DEFAULT_KAYTANNON_KOULUTUS.toString()))
            .andExpect(jsonPath("$.hyvaksyttyAiempaanErikoisalaan").value(YekKoulutettavaTyoskentelyjaksoHelper.DEFAULT_HYVAKSYTTY_AIEMPAAN_ERIKOISALAAN))
            .andExpect(jsonPath("$.asiakirjat").value(Matchers.hasSize<Any>(1))).andExpect(jsonPath("$.asiakirjat[0].id").exists())
            .andExpect(jsonPath("$.asiakirjat[0].nimi").value(AsiakirjaHelper.ASIAKIRJA_PDF_NIMI))
            .andExpect(jsonPath("$.asiakirjat[0].lisattypvm").value(Matchers.containsString(LocalDate.now().toString())))
            .andExpect(jsonPath("$.asiakirjat[0].tyyppi").value(AsiakirjaHelper.ASIAKIRJA_PDF_TYYPPI))
            .andExpect(jsonPath("$.asiakirjat[0].asiakirjaData.fileInputStream").doesNotExist()).andExpect(jsonPath("$.asiakirjat[0].asiakirjaData.fileSize").doesNotExist())
    }

    @Test
    @Transactional
    fun updateTyoskentelyjaksoWithoutSuoritusarvioinnit() {
        initTest()

        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)
        val tyoskentelyjaksoTableSizeBeforeUpdate = tyoskentelyjaksoRepository.findAll().size
        val id = tyoskentelyjakso.id
        assertNotNull(id)
        val existingTyoskentelyjakso = tyoskentelyjaksoRepository.findById(id).get()
        val updatedTyoskentelypaikka = TyoskentelypaikkaHelper.createUpdatedEntity(em)
        val omaaErikoisalaaTukeva = em.findAll(Erikoisala::class).first()

        val tyoskentelyjaksoDTO = tyoskentelyjaksoMapper.toDto(existingTyoskentelyjakso)
        tyoskentelyjaksoDTO.apply {
            tyoskentelypaikka?.nimi = updatedTyoskentelypaikka.nimi
            tyoskentelypaikka?.tyyppi = updatedTyoskentelypaikka.tyyppi
            tyoskentelypaikka?.muuTyyppi = updatedTyoskentelypaikka.muuTyyppi
            tyoskentelypaikka?.kunta = kuntaMapper.toDto(updatedTyoskentelypaikka.kunta!!)
            alkamispaiva = YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_ALKAMISPAIVA
            paattymispaiva = YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_PAATTYMISPAIVA
            osaaikaprosentti = YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_OSAAIKAPROSENTTI
            kaytannonKoulutus = YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_KAYTANNON_KOULUTUS
            this.omaaErikoisalaaTukeva = erikoisalaMapper.toDto(omaaErikoisalaaTukeva)
            omaaErikoisalaaTukevaId = omaaErikoisalaaTukeva.id
            hyvaksyttyAiempaanErikoisalaan = YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_HYVAKSYTTY_AIEMPAAN_ERIKOISALAAN
        }

        val updatedTyoskentelyjaksoJson = objectMapper.writeValueAsString(tyoskentelyjaksoDTO)
        restTyoskentelyjaksoMockMvc.perform(put("/api/yek-koulutettava/tyoskentelyjaksot").param("tyoskentelyjaksoJson", updatedTyoskentelyjaksoJson)
                .with(csrf())).andExpect(status().isOk)

        val tyoskentelyjaksoList = tyoskentelyjaksoRepository.findAll()
        assertThat(tyoskentelyjaksoList).hasSize(tyoskentelyjaksoTableSizeBeforeUpdate)
        val testTyoskentelyjakso = tyoskentelyjaksoRepository.findById(id).orElseThrow()

        assertThat(testTyoskentelyjakso.tyoskentelypaikka?.nimi).isEqualTo(updatedTyoskentelypaikka.nimi)
        assertThat(testTyoskentelyjakso.tyoskentelypaikka?.tyyppi).isEqualTo(updatedTyoskentelypaikka.tyyppi)
        assertThat(testTyoskentelyjakso.tyoskentelypaikka?.muuTyyppi).isEqualTo(updatedTyoskentelypaikka.muuTyyppi)
        assertThat(testTyoskentelyjakso.tyoskentelypaikka?.kunta).isEqualTo(updatedTyoskentelypaikka.kunta)
        assertThat(testTyoskentelyjakso.alkamispaiva).isEqualTo(YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_ALKAMISPAIVA)
        assertThat(testTyoskentelyjakso.paattymispaiva).isEqualTo(YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_PAATTYMISPAIVA)
        assertThat(testTyoskentelyjakso.osaaikaprosentti).isEqualTo(YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_OSAAIKAPROSENTTI)
        assertThat(testTyoskentelyjakso.kaytannonKoulutus).isEqualTo(YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_KAYTANNON_KOULUTUS)
        assertThat(testTyoskentelyjakso.omaaErikoisalaaTukeva).isEqualTo(omaaErikoisalaaTukeva)
        assertThat(testTyoskentelyjakso.hyvaksyttyAiempaanErikoisalaan).isEqualTo(YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_HYVAKSYTTY_AIEMPAAN_ERIKOISALAAN)
    }

    @Test
    @Transactional
    fun updateTyoskentelyjaksoWithSuoritusarvioinnitShouldUpdateOnlyPaattymispaiva() {
        initTest()

        assertThat(tyoskentelyjakso.suoritusarvioinnit).isEmpty()

        persistSuoritusarviointi(YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_ALKAMISPAIVA.plusDays(1))

        val tyoskentelyjaksoTableSizeBeforeUpdate = tyoskentelyjaksoRepository.findAll().size
        val id = tyoskentelyjakso.id
        assertNotNull(id)

        val existingTyoskentelyjakso = tyoskentelyjaksoRepository.findById(id).get()
        val updatedTyoskentelypaikka = TyoskentelypaikkaHelper.createUpdatedEntity(em)
        val omaaErikoisalaaTukeva = em.findAll(Erikoisala::class).first()

        val tyoskentelyjaksoDTO = tyoskentelyjaksoMapper.toDto(existingTyoskentelyjakso)
        tyoskentelyjaksoDTO.apply {
            tyoskentelypaikka?.nimi = updatedTyoskentelypaikka.nimi
            tyoskentelypaikka?.tyyppi = updatedTyoskentelypaikka.tyyppi
            tyoskentelypaikka?.muuTyyppi = updatedTyoskentelypaikka.muuTyyppi
            tyoskentelypaikka?.kunta = kuntaMapper.toDto(updatedTyoskentelypaikka.kunta!!)
            alkamispaiva = YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_ALKAMISPAIVA
            paattymispaiva = YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_PAATTYMISPAIVA
            osaaikaprosentti = YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_OSAAIKAPROSENTTI
            kaytannonKoulutus = YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_KAYTANNON_KOULUTUS
            this.omaaErikoisalaaTukeva = erikoisalaMapper.toDto(omaaErikoisalaaTukeva)
            omaaErikoisalaaTukevaId = omaaErikoisalaaTukeva.id
            hyvaksyttyAiempaanErikoisalaan = YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_HYVAKSYTTY_AIEMPAAN_ERIKOISALAAN
        }

        val tyoskentelyjaksoJson = objectMapper.writeValueAsString(tyoskentelyjaksoDTO)

        restTyoskentelyjaksoMockMvc.perform(put("/api/yek-koulutettava/tyoskentelyjaksot").param("tyoskentelyjaksoJson", tyoskentelyjaksoJson).with(csrf())
        ).andExpect(status().isOk)

        val tyoskentelyjaksoList = tyoskentelyjaksoRepository.findAll()
        assertThat(tyoskentelyjaksoList).hasSize(tyoskentelyjaksoTableSizeBeforeUpdate)
        val testTyoskentelyjakso = tyoskentelyjaksoRepository.findById(id).orElseThrow()

        assertThat(testTyoskentelyjakso.tyoskentelypaikka?.nimi).isEqualTo(updatedTyoskentelypaikka.nimi)
        assertThat(testTyoskentelyjakso.tyoskentelypaikka?.tyyppi).isEqualTo(updatedTyoskentelypaikka.tyyppi)
        assertThat(testTyoskentelyjakso.tyoskentelypaikka?.muuTyyppi).isEqualTo(updatedTyoskentelypaikka.muuTyyppi)
        assertThat(testTyoskentelyjakso.tyoskentelypaikka?.kunta).isEqualTo(updatedTyoskentelypaikka.kunta)
        assertThat(testTyoskentelyjakso.alkamispaiva).isEqualTo(YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_ALKAMISPAIVA)
        assertThat(testTyoskentelyjakso.paattymispaiva).isEqualTo(YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_PAATTYMISPAIVA)
        assertThat(testTyoskentelyjakso.osaaikaprosentti).isEqualTo(YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_OSAAIKAPROSENTTI)
        assertThat(testTyoskentelyjakso.kaytannonKoulutus).isEqualTo(YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_KAYTANNON_KOULUTUS)
        assertThat(testTyoskentelyjakso.omaaErikoisalaaTukeva?.id).isEqualTo(omaaErikoisalaaTukeva.id)
        assertThat(testTyoskentelyjakso.hyvaksyttyAiempaanErikoisalaan).isEqualTo(YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_HYVAKSYTTY_AIEMPAAN_ERIKOISALAAN)
    }

    @Test
    @Transactional
    fun updateTyoskentelyjaksoWithSuoritusarvioinnitAndInvalidPaattymispaiva() {
        initTest()

        assertThat(tyoskentelyjakso.suoritusarvioinnit).isEmpty()

        persistSuoritusarviointi(LocalDate.of(2020, 1, 20))

        val id = tyoskentelyjakso.id
        assertNotNull(id)
        val existingTyoskentelyjakso = tyoskentelyjaksoRepository.findById(id).get()
        val tyoskentelyjaksoDTO = tyoskentelyjaksoMapper.toDto(existingTyoskentelyjakso)

        // Asetetaan päättymispäivä suoritusarvioinnin ulkopuolelle
        tyoskentelyjaksoDTO.paattymispaiva = LocalDate.of(2020, 1, 19)

        val tyoskentelyjaksoJson = objectMapper.writeValueAsString(tyoskentelyjaksoDTO)

        restTyoskentelyjaksoMockMvc.perform(put("/api/yek-koulutettava/tyoskentelyjaksot").param("tyoskentelyjaksoJson", tyoskentelyjaksoJson).with(csrf())
        ).andExpect(status().isBadRequest)
    }

    @Test
    @Transactional
    fun updateTyoskentelyjaksoWithSuoritusarvioinnitAndValidPaattymispaiva() {
        initTest()

        assertThat(tyoskentelyjakso.suoritusarvioinnit).isEmpty()
        val suoritusarviointiTapahtumanAjankohta = LocalDate.of(2020, 1, 20)

        persistSuoritusarviointi(suoritusarviointiTapahtumanAjankohta)

        val id = tyoskentelyjakso.id
        assertNotNull(id)
        val existingTyoskentelyjakso = tyoskentelyjaksoRepository.findById(id).get()
        val tyoskentelyjaksoDTO = tyoskentelyjaksoMapper.toDto(existingTyoskentelyjakso)

        // Asetetaan päättymispäivä suoritusarvioinnin päivälle
        tyoskentelyjaksoDTO.paattymispaiva = suoritusarviointiTapahtumanAjankohta

        val tyoskentelyjaksoJson = objectMapper.writeValueAsString(tyoskentelyjaksoDTO)

        restTyoskentelyjaksoMockMvc.perform(put("/api/yek-koulutettava/tyoskentelyjaksot").param("tyoskentelyjaksoJson", tyoskentelyjaksoJson)
                .with(csrf())).andExpect(status().isOk).andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$.paattymispaiva").value(suoritusarviointiTapahtumanAjankohta.toString()))
    }

    @Test
    @Transactional
    fun updateTyoskentelyjaksoWithoutId() {
        initTest()

        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)
        val tyoskentelyjaksoTableSizeBeforeUpdate = tyoskentelyjaksoRepository.findAll().size
        val id = tyoskentelyjakso.id
        assertNotNull(id)
        val updatedTyoskentelyjakso = tyoskentelyjaksoRepository.findById(id).get()
        em.detach(updatedTyoskentelyjakso)

        updatedTyoskentelyjakso.id = null
        updatedTyoskentelyjakso.alkamispaiva = YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_ALKAMISPAIVA
        updatedTyoskentelyjakso.paattymispaiva = YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_PAATTYMISPAIVA
        updatedTyoskentelyjakso.osaaikaprosentti = YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_OSAAIKAPROSENTTI
        updatedTyoskentelyjakso.kaytannonKoulutus = YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_KAYTANNON_KOULUTUS
        updatedTyoskentelyjakso.hyvaksyttyAiempaanErikoisalaan = YekKoulutettavaTyoskentelyjaksoHelper.UPDATED_HYVAKSYTTY_AIEMPAAN_ERIKOISALAAN
        val tyoskentelyjaksoDTO = tyoskentelyjaksoMapper.toDto(updatedTyoskentelyjakso)
        val tyoskentelyjaksoJson = objectMapper.writeValueAsString(tyoskentelyjaksoDTO)

        restTyoskentelyjaksoMockMvc.perform(put("/api/yek-koulutettava/tyoskentelyjaksot").param("tyoskentelyjaksoJson", tyoskentelyjaksoJson)
                .with(csrf())).andExpect(status().isBadRequest)

        val tyoskentelyjaksoList = tyoskentelyjaksoRepository.findAll()
        assertThat(tyoskentelyjaksoList).hasSize(tyoskentelyjaksoTableSizeBeforeUpdate)
    }

    @Test
    @Transactional
    fun deleteTyoskentelyjakso() {
        initTest()

        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)
        val tyoskentelyjaksoTableSizeBeforeDelete = tyoskentelyjaksoRepository.findAll().size
        restTyoskentelyjaksoMockMvc.perform(delete("/api/yek-koulutettava/tyoskentelyjaksot/{id}", tyoskentelyjakso.id).accept(MediaType.APPLICATION_JSON)
                .with(csrf())).andExpect(status().isNoContent)

        val tyoskentelyjaksoList = tyoskentelyjaksoRepository.findAll()
        assertThat(tyoskentelyjaksoList).hasSize(tyoskentelyjaksoTableSizeBeforeDelete - 1)
    }

    @Test
    @Transactional
    fun deleteTyoskentelyjaksoWithSuoritusarviointi() {
        initTest()

        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)
        val tyoskentelyjaksoTableSizeBeforeDelete = tyoskentelyjaksoRepository.findAll().size
        em.detach(tyoskentelyjakso)
        val suoritusarviointi = SuoritusarviointiHelper.createEntity(em, user, tyoskentelyjakso = tyoskentelyjakso)
        suoritusarviointiRepository.saveAndFlush(suoritusarviointi)

        restTyoskentelyjaksoMockMvc.perform(delete("/api/yek-koulutettava/tyoskentelyjaksot/{id}", tyoskentelyjakso.id).accept(MediaType.APPLICATION_JSON)
                .with(csrf())).andExpect(status().isBadRequest)

        val tyoskentelyjaksoList = tyoskentelyjaksoRepository.findAll()
        assertThat(tyoskentelyjaksoList).hasSize(tyoskentelyjaksoTableSizeBeforeDelete)
    }

    @Test
    @Transactional
    fun deleteTyoskentelyjaksoShouldRemoveAsiakirjaReferenceAndKeepAsiakirja() {
        initTest()

        tyoskentelyjakso.asiakirjat.add(AsiakirjaHelper.createEntity(em, user, tyoskentelyjakso))
        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)

        val tyoskentelyjaksoId = tyoskentelyjakso.id
        assertNotNull(tyoskentelyjaksoId)
        val asiakirjaId = tyoskentelyjakso.asiakirjat.first().id
        assertNotNull(asiakirjaId)
        assertThat(asiakirjaRepository.findAllByTyoskentelyjaksoId(tyoskentelyjaksoId)).hasSize(1)

        restTyoskentelyjaksoMockMvc.perform(delete("/api/yek-koulutettava/tyoskentelyjaksot/{id}", tyoskentelyjaksoId).accept(MediaType.APPLICATION_JSON)
                .with(csrf())).andExpect(status().isNoContent)

        em.flush()
        em.clear()

        // Työskentelyjakso poistetaan, mutta asiakirja säilyy ilman viittausta työskentelyjaksoon
        assertThat(tyoskentelyjaksoRepository.findById(tyoskentelyjaksoId)).isEmpty
        assertThat(asiakirjaRepository.findAllByTyoskentelyjaksoId(tyoskentelyjaksoId)).isEmpty()

        val asiakirja = asiakirjaRepository.findById(asiakirjaId).orElse(null)
        assertNotNull(asiakirja)
        assertThat(asiakirja.tyoskentelyjakso).isNull()
        assertThat(asiakirja.nimi).isEqualTo(AsiakirjaHelper.ASIAKIRJA_PDF_NIMI)
    }

    @Test
    @Transactional
    fun deleteAnotherUserTyoskentelyjaksoShouldReturnForbiddenAndKeepAsiakirjaReference() {
        initTest()

        tyoskentelyjakso.asiakirjat.add(AsiakirjaHelper.createEntity(em, user, tyoskentelyjakso))
        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)
        val tyoskentelyjaksoId = tyoskentelyjakso.id
        assertNotNull(tyoskentelyjaksoId)
        val asiakirjaId = tyoskentelyjakso.asiakirjat.first().id
        assertNotNull(asiakirjaId)
        val tyoskentelyjaksoTableSizeBeforeDelete = tyoskentelyjaksoRepository.findAll().size

        // Kirjaudutaan toisena yek-koulutettavana, jolla on oma opintooikeus
        val toinenUser = KayttajaResourceWithMockUserIT.createEntity()
        em.persist(toinenUser)
        em.flush()
        YekKoulutettavaTyoskentelyjaksoHelper.createEntity(em, toinenUser)
        TestSecurityContextHolder.getContext().authentication = Saml2Authentication(
            testSamlPrincipal(toinenUser.id, emptyMap<String, List<Any>>()),
            "test",
            listOf(SimpleGrantedAuthority(YEK_KOULUTETTAVA))
        )

        restTyoskentelyjaksoMockMvc.perform(delete("/api/yek-koulutettava/tyoskentelyjaksot/{id}", tyoskentelyjaksoId).accept(MediaType.APPLICATION_JSON)
                .with(csrf())).andExpect(status().isForbidden)

        em.flush()
        em.clear()

        assertThat(tyoskentelyjaksoRepository.findAll()).hasSize(tyoskentelyjaksoTableSizeBeforeDelete)
        assertThat(asiakirjaRepository.findById(asiakirjaId).orElseThrow().tyoskentelyjakso?.id).isEqualTo(tyoskentelyjaksoId)
        assertThat(asiakirjaRepository.findAllByTyoskentelyjaksoId(tyoskentelyjaksoId)).hasSize(1)
    }

    @Test
    @Transactional
    fun deleteNonExistentTyoskentelyjaksoShouldReturnForbidden() {
        initTest()
        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)

        restTyoskentelyjaksoMockMvc.perform(delete("/api/yek-koulutettava/tyoskentelyjaksot/{id}", Long.MAX_VALUE).accept(MediaType.APPLICATION_JSON)
                .with(csrf())).andExpect(status().isForbidden)
    }

    @Test
    @Transactional
    fun getKeskeytysaika() {
        initTest()

        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)
        keskeytysaika = KeskeytysaikaHelper.createEntity(em, tyoskentelyjakso)
        keskeytysaikaRepository.saveAndFlush(keskeytysaika)
        val id = keskeytysaika.id
        assertNotNull(id)

        restTyoskentelyjaksoMockMvc.perform(get("/api/yek-koulutettava/tyoskentelyjaksot/poissaolot/{id}", id)).andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE)).andExpect(jsonPath("$.id").value(keskeytysaika.id as Any))
            .andExpect(jsonPath("$.alkamispaiva").value(KeskeytysaikaHelper.DEFAULT_ALKAMISPAIVA.toString()))
            .andExpect(jsonPath("$.paattymispaiva").value(KeskeytysaikaHelper.DEFAULT_PAATTYMISPAIVA.toString()))
            .andExpect(jsonPath("$.poissaoloprosentti").value(KeskeytysaikaHelper.DEFAULT_POISSAOLOPROSENTTI))
    }


    @Test
    @Transactional
    fun getKeskeytysaikaForm() {
        initTest()

        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)

        val id = tyoskentelyjakso.id
        assertNotNull(id)

        restTyoskentelyjaksoMockMvc.perform(get("/api/yek-koulutettava/poissaolo-lomake")).andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE)).andExpect(jsonPath("$.poissaolonSyyt").value(Matchers.hasSize<Any>(3)))
            .andExpect(jsonPath("$.tyoskentelyjaksot").value(Matchers.hasSize<Any>(1))).andExpect(jsonPath("$.tyoskentelyjaksot[0].id").value(id as Any))
    }

    @Test
    @Transactional
    fun getTyoskentelyjaksoForm() {
        initTest()

        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)

        val id = tyoskentelyjakso.id
        assertNotNull(id)

        restTyoskentelyjaksoMockMvc.perform(get("/api/yek-koulutettava/tyoskentelyjakso-lomake"))
            .andExpect(status().isOk).andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$.kunnat").value(Matchers.hasSize<Any>(478))).andExpect(jsonPath("$.erikoisalat").value(Matchers.hasSize<Any>(61)))
    }

    @Test
    @Transactional
    fun getTyoskentelyjaksoTableShouldReturnOnlyForOpintooikeusKaytossa() {
        initTest()

        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)
        em.detach(tyoskentelyjakso)

        val erikoistuvaLaakari = erikoistuvaLaakariRepository.findOneByKayttajaUserId(user.id!!)
        requireNotNull(erikoistuvaLaakari)
        val newOpintooikeus = OpintooikeusHelper.addOpintooikeusForYekKoulutettava(em, erikoistuvaLaakari)
        OpintooikeusHelper.setOpintooikeusKaytossa(erikoistuvaLaakari, newOpintooikeus)

        val tyoskentelyjaksoForAnotherOpintooikeus = YekKoulutettavaTyoskentelyjaksoHelper.createEntity(em, user, LocalDate.of(2020, 2, 1), LocalDate.of(2020, 2, 15))
        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjaksoForAnotherOpintooikeus)
        em.detach(tyoskentelyjaksoForAnotherOpintooikeus)

        keskeytysaika = KeskeytysaikaHelper.createEntity(em, tyoskentelyjaksoForAnotherOpintooikeus)
        keskeytysaikaRepository.saveAndFlush(keskeytysaika)
        em.detach(keskeytysaika)

        restTyoskentelyjaksoMockMvc.perform(get("/api/yek-koulutettava/tyoskentelyjaksot-taulukko")).andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE)).andExpect(jsonPath("$.tyoskentelyjaksot").value(Matchers.hasSize<Any>(1)))
            .andExpect(jsonPath("$.keskeytykset").value(Matchers.hasSize<Any>(1)))
            .andExpect(jsonPath("$.tyoskentelyjaksot[0].id").value(tyoskentelyjaksoForAnotherOpintooikeus.id))
    }

    @Test
    @Transactional
    fun updateLiitettyKoejaksoon() {
        initTest()

        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)
        val id = tyoskentelyjakso.id
        assertNotNull(id)
        val liitettyKoejaksoon = tyoskentelyjakso.liitettyKoejaksoon
        assertFalse(liitettyKoejaksoon)

        val tyoskentelyjaksoDTO = TyoskentelyjaksoDTO(id = tyoskentelyjakso.id, liitettyKoejaksoon = true)

        restTyoskentelyjaksoMockMvc.perform(patch("/api/yek-koulutettava/tyoskentelyjaksot/koejakso").contentType(MediaType.APPLICATION_JSON)
            .content(convertObjectToJsonBytes(tyoskentelyjaksoDTO)).with(csrf())).andExpect(status().isOk).andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$.liitettyKoejaksoon").value(true))
    }

    @Test
    @Transactional
    fun updateTyoskentelyjaksoAsiakirjat() {
        initTest()
        initMockFiles()

        val asiakirja = AsiakirjaHelper.createEntity(em, user, tyoskentelyjakso)
        tyoskentelyjakso.asiakirjat.add(asiakirja)

        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)

        val tyoskentelyjaksoId = tyoskentelyjakso.id
        assertNotNull(tyoskentelyjaksoId)
        val poistettavaAsiakirjaId = asiakirja.id
        assertNotNull(poistettavaAsiakirjaId)

        restTyoskentelyjaksoMockMvc.perform(multipart("/api/yek-koulutettava/tyoskentelyjaksot/${tyoskentelyjakso.id}/asiakirjat")
                .file(MockMultipartFile("addedFiles", AsiakirjaHelper.ASIAKIRJA_PNG_NIMI, AsiakirjaHelper.ASIAKIRJA_PNG_TYYPPI, tempFile2.readBytes()))
                .param("deletedFiles", poistettavaAsiakirjaId.toString()).with { it.method = "PUT"; it }.with(csrf()))
            .andExpect(status().isOk).andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$.asiakirjat").value(Matchers.hasSize<Any>(1)))
            .andExpect(jsonPath("$.asiakirjat[0].nimi").value(AsiakirjaHelper.ASIAKIRJA_PNG_NIMI))

        em.flush()
        em.clear()

        // Poistetun asiakirjan on hävittävä myös tietokannasta, ei vain vastauksen DTO:sta.
        // Tyoskentelyjakso.asiakirjat-liitoksessa ei ole orphanRemoval-asetusta, joten
        // poisto tehdään eksplisiittisesti TyoskentelyjaksoServiceImpl:ssä.
        assertThat(asiakirjaRepository.findById(poistettavaAsiakirjaId)).isEmpty
        val jaljellaOlevat = asiakirjaRepository.findAllByTyoskentelyjaksoId(tyoskentelyjaksoId)
        assertThat(jaljellaOlevat).hasSize(1)
        assertThat(jaljellaOlevat.first().nimi).isEqualTo(AsiakirjaHelper.ASIAKIRJA_PNG_NIMI)
    }

    @Test
    @Transactional
    fun updateAnotherUserTyoskentelyjaksoAsiakirjatShouldReturnForbiddenAndNotAddFile() {
        val anotherUser = KayttajaResourceWithMockUserIT.createEntity()
        em.persist(anotherUser)
        em.flush()
        YekKoulutettavaTyoskentelyjaksoHelper.createEntity(em, anotherUser)

        initTest(anotherUser.id)
        initMockFiles()

        val asiakirja = AsiakirjaHelper.createEntity(em, user, tyoskentelyjakso)
        tyoskentelyjakso.asiakirjat.add(asiakirja)
        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)

        restTyoskentelyjaksoMockMvc.perform(multipart("/api/yek-koulutettava/tyoskentelyjaksot/${tyoskentelyjakso.id}/asiakirjat")
                .file(MockMultipartFile("addedFiles", AsiakirjaHelper.ASIAKIRJA_PNG_NIMI, AsiakirjaHelper.ASIAKIRJA_PNG_TYYPPI, tempFile2.readBytes()))
                .param("deletedFiles", asiakirja.id!!.toString()).with { it.method = "PUT"; it }.with(csrf())).andExpect(status().isForbidden)

        val unchangedTyoskentelyjakso = tyoskentelyjaksoRepository.findById(tyoskentelyjakso.id!!).get()
        assertThat(unchangedTyoskentelyjakso.asiakirjat).hasSize(1)
        assertThat(unchangedTyoskentelyjakso.asiakirjat.first().id).isEqualTo(asiakirja.id)
    }

    @Test
    @Transactional
    fun updateAnotherUserTyoskentelyjaksoAsiakirjatShouldNotDeleteFile() {
        val anotherUser = KayttajaResourceWithMockUserIT.createEntity()
        em.persist(anotherUser)
        em.flush()
        YekKoulutettavaTyoskentelyjaksoHelper.createEntity(em, anotherUser)

        initTest(anotherUser.id)

        val asiakirja = AsiakirjaHelper.createEntity(em, user, tyoskentelyjakso)
        tyoskentelyjakso.asiakirjat.add(asiakirja)
        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)

        restTyoskentelyjaksoMockMvc.perform(multipart("/api/yek-koulutettava/tyoskentelyjaksot/${tyoskentelyjakso.id}/asiakirjat")
                .param("deletedFiles", asiakirja.id!!.toString()).with { it.method = "PUT"; it }.with(csrf())).andExpect(status().isForbidden)

        val unchangedTyoskentelyjakso = tyoskentelyjaksoRepository.findById(tyoskentelyjakso.id!!).get()
        assertThat(unchangedTyoskentelyjakso.asiakirjat).hasSize(1)
        assertThat(unchangedTyoskentelyjakso.asiakirjat.first().id).isEqualTo(asiakirja.id)
    }

    @Test
    @Transactional
    fun getTerveyskeskuskoulutusjaksoTooShort() {
        initTest(kaytannonKoulutus = KaytannonKoulutusTyyppi.TERVEYSKESKUSTYO)

        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)

        restTyoskentelyjaksoMockMvc.perform(get("/api/yek-koulutettava/tyoskentelyjaksot/terveyskeskuskoulutusjakso"))
            .andExpect(status().isBadRequest)
    }

    @Test
    @Transactional
    fun getTerveyskeskuskoulutusjaksoWrongKaytannonKoulutus() {
        initTest(kaytannonKoulutus = KaytannonKoulutusTyyppi.OMAN_ERIKOISALAN_KOULUTUS)

        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)

        restTyoskentelyjaksoMockMvc.perform(get("/api/yek-koulutettava/tyoskentelyjaksot/terveyskeskuskoulutusjakso")).andExpect(status().isBadRequest)
    }

    @Test
    @Transactional
    fun getTerveyskeskuskoulutusjaksoWithoutVastuuhenkilo() {
        initTest(kaytannonKoulutus = KaytannonKoulutusTyyppi.TERVEYSKESKUSTYO)

        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)
        tyoskentelyjaksoRepository.saveAndFlush(YekKoulutettavaTyoskentelyjaksoHelper.createEntity(em, user = user,
                paattymispaiva = YekKoulutettavaTyoskentelyjaksoHelper.DEFAULT_ALKAMISPAIVA.plusYears(1)))

        restTyoskentelyjaksoMockMvc.perform(get("/api/yek-koulutettava/tyoskentelyjaksot/terveyskeskuskoulutusjakso")).andExpect(status().isBadRequest)
    }

    @Test
    @Transactional
    fun createTerveyskeskuskoulutusjakso() {
        initTest(kaytannonKoulutus = KaytannonKoulutusTyyppi.TERVEYSKESKUSTYO)
        initMockFiles()

        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)
        tyoskentelyjaksoRepository.saveAndFlush(
            YekKoulutettavaTyoskentelyjaksoHelper.createEntity(em, user = user, paattymispaiva = YekKoulutettavaTyoskentelyjaksoHelper.DEFAULT_ALKAMISPAIVA.plusYears(1),
                kaytannonKoulutus = KaytannonKoulutusTyyppi.TERVEYSKESKUSTYO))
        val opintooikeus = opintooikeusRepository.findAll().first()

        val vastuuhenkiloUser = userRepository.saveAndFlush(KayttajaResourceWithMockUserIT.createEntity(authority = Authority(VASTUUHENKILO)))
        val vastuuhenkiloKayttaja = kayttajaRepository.saveAndFlush(KayttajaHelper.createEntity(em, user = vastuuhenkiloUser))
        kayttajaYliopistoErikoisalaRepository.saveAndFlush(KayttajaYliopistoErikoisala(kayttaja = vastuuhenkiloKayttaja, yliopisto = opintooikeus.yliopisto,
            erikoisala = Erikoisala(50), vastuuhenkilonTehtavat = mutableSetOf(VastuuhenkilonTehtavatyyppi(2))))

        val laillistamispaiva = LocalDate.now()

        restTyoskentelyjaksoMockMvc.perform(
            multipart("/api/yek-koulutettava/tyoskentelyjaksot/terveyskeskuskoulutusjakson-hyvaksynta")
                .file(MockMultipartFile("laillistamispaivanLiite", AsiakirjaHelper.ASIAKIRJA_PNG_NIMI, AsiakirjaHelper.ASIAKIRJA_PNG_TYYPPI, tempFile2.readBytes()))
                .param("laillistamispaiva", laillistamispaiva.toString()).with { it.method = "POST"; it }.with(csrf()))
            .andExpect(status().isOk).andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE)).andExpect(jsonPath("$.id").exists())

        val erikoistuvaLaakari = erikoistuvaLaakariRepository.findOneByKayttajaUserId(user.id!!)

        assertEquals(laillistamispaiva, erikoistuvaLaakari?.laillistamispaiva)
        assertThat(erikoistuvaLaakari?.laillistamistodistus).isNotNull
        assertEquals(AsiakirjaHelper.ASIAKIRJA_PNG_NIMI, erikoistuvaLaakari?.laillistamispaivanLiitetiedostonNimi)
        assertEquals(AsiakirjaHelper.ASIAKIRJA_PNG_TYYPPI, erikoistuvaLaakari?.laillistamispaivanLiitetiedostonTyyppi)
    }

    private fun persistSuoritusarviointi(tapahtumanAjankohta: LocalDate) {
        tyoskentelyjaksoRepository.saveAndFlush(tyoskentelyjakso)
        val suoritusarviointi = SuoritusarviointiHelper.createEntity(em, user, tapahtumanAjankohta)
        suoritusarviointi.tyoskentelyjakso = tyoskentelyjakso
        suoritusarviointiRepository.saveAndFlush(suoritusarviointi)
        em.clear()
        val saved = tyoskentelyjaksoRepository.findById(requireNotNull(tyoskentelyjakso.id)).orElseThrow()
        assertThat(saved.suoritusarvioinnit.map { it.id }).contains(suoritusarviointi.id)
    }

    fun initTest(userId: String? = null, kaytannonKoulutus: KaytannonKoulutusTyyppi? = YekKoulutettavaTyoskentelyjaksoHelper.DEFAULT_KAYTANNON_KOULUTUS) {
        user = KayttajaResourceWithMockUserIT.createEntity()
        em.persist(user)
        em.flush()
        val userDetails = emptyMap<String, List<Any>>()
        val authorities = listOf(SimpleGrantedAuthority(YEK_KOULUTETTAVA))
        val authentication = Saml2Authentication(testSamlPrincipal(userId ?: user.id, userDetails), "test", authorities)
        TestSecurityContextHolder.getContext().authentication = authentication
        tyoskentelyjakso = YekKoulutettavaTyoskentelyjaksoHelper.createEntity(em, user, kaytannonKoulutus = kaytannonKoulutus)
    }

    fun initMockFiles() {
        tempFile1 = File.createTempFile("file", "pdf")
        tempFile1.writeBytes(AsiakirjaHelper.ASIAKIRJA_PDF_DATA)
        tempFile1.deleteOnExit()

        tempFile2 = File.createTempFile("file", "png")
        tempFile2.writeBytes(AsiakirjaHelper.ASIAKIRJA_PNG_DATA)
        tempFile2.deleteOnExit()

        mockMultipartFile1 = MockMultipartFile("files", AsiakirjaHelper.ASIAKIRJA_PDF_NIMI, AsiakirjaHelper.ASIAKIRJA_PDF_TYYPPI, tempFile1.readBytes())
        mockMultipartFile2 = MockMultipartFile("files", AsiakirjaHelper.ASIAKIRJA_PNG_NIMI, AsiakirjaHelper.ASIAKIRJA_PNG_TYYPPI, tempFile2.readBytes())
    }
}
