package fi.elsapalvelu.elsa.web.rest.erikoistuvalaakari

import fi.elsapalvelu.elsa.domain.kayttaja.Opintooikeus
import fi.elsapalvelu.elsa.web.rest.helpers.Testisuhteet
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
import fi.elsapalvelu.elsa.repository.kayttaja.ErikoistuvaLaakariRepository
import fi.elsapalvelu.elsa.repository.suoritteet.SuoritemerkintaRepository
import fi.elsapalvelu.elsa.security.ERIKOISTUVA_LAAKARI
import fi.elsapalvelu.elsa.service.dto.suoritteet.SuoritemerkinnanSuoriteDTO
import fi.elsapalvelu.elsa.service.dto.suoritteet.UusiSuoritemerkintaDTO
import fi.elsapalvelu.elsa.service.mapper.suoritteet.SuoritemerkintaMapper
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
import kotlin.test.assertNotNull

@AutoConfigureMockMvc
@SpringBootTest(classes = [ElsaBackendApp::class])
class ErikoistuvaLaakariSuoritemerkintaResourceIT {

    @Autowired
    private lateinit var suoritemerkintaRepository: SuoritemerkintaRepository

    @Autowired
    private lateinit var erikoistuvaLaakariRepository: ErikoistuvaLaakariRepository

    @Autowired
    private lateinit var suoritemerkintaMapper: SuoritemerkintaMapper

    @Autowired
    private lateinit var em: EntityManager

    @Autowired
    private lateinit var restSuoritemerkintaMockMvc: MockMvc

    private lateinit var suoritemerkinta: Suoritemerkinta

    private lateinit var erikoisala: Erikoisala

    private lateinit var user: User

    @BeforeEach
    fun setup() {
        MockitoAnnotations.openMocks(this)

        erikoisala = ErikoisalaHelper.createEntity()
        em.persist(erikoisala)

        // Lisätään voimassaoleva suoritteen kategoria ja päättymistä ei määritetty
        em.persist(
            SuoritteenKategoriaHelper.createEntity(
                em,
                erikoisala
            )
        )
        // Lisätään voimassaoleva suoritteen kategoria ja päättyminen määritetty
        em.persist(
            SuoritteenKategoriaHelper.createEntity(
                em,
                erikoisala
            )
        )
        // Lisätään suoritteen kategoria, jonka voimassaolo ei ole alkanut vielä
        em.persist(
            SuoritteenKategoriaHelper.createEntity(
                em,
                erikoisala
            )
        )
        // Lisätään suoritteen kategoria, jonka voimassaolo on jo päättynyt
        em.persist(
            SuoritteenKategoriaHelper.createEntity(
                em,
                erikoisala
            )
        )

        em.flush()
    }

    @Test
    @Transactional
    fun createSuoritemerkinta() {
        initTest()

        val databaseSizeBeforeCreate = suoritemerkintaRepository.findAll().size

        val uusiSuoritemerkintaDTO = UusiSuoritemerkintaDTO(
            suoritemerkinta.suorituspaiva,
            UNSANITIZED_LISATIEDOT,
            suoritemerkinta.tyoskentelyjakso?.id,
            listOf(
                SuoritemerkinnanSuoriteDTO(
                    suoritemerkinta.arviointiasteikonTaso,
                    suoritemerkinta.vaativuustaso,
                    suoritemerkinta.suorite?.id
                )
            )
        )
        restSuoritemerkintaMockMvc.perform(
            post("/api/erikoistuva-laakari/suoritemerkinnat")
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(uusiSuoritemerkintaDTO))
                .with(csrf())
        ).andExpect(status().isCreated)
            .andExpect(jsonPath("$[0].lisatiedot").value(RICH_LISATIEDOT))

        val suoritemerkintaList = suoritemerkintaRepository.findAll()
        assertThat(suoritemerkintaList).hasSize(databaseSizeBeforeCreate + 1)
        val testSuoritemerkinta = suoritemerkintaList[suoritemerkintaList.size - 1]
        assertThat(testSuoritemerkinta.suorituspaiva).isEqualTo(DEFAULT_SUORITUSPAIVA)
        assertThat(testSuoritemerkinta.arviointiasteikonTaso).isEqualTo(DEFAULT_LUOTTAMUKSEN_TASO)
        assertThat(testSuoritemerkinta.vaativuustaso).isEqualTo(DEFAULT_VAATIVUUSTASO)
        assertThat(testSuoritemerkinta.lisatiedot).isEqualTo(RICH_LISATIEDOT)
        assertThat(testSuoritemerkinta.lukittu).isEqualTo(DEFAULT_LUKITTU)
    }

    @Test
    @Transactional
    fun createSuoritemerkintaForAnotherUser() {
        val erikoistuvaLaakari = ErikoistuvaLaakariHelper.createEntity(em)
        erikoistuvaLaakariRepository.saveAndFlush(erikoistuvaLaakari)

        initTest(erikoistuvaLaakari.getOpintooikeusKaytossa())

        val databaseSizeBeforeCreate = suoritemerkintaRepository.findAll().size

        val suoritemerkintaDTO = suoritemerkintaMapper.toDto(suoritemerkinta)
        restSuoritemerkintaMockMvc.perform(
            post("/api/erikoistuva-laakari/suoritemerkinnat")
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(suoritemerkintaDTO))
                .with(csrf())
        ).andExpect(status().is5xxServerError)

        val suoritemerkintaList = suoritemerkintaRepository.findAll()
        assertThat(suoritemerkintaList).hasSize(databaseSizeBeforeCreate)
    }

    @Test
    @Transactional
    fun getSuoritemerkinta() {
        initTest()

        suoritemerkinta.lisatiedot = UNSANITIZED_LISATIEDOT
        suoritemerkintaRepository.saveAndFlush(suoritemerkinta)

        val id = suoritemerkinta.id
        assertNotNull(id)

        val opintooikeus = em.findAll(Opintooikeus::class)[0]

        restSuoritemerkintaMockMvc.perform(
            get(
                "/api/erikoistuva-laakari/suoritemerkinnat/{id}",
                id
            )
        )
            .andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$.id").value(suoritemerkinta.id as Any))
            .andExpect(jsonPath("$.suorituspaiva").value(DEFAULT_SUORITUSPAIVA.toString()))
            .andExpect(jsonPath("$.arviointiasteikonTaso").value(DEFAULT_LUOTTAMUKSEN_TASO))
            .andExpect(jsonPath("$.vaativuustaso").value(DEFAULT_VAATIVUUSTASO))
            .andExpect(jsonPath("$.lisatiedot").value(RICH_LISATIEDOT))
            .andExpect(jsonPath("$.lukittu").value(DEFAULT_LUKITTU))
            .andExpect(jsonPath("$.arviointiasteikko.id").value(opintooikeus.opintoopas?.arviointiasteikko?.id))
        assertThat(suoritemerkinta.lisatiedot).isEqualTo(UNSANITIZED_LISATIEDOT)
    }

    @Test
    @Transactional
    fun readsLegacyAdditionalDetailsWithoutMigratingStoredText() {
        initTest()
        val legacyText = "L&T\nA\u000BB"
        suoritemerkinta.lisatiedot = legacyText
        val id = suoritemerkintaRepository.saveAndFlush(suoritemerkinta).id

        restSuoritemerkintaMockMvc.perform(get("/api/erikoistuva-laakari/suoritemerkinnat/{id}", id))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.lisatiedot").value("L&amp;T\nAB"))

        assertThat(suoritemerkinta.lisatiedot).isEqualTo(legacyText)
    }

    @Test
    @Transactional
    fun getAnotherUserSuoritemerkinta() {
        val erikoistuvaLaakari = ErikoistuvaLaakariHelper.createEntity(em)
        erikoistuvaLaakariRepository.saveAndFlush(erikoistuvaLaakari)

        initTest(erikoistuvaLaakari.getOpintooikeusKaytossa())

        suoritemerkintaRepository.saveAndFlush(suoritemerkinta)

        val id = suoritemerkinta.id
        assertNotNull(id)

        restSuoritemerkintaMockMvc.perform(
            get(
                "/api/erikoistuva-laakari/suoritemerkinnat/{id}",
                id
            )
        )
            .andExpect(status().isNotFound)
    }

    @Test
    @Transactional
    fun updateSuoritemerkinta() {
        initTest()

        suoritemerkintaRepository.saveAndFlush(suoritemerkinta)

        val databaseSizeBeforeUpdate = suoritemerkintaRepository.findAll().size

        // Päivitetään suoritemerkintä
        val id = suoritemerkinta.id
        assertNotNull(id)
        val updatedSuoritemerkinta = suoritemerkintaRepository.findById(id).get()
        em.detach(updatedSuoritemerkinta)

        updatedSuoritemerkinta.suorituspaiva = UPDATED_SUORITUSPAIVA
        updatedSuoritemerkinta.arviointiasteikonTaso = UPDATED_LUOTTAMUKSEN_TASO
        updatedSuoritemerkinta.vaativuustaso = UPDATED_VAATIVUUSTASO
        updatedSuoritemerkinta.lukittu = UPDATED_LUKITTU
        val suoritemerkintaDTO = suoritemerkintaMapper.toDto(updatedSuoritemerkinta)
        suoritemerkintaDTO.lisatiedot = UNSANITIZED_LISATIEDOT
        // Käytettyä arviointiasteikkoa ei voi päivittää.
        suoritemerkintaDTO.arviointiasteikko = null

        restSuoritemerkintaMockMvc.perform(
            put("/api/erikoistuva-laakari/suoritemerkinnat")
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(suoritemerkintaDTO))
                .with(csrf())
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.lisatiedot").value(RICH_LISATIEDOT))

        val opintooikeus = em.findAll(Opintooikeus::class)[0]
        val suoritemerkintaList = suoritemerkintaRepository.findAll()
        assertThat(suoritemerkintaList).hasSize(databaseSizeBeforeUpdate)
        val testSuoritemerkinta = suoritemerkintaList[suoritemerkintaList.size - 1]
        assertThat(testSuoritemerkinta.suorituspaiva).isEqualTo(UPDATED_SUORITUSPAIVA)
        assertThat(testSuoritemerkinta.arviointiasteikonTaso).isEqualTo(UPDATED_LUOTTAMUKSEN_TASO)
        assertThat(testSuoritemerkinta.vaativuustaso).isEqualTo(UPDATED_VAATIVUUSTASO)
        assertThat(testSuoritemerkinta.lisatiedot).isEqualTo(RICH_LISATIEDOT)
        assertThat(testSuoritemerkinta.lukittu).isEqualTo(false) // Lukitseminen tehdään eri rajapinnan kautta
        assertThat(testSuoritemerkinta.arviointiasteikko).isEqualTo(opintooikeus.opintoopas?.arviointiasteikko)
    }

    @Test
    @Transactional
    fun updateNonExistingSuoritemerkinta() {
        initTest()

        val databaseSizeBeforeUpdate = suoritemerkintaRepository.findAll().size

        val suoritemerkintaDTO = suoritemerkintaMapper.toDto(suoritemerkinta)
        restSuoritemerkintaMockMvc.perform(
            put("/api/erikoistuva-laakari/suoritemerkinnat")
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(suoritemerkintaDTO))
                .with(csrf())
        ).andExpect(status().isBadRequest)

        val suoritemerkintaList = suoritemerkintaRepository.findAll()
        assertThat(suoritemerkintaList).hasSize(databaseSizeBeforeUpdate)
    }

    @Test
    @Transactional
    fun updateAnotherUserSuoritemerkinta() {
        val erikoistuvaLaakari = ErikoistuvaLaakariHelper.createEntity(em)
        erikoistuvaLaakariRepository.saveAndFlush(erikoistuvaLaakari)

        initTest(erikoistuvaLaakari.getOpintooikeusKaytossa())

        val databaseSizeBeforeCreate = suoritemerkintaRepository.findAll().size

        val suoritemerkintaDTO = suoritemerkintaMapper.toDto(suoritemerkinta)
        restSuoritemerkintaMockMvc.perform(
            post("/api/erikoistuva-laakari/suoritemerkinnat")
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(suoritemerkintaDTO))
                .with(csrf())
        ).andExpect(status().is5xxServerError)

        val suoritemerkintaList = suoritemerkintaRepository.findAll()
        assertThat(suoritemerkintaList).hasSize(databaseSizeBeforeCreate)
    }

    @Test
    @Transactional
    fun updateLukittuSuoritemerkinta() {
        initTest()

        suoritemerkinta.lukittu = true
        suoritemerkintaRepository.saveAndFlush(suoritemerkinta)

        val databaseSizeBeforeUpdate = suoritemerkintaRepository.findAll().size

        // Päivitetään suoritemerkintä
        val id = suoritemerkinta.id
        assertNotNull(id)
        val updatedSuoritemerkinta = suoritemerkintaRepository.findById(id).get()
        em.detach(updatedSuoritemerkinta)

        updatedSuoritemerkinta.suorituspaiva = UPDATED_SUORITUSPAIVA
        updatedSuoritemerkinta.arviointiasteikonTaso = UPDATED_LUOTTAMUKSEN_TASO
        updatedSuoritemerkinta.vaativuustaso = UPDATED_VAATIVUUSTASO
        updatedSuoritemerkinta.lisatiedot = UPDATED_LISATIEDOT
        updatedSuoritemerkinta.lukittu = UPDATED_LUKITTU
        val suoritemerkintaDTO = suoritemerkintaMapper.toDto(updatedSuoritemerkinta)
        // Käytettyä arviointiasteikkoa ei voi päivittää.
        suoritemerkintaDTO.arviointiasteikko = null

        restSuoritemerkintaMockMvc.perform(
            put("/api/erikoistuva-laakari/suoritemerkinnat")
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(suoritemerkintaDTO))
                .with(csrf())
        ).andExpect(status().isBadRequest)

        val suoritemerkintaList = suoritemerkintaRepository.findAll()
        assertThat(suoritemerkintaList).hasSize(databaseSizeBeforeUpdate)
        val testSuoritemerkinta = suoritemerkintaList[suoritemerkintaList.size - 1]
        assertThat(testSuoritemerkinta.suorituspaiva).isEqualTo(DEFAULT_SUORITUSPAIVA)
        assertThat(testSuoritemerkinta.arviointiasteikonTaso).isEqualTo(DEFAULT_LUOTTAMUKSEN_TASO)
        assertThat(testSuoritemerkinta.vaativuustaso).isEqualTo(DEFAULT_VAATIVUUSTASO)
        assertThat(testSuoritemerkinta.lisatiedot).isEqualTo(DEFAULT_LISATIEDOT)
        assertThat(testSuoritemerkinta.lukittu).isEqualTo(true)
    }

    @Test
    @Transactional
    fun deleteSuoritemerkinta() {
        initTest()

        suoritemerkintaRepository.saveAndFlush(suoritemerkinta)

        val databaseSizeBeforeDelete = suoritemerkintaRepository.findAll().size

        restSuoritemerkintaMockMvc.perform(
            delete("/api/erikoistuva-laakari/suoritemerkinnat/{id}", suoritemerkinta.id)
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf())
        ).andExpect(status().isNoContent)

        val suoritemerkintaList = suoritemerkintaRepository.findAll()
        assertThat(suoritemerkintaList).hasSize(databaseSizeBeforeDelete - 1)
    }

    @Test
    @Transactional
    fun deleteAnotherUserSuoritemerkinta() {
        val erikoistuvaLaakari = ErikoistuvaLaakariHelper.createEntity(em)
        erikoistuvaLaakariRepository.saveAndFlush(erikoistuvaLaakari)

        initTest(erikoistuvaLaakari.getOpintooikeusKaytossa())

        suoritemerkintaRepository.saveAndFlush(suoritemerkinta)

        val databaseSizeBeforeDelete = suoritemerkintaRepository.findAll().size

        restSuoritemerkintaMockMvc.perform(
            delete("/api/erikoistuva-laakari/suoritemerkinnat/{id}", suoritemerkinta.id)
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf())
        ).andExpect(status().isNoContent)

        val suoritemerkintaList = suoritemerkintaRepository.findAll()
        assertThat(suoritemerkintaList).hasSize(databaseSizeBeforeDelete)
    }

    @Test
    @Transactional
    fun deleteLukittuSuoritemerkinta() {
        initTest()

        suoritemerkinta.lukittu = true
        suoritemerkintaRepository.saveAndFlush(suoritemerkinta)

        val databaseSizeBeforeDelete = suoritemerkintaRepository.findAll().size

        restSuoritemerkintaMockMvc.perform(
            delete("/api/erikoistuva-laakari/suoritemerkinnat/{id}", suoritemerkinta.id)
                .accept(MediaType.APPLICATION_JSON)
                .with(csrf())
        ).andExpect(status().isNoContent)

        val suoritemerkintaList = suoritemerkintaRepository.findAll()
        assertThat(suoritemerkintaList).hasSize(databaseSizeBeforeDelete)
    }

    @Test
    @Transactional
    fun getSuoritteetTable() {
        initTest()

        suoritemerkintaRepository.saveAndFlush(suoritemerkinta)

        val id = suoritemerkinta.id
        assertNotNull(id)

        val erikoistuvaLaakari = erikoistuvaLaakariRepository.findOneByKayttajaUserId(user.id!!)
        requireNotNull(erikoistuvaLaakari)
        erikoistuvaLaakari.getOpintooikeusKaytossa()?.erikoisala =
            suoritemerkinta.suorite?.kategoria?.erikoisala
        erikoistuvaLaakariRepository.saveAndFlush(erikoistuvaLaakari)

        restSuoritemerkintaMockMvc.perform(get("/api/erikoistuva-laakari/suoritteet-taulukko"))
            .andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$.suoritemerkinnat").value(Matchers.hasSize<Any>(1)))
            .andExpect(jsonPath("$.suoritemerkinnat[0].id").value(suoritemerkinta.id as Any))
            // Vain yksi suoritteen kategoria, koska toiseen voimassaolevaan ei ole liitetty yhtään suoritetta.
            .andExpect(jsonPath("$.suoritteenKategoriat").value(Matchers.hasSize<Any>(1)))
            .andExpect(
                jsonPath("$.suoritteenKategoriat[0].id")
                    .value(suoritemerkinta.suorite?.kategoria?.id as Any)
            )
    }

    @Test
    @Transactional
    fun getSuoritteetTableShouldReturnSuoritemerkintaOnlyForOpintooikeusKaytossa() {
        initTest()

        suoritemerkintaRepository.saveAndFlush(suoritemerkinta)

        val erikoistuvaLaakari = erikoistuvaLaakariRepository.findOneByKayttajaUserId(user.id!!)
        requireNotNull(erikoistuvaLaakari)
        val newOpintooikeus =
            OpintooikeusHelper.addOpintooikeusForErikoistuvaLaakari(em, erikoistuvaLaakari)
        OpintooikeusHelper.setOpintooikeusKaytossa(erikoistuvaLaakari, newOpintooikeus)

        val suoritemerkintaForAnotherOpintooikeus = createEntity(em, newOpintooikeus.erikoisala)
        val tyoskentelyjakso = TyoskentelyjaksoHelper.createEntity(em, user)
        em.persist(tyoskentelyjakso)

        suoritemerkintaForAnotherOpintooikeus.tyoskentelyjakso = tyoskentelyjakso
        suoritemerkintaForAnotherOpintooikeus.arviointiasteikko =
            erikoistuvaLaakari.getOpintooikeusKaytossa()?.opintoopas?.arviointiasteikko

        em.persist(suoritemerkintaForAnotherOpintooikeus)

        restSuoritemerkintaMockMvc.perform(get("/api/erikoistuva-laakari/suoritteet-taulukko"))
            .andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$.suoritemerkinnat").value(Matchers.hasSize<Any>(1)))
            .andExpect(
                jsonPath("$.suoritemerkinnat[0].id").value(
                    suoritemerkintaForAnotherOpintooikeus.id as Any
                )
            )
    }

    @Test
    @Transactional
    fun getSuoritemerkintaForm() {
        initTest()

        suoritemerkintaRepository.saveAndFlush(suoritemerkinta)

        val erikoistuvaLaakari = erikoistuvaLaakariRepository.findOneByKayttajaUserId(user.id!!)
        requireNotNull(erikoistuvaLaakari)
        erikoistuvaLaakari.getOpintooikeusKaytossa()?.erikoisala =
            suoritemerkinta.suorite?.kategoria?.erikoisala
        erikoistuvaLaakariRepository.saveAndFlush(erikoistuvaLaakari)

        restSuoritemerkintaMockMvc.perform(get("/api/erikoistuva-laakari/suoritemerkinta-lomake"))
            .andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$.tyoskentelyjaksot").value(Matchers.hasSize<Any>(1)))
            .andExpect(jsonPath("$.tyoskentelyjaksot[0].id").value(suoritemerkinta.tyoskentelyjakso?.id as Any))
            .andExpect(jsonPath("$.suoritteenKategoriat").value(Matchers.hasSize<Any>(1)))
            .andExpect(
                jsonPath("$.suoritteenKategoriat[0].id")
                    .value(suoritemerkinta.suorite?.kategoria?.id as Any)
            )
    }

    fun initTest(opintooikeus: Opintooikeus? = null) {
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

        suoritemerkinta = createEntity(em, erikoisala)

        val tyoskentelyjakso = TyoskentelyjaksoHelper.createEntity(
            em, user, opintooikeus = opintooikeus ?: Testisuhteet.opintooikeus(em, user)
        ).also(em::persist)

        suoritemerkinta.tyoskentelyjakso = tyoskentelyjakso
        suoritemerkinta.arviointiasteikko =
            tyoskentelyjakso.opintooikeus?.opintoopas?.arviointiasteikko
    }

    companion object {

        private val DEFAULT_SUORITUSPAIVA: LocalDate = LocalDate.ofEpochDay(0L)
        private val UPDATED_SUORITUSPAIVA: LocalDate = LocalDate.now(ZoneId.systemDefault())

        private const val DEFAULT_LUOTTAMUKSEN_TASO: Int = 1
        private const val UPDATED_LUOTTAMUKSEN_TASO: Int = 2

        private const val DEFAULT_VAATIVUUSTASO: Int = 1
        private const val UPDATED_VAATIVUUSTASO: Int = 2

        private const val DEFAULT_LISATIEDOT = "AAAAAAAAAA"
        private const val UPDATED_LISATIEDOT = "BBBBBBBBBB"
        private const val RICH_LISATIEDOT = "<p><strong>L&amp;T</strong><br />Lisätieto</p>"
        private const val UNSANITIZED_LISATIEDOT =
            """<p style="color:red"><strong>L&amp;T</strong><br />Lisätieto</p><img alt="Poistetaan">"""

        private const val DEFAULT_LUKITTU: Boolean = false
        private const val UPDATED_LUKITTU: Boolean = true

        @JvmStatic
        fun createEntity(
            em: EntityManager,
            erikoisala: Erikoisala? = null
        ): Suoritemerkinta {
            val suoritemerkinta = Suoritemerkinta(
                suorituspaiva = DEFAULT_SUORITUSPAIVA,
                arviointiasteikonTaso = DEFAULT_LUOTTAMUKSEN_TASO,
                vaativuustaso = DEFAULT_VAATIVUUSTASO,
                lisatiedot = DEFAULT_LISATIEDOT,
                lukittu = DEFAULT_LUKITTU
            )

            // Lisätään pakollinen tieto
            val suorite: Suorite
            if (em.findAll(Suorite::class).isEmpty()) {
                suorite = SuoriteHelper.createEntity(em, erikoisala)
                em.persist(suorite)
                em.flush()
            } else {
                suorite = em.findAll(Suorite::class)[0]
            }
            suoritemerkinta.suorite = suorite

            return suoritemerkinta
        }

        @JvmStatic
        fun createUpdatedEntity(em: EntityManager): Suoritemerkinta {
            val suoritemerkinta = Suoritemerkinta(
                suorituspaiva = UPDATED_SUORITUSPAIVA,
                arviointiasteikonTaso = UPDATED_LUOTTAMUKSEN_TASO,
                vaativuustaso = UPDATED_VAATIVUUSTASO,
                lisatiedot = UPDATED_LISATIEDOT,
                lukittu = UPDATED_LUKITTU
            )

            // Lisätään pakollinen tieto
            val suorite: Suorite
            if (em.findAll(Suorite::class).isEmpty()) {
                suorite = SuoriteHelper.createUpdatedEntity(em)
                em.persist(suorite)
                em.flush()
            } else {
                suorite = em.findAll(Suorite::class)[0]
            }
            suoritemerkinta.suorite = suorite

            return suoritemerkinta
        }
    }
}
