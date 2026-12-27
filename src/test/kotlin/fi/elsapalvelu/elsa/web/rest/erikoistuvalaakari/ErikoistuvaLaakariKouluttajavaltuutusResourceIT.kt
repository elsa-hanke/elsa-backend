package fi.elsapalvelu.elsa.web.rest.erikoistuvalaakari

import fi.elsapalvelu.elsa.ElsaBackendApp
import fi.elsapalvelu.elsa.domain.kayttaja.Authority
import fi.elsapalvelu.elsa.domain.kayttaja.Kayttaja
import fi.elsapalvelu.elsa.domain.kayttaja.Kouluttajavaltuutus
import fi.elsapalvelu.elsa.domain.kayttaja.Opintooikeus
import fi.elsapalvelu.elsa.domain.kayttaja.User
import fi.elsapalvelu.elsa.repository.kayttaja.ErikoistuvaLaakariRepository
import fi.elsapalvelu.elsa.repository.kayttaja.KouluttajavaltuutusRepository
import fi.elsapalvelu.elsa.security.ERIKOISTUVA_LAAKARI
import fi.elsapalvelu.elsa.security.KOULUTTAJA
import fi.elsapalvelu.elsa.security.VASTUUHENKILO
import fi.elsapalvelu.elsa.service.dto.kayttaja.KouluttajavaltuutusDTO
import fi.elsapalvelu.elsa.service.mapper.kayttaja.KayttajaMapper
import fi.elsapalvelu.elsa.web.rest.common.KayttajaResourceWithMockUserIT
import fi.elsapalvelu.elsa.web.rest.convertObjectToJsonBytes
import fi.elsapalvelu.elsa.web.rest.helpers.ErikoistuvaLaakariHelper
import fi.elsapalvelu.elsa.web.rest.helpers.KayttajaHelper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.MockitoAnnotations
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.*
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.LocalDate
import jakarta.persistence.EntityManager

@AutoConfigureMockMvc
@SpringBootTest(classes = [ElsaBackendApp::class])
class ErikoistuvaLaakariKouluttajavaltuutusResourceIT {

    @Autowired
    private lateinit var kouluttajavaltuutusRepository: KouluttajavaltuutusRepository

    @Autowired
    private lateinit var erikoistuvaLaakariRepository: ErikoistuvaLaakariRepository

    @Autowired
    private lateinit var em: EntityManager

    @Autowired
    private lateinit var restKouluttajavaltuutusMockMvc: MockMvc

    @Autowired
    private lateinit var kayttajaMapper: KayttajaMapper

    private lateinit var kouluttajavaltuutus: Kouluttajavaltuutus

    private lateinit var user: User

    private lateinit var kouluttaja: Kayttaja

    @BeforeEach
    fun setup() {
        MockitoAnnotations.openMocks(this)
    }

    @Test
    @Transactional
    fun getKouluttajavaltuutukset() {
        initTest()

        restKouluttajavaltuutusMockMvc.perform(
            get(
                "/api/erikoistuva-laakari/kouluttajavaltuutukset"
            )
        )
            .andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$").isEmpty)
    }

    @Test
    @Transactional
    fun getKouluttajavaltuutuksetExisting() {
        initTest()

        kouluttajavaltuutusRepository.saveAndFlush(kouluttajavaltuutus)

        restKouluttajavaltuutusMockMvc.perform(
            get(
                "/api/erikoistuva-laakari/kouluttajavaltuutukset"
            )
        )
            .andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$.length()").value(1))
    }

    @Test
    @Transactional
    fun getKouluttajavaltuutuksetExpired() {
        initTest()

        kouluttajavaltuutus.paattymispaiva = LocalDate.now().minusDays(1)
        kouluttajavaltuutusRepository.saveAndFlush(kouluttajavaltuutus)

        restKouluttajavaltuutusMockMvc.perform(
            get(
                "/api/erikoistuva-laakari/kouluttajavaltuutukset"
            )
        )
            .andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$.length()").value(0))
    }

    @Test
    @Transactional
    fun createKouluttajavaltuutus() {
        initTest()

        val databaseSizeBeforeCreate = kouluttajavaltuutusRepository.findAll().size

        val kayttajaDTO =
            kayttajaMapper.toDto(kouluttaja)

        restKouluttajavaltuutusMockMvc.perform(
            post("/api/erikoistuva-laakari/kouluttajavaltuutus")
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(kayttajaDTO))
                .with(csrf())
        ).andExpect(status().isCreated)

        val kouluttajavaltuutusList = kouluttajavaltuutusRepository.findAll()
        assertThat(kouluttajavaltuutusList).hasSize(databaseSizeBeforeCreate + 1)

        val erikoistuvaLaakari = erikoistuvaLaakariRepository.findOneByKayttajaUserId(user.id!!)
        val testValtuutus = kouluttajavaltuutusList[kouluttajavaltuutusList.size - 1]

        assertThat(testValtuutus.alkamispaiva).isEqualTo(LocalDate.now())
        assertThat(testValtuutus.paattymispaiva).isEqualTo(LocalDate.now().plusMonths(6))
        assertThat(testValtuutus.valtuuttajaOpintooikeus?.id).isEqualTo(erikoistuvaLaakari?.getOpintooikeusKaytossa()?.id)
        assertThat(testValtuutus.valtuutettu?.id).isEqualTo(kouluttaja.id)
    }

    @Test
    @Transactional
    fun createKouluttajavaltuutusForNonKouluttajaIsRejected() {
        initTest()

        val toinenErikoistuva = createValtuutettava(ERIKOISTUVA_LAAKARI)
        val databaseSizeBeforeCreate = kouluttajavaltuutusRepository.findAll().size

        restKouluttajavaltuutusMockMvc.perform(
            post("/api/erikoistuva-laakari/kouluttajavaltuutus")
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(kayttajaMapper.toDto(toinenErikoistuva)))
                .with(csrf())
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.message").value("error.dataillegal.valtuutettu-ei-ole-kouluttaja"))

        assertThat(kouluttajavaltuutusRepository.findAll()).hasSize(databaseSizeBeforeCreate)
    }

    @Test
    @Transactional
    fun createKouluttajavaltuutusForVastuuhenkilo() {
        initTest()

        val vastuuhenkilo = createValtuutettava(VASTUUHENKILO)

        restKouluttajavaltuutusMockMvc.perform(
            post("/api/erikoistuva-laakari/kouluttajavaltuutus")
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(kayttajaMapper.toDto(vastuuhenkilo)))
                .with(csrf())
        ).andExpect(status().isCreated)

        assertThat(kouluttajavaltuutusRepository.findAll().map { it.valtuutettu?.id }).contains(vastuuhenkilo.id)
    }

    @Test
    @Transactional
    fun createKouluttajavaltuutusWithExisting() {
        initTest()

        kouluttajavaltuutusRepository.saveAndFlush(kouluttajavaltuutus)

        val databaseSizeBeforeCreate = kouluttajavaltuutusRepository.findAll().size

        val kayttajaDTO =
            kayttajaMapper.toDto(kouluttaja)

        restKouluttajavaltuutusMockMvc.perform(
            post("/api/erikoistuva-laakari/kouluttajavaltuutus")
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(kayttajaDTO))
                .with(csrf())
        ).andExpect(status().isBadRequest)

        val kouluttajavaltuutusList = kouluttajavaltuutusRepository.findAll()
        assertThat(kouluttajavaltuutusList).hasSize(databaseSizeBeforeCreate)
    }

    @Test
    @Transactional
    fun updateKouluttajavaltuutus() {
        initTest()

        kouluttajavaltuutusRepository.saveAndFlush(kouluttajavaltuutus)

        val databaseSizeBeforeCreate = kouluttajavaltuutusRepository.findAll().size

        val kouluttajavaltuutusDTO =
            KouluttajavaltuutusDTO(paattymispaiva = LocalDate.now().plusMonths(2))

        restKouluttajavaltuutusMockMvc.perform(
            put("/api/erikoistuva-laakari/kouluttajavaltuutus/" + kouluttajavaltuutus.id.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(kouluttajavaltuutusDTO))
                .with(csrf())
        ).andExpect(status().isOk)

        val kouluttajavaltuutusList = kouluttajavaltuutusRepository.findAll()
        assertThat(kouluttajavaltuutusList).hasSize(databaseSizeBeforeCreate)

        val erikoistuvaLaakari = erikoistuvaLaakariRepository.findOneByKayttajaUserId(user.id!!)
        val testValtuutus = kouluttajavaltuutusList[kouluttajavaltuutusList.size - 1]

        assertThat(testValtuutus.alkamispaiva).isEqualTo(kouluttajavaltuutus.alkamispaiva)
        assertThat(testValtuutus.paattymispaiva).isEqualTo(LocalDate.now().plusMonths(2))
        assertThat(testValtuutus.valtuuttajaOpintooikeus?.id).isEqualTo(erikoistuvaLaakari?.getOpintooikeusKaytossa()?.id)
        assertThat(testValtuutus.valtuutettu?.id).isEqualTo(kouluttaja.id)
    }

    @Test
    @Transactional
    fun updateKouluttajavaltuutusOfAnotherUserIsForbiddenAndDoesNotModifyData() {
        initTest()

        val otherUser = KayttajaResourceWithMockUserIT.createEntity()
        em.persist(otherUser)
        em.flush()
        val otherErikoistuva = ErikoistuvaLaakariHelper.createEntity(em, otherUser)
        em.persist(otherErikoistuva)
        val otherValtuutus = createKouluttajavaltuutus(otherErikoistuva.getOpintooikeusKaytossa()!!, kouluttaja)
        val originalEndDate = LocalDate.now().plusDays(10)
        val originalModified = Instant.parse("2025-12-01T08:00:00Z")
        otherValtuutus.paattymispaiva = originalEndDate
        otherValtuutus.valtuutuksenMuokkausaika = originalModified
        kouluttajavaltuutusRepository.saveAndFlush(otherValtuutus)
        val otherValtuutusId = otherValtuutus.id!!

        val kouluttajavaltuutusDTO =
            KouluttajavaltuutusDTO(paattymispaiva = LocalDate.now().plusMonths(6))

        restKouluttajavaltuutusMockMvc.perform(
            put("/api/erikoistuva-laakari/kouluttajavaltuutus/$otherValtuutusId")
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(kouluttajavaltuutusDTO))
                .with(csrf())
        )
            .andExpect(status().isForbidden)
            .andExpect(jsonPath("$.valtuutettu").doesNotExist())
            .andExpect(jsonPath("$.alkamispaiva").doesNotExist())
            .andExpect(jsonPath("$.paattymispaiva").doesNotExist())

        // Flush and clear so any Hibernate dirty checking change would be visible when reloaded.
        em.flush()
        em.clear()

        val reloaded = kouluttajavaltuutusRepository.findById(otherValtuutusId).orElseThrow()
        assertThat(reloaded.paattymispaiva).isEqualTo(originalEndDate)
        assertThat(reloaded.valtuutuksenMuokkausaika).isEqualTo(originalModified)
        assertThat(reloaded.valtuutettu?.id).isEqualTo(kouluttaja.id)
    }

    @Test
    @Transactional
    fun updateNonExistentKouluttajavaltuutusIsForbidden() {
        initTest()

        val kouluttajavaltuutusDTO =
            KouluttajavaltuutusDTO(paattymispaiva = LocalDate.now().plusMonths(2))

        restKouluttajavaltuutusMockMvc.perform(
            put("/api/erikoistuva-laakari/kouluttajavaltuutus/999999999")
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(kouluttajavaltuutusDTO))
                .with(csrf())
        )
            .andExpect(status().isForbidden)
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

        val erikoistuvaLaakari = ErikoistuvaLaakariHelper.createEntity(em, user)
        em.persist(erikoistuvaLaakari)

        kouluttaja = createValtuutettava(KOULUTTAJA)

        kouluttajavaltuutus = createKouluttajavaltuutus(erikoistuvaLaakari.getOpintooikeusKaytossa()!!, kouluttaja)
    }

    private fun createValtuutettava(authority: String): Kayttaja {
        val valtuutettavaUser = KayttajaResourceWithMockUserIT.createEntity(authority = Authority(name = authority))
        em.persist(valtuutettavaUser)
        em.flush()
        val valtuutettava = KayttajaHelper.createEntity(em, valtuutettavaUser)
        em.persist(valtuutettava)
        return valtuutettava
    }

    companion object {
        @JvmStatic
        fun createKouluttajavaltuutus(
            valtuuttajaOpintooikeus: Opintooikeus,
            valtuutettu: Kayttaja
        ): Kouluttajavaltuutus {
            return Kouluttajavaltuutus(
                alkamispaiva = LocalDate.now().minusDays(10),
                paattymispaiva = LocalDate.now(),
                valtuutuksenLuontiaika = Instant.now(),
                valtuutuksenMuokkausaika = Instant.now(),
                valtuuttajaOpintooikeus = valtuuttajaOpintooikeus,
                valtuutettu = valtuutettu
            )
        }
    }
}
