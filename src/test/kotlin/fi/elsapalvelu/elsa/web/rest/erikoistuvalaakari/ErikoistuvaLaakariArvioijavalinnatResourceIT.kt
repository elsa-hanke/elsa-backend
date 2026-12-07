package fi.elsapalvelu.elsa.web.rest.erikoistuvalaakari

import com.fasterxml.jackson.databind.JsonNode
import fi.elsapalvelu.elsa.ElsaBackendApp
import fi.elsapalvelu.elsa.domain.kayttaja.Authority
import fi.elsapalvelu.elsa.domain.kayttaja.Kayttaja
import fi.elsapalvelu.elsa.domain.kayttaja.KayttajaYliopistoErikoisala
import fi.elsapalvelu.elsa.domain.kayttaja.KayttajatilinTila
import fi.elsapalvelu.elsa.domain.kayttaja.Opintooikeus
import fi.elsapalvelu.elsa.domain.perustiedot.YliopistoEnum
import fi.elsapalvelu.elsa.security.ERIKOISTUVA_LAAKARI
import fi.elsapalvelu.elsa.security.KOULUTTAJA
import fi.elsapalvelu.elsa.security.VASTUUHENKILO
import fi.elsapalvelu.elsa.web.rest.ResourceIntegrationTestBase
import fi.elsapalvelu.elsa.web.rest.common.KayttajaResourceWithMockUserIT
import fi.elsapalvelu.elsa.web.rest.helpers.ErikoisalaHelper
import fi.elsapalvelu.elsa.web.rest.helpers.KayttajaHelper
import fi.elsapalvelu.elsa.web.rest.helpers.Testisuhteet
import jakarta.persistence.EntityNotFoundException
import org.assertj.core.api.Assertions.assertThat
import org.hibernate.SessionFactory
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Transactional

@SpringBootTest(classes = [ElsaBackendApp::class])
@Transactional
class ErikoistuvaLaakariArvioijavalinnatResourceIT : ResourceIntegrationTestBase() {
    private lateinit var opintooikeus: Opintooikeus

    @BeforeEach
    fun alustaErikoistuva() {
        val erikoisala = ErikoisalaHelper.createEntity(nimi = "Arvioijavalintojen erikoisala").also(em::persist)
        val erikoistuva = initErikoistuvaLaakari(erikoisala = erikoisala)
        opintooikeus = requireNotNull(erikoistuva.getOpintooikeusKaytossa())
        setSecurityContext(requireNotNull(erikoistuva.kayttaja?.user?.id), ERIKOISTUVA_LAAKARI)
    }

    @ParameterizedTest
    @EnumSource(Rajapinta::class)
    fun `arvioijat rajataan erikoisalan yliopiston roolin ja tilan perusteella`(rajapinta: Rajapinta) {
        val muuYliopisto = Testisuhteet.yliopisto(em, YliopistoEnum.HELSINGIN_YLIOPISTO)
        val muuErikoisala = ErikoisalaHelper.createUpdatedEntity().also(em::persist)
        val kouluttaja = luoKayttaja(KOULUTTAJA).lisaaErikoisala()
        val muunYliopistonKouluttaja = luoKayttaja(KOULUTTAJA).lisaaErikoisala { yliopisto = muuYliopisto }
        val vastuuhenkilo = luoKayttaja(VASTUUHENKILO).lisaaErikoisala()
        val kutsuttu = luoKayttaja(KOULUTTAJA).lisaaErikoisala().apply { tila = KayttajatilinTila.KUTSUTTU }
        luoKayttaja(KOULUTTAJA).lisaaErikoisala { erikoisala = muuErikoisala }
        luoKayttaja(VASTUUHENKILO).lisaaErikoisala { yliopisto = muuYliopisto }
        luoKayttaja(KOULUTTAJA).lisaaErikoisala().tila = KayttajatilinTila.PASSIIVINEN
        luoKayttaja().lisaaErikoisala()
        flushClear()

        assertThat(arvioijienTunnisteet(rajapinta).toSet()).containsExactlyInAnyOrder(
            kouluttaja.id, muunYliopistonKouluttaja.id, vastuuhenkilo.id, kutsuttu.id
        )
    }

    @ParameterizedTest
    @EnumSource(Rajapinta::class)
    fun `arvioijalla on valintalistan käyttämät kentät`(rajapinta: Rajapinta) {
        val kouluttaja = luoKayttaja(KOULUTTAJA).lisaaErikoisala()
        val kouluttajanId = requireNotNull(kouluttaja.id)
        val sahkoposti = kouluttaja.user?.email
        flushClear()

        val arvioija = arvioijat(rajapinta).single()
        assertThat(arvioija.path("id").asLong()).isEqualTo(kouluttajanId)
        assertThat(arvioija.path("nimi").asText()).isEqualTo("Testi Arvioija")
        assertThat(arvioija.path("etunimi").asText()).isEqualTo("Testi")
        assertThat(arvioija.path("sukunimi").asText()).isEqualTo("Arvioija")
        assertThat(arvioija.path("sahkoposti").asText()).isEqualTo(sahkoposti)
        assertThat(arvioija.path("nimike").asText()).isEqualTo(KayttajaHelper.DEFAULT_NIMIKE)
    }

    @Test
    fun `ilman käytössä olevaa opinto-oikeutta vain arvioijalista palauttaa tyhjän listan`() {
        luoKayttaja(KOULUTTAJA).lisaaErikoisala()
        opintooikeus.kaytossa = false
        flushClear()

        assertThat(arvioijienTunnisteet(Rajapinta.ARVIOIJALISTA)).isEmpty()
        listOf(Rajapinta.RAJAIMET, Rajapinta.ARVIOINTIPYYNTO).forEach { rajapinta ->
            testMockMvc.perform(get(rajapinta.polku))
                .andExpect(status().isInternalServerError)
                .andExpect { assertThat(it.resolvedException).isInstanceOf(EntityNotFoundException::class.java) }
        }
    }

    @ParameterizedTest
    @EnumSource(Rajapinta::class)
    fun `arvioija palautuu vain kerran usealla roolilla tai yliopistolla`(rajapinta: Rajapinta) {
        val muuYliopisto = Testisuhteet.yliopisto(em, YliopistoEnum.HELSINGIN_YLIOPISTO)
        val kahdenYliopistonKouluttaja = luoKayttaja(KOULUTTAJA).lisaaErikoisala()
            .lisaaErikoisala { yliopisto = muuYliopisto }
        val kahdenRoolinArvioija = luoKayttaja(KOULUTTAJA, VASTUUHENKILO).lisaaErikoisala()
        flushClear()

        assertThat(arvioijienTunnisteet(rajapinta))
            .containsExactlyInAnyOrder(kahdenYliopistonKouluttaja.id, kahdenRoolinArvioija.id)
    }

    @ParameterizedTest
    @EnumSource(Rajapinta::class)
    fun `valintalista sisältää vain näyttöön ja valintaan tarvittavat kentät`(rajapinta: Rajapinta) {
        luoKayttaja(KOULUTTAJA).lisaaErikoisala()
        flushClear()

        assertThat(arvioijat(rajapinta).single().fieldNames().asSequence().toList())
            .containsExactlyInAnyOrder("id", "nimi", "etunimi", "sukunimi", "sahkoposti", "nimike")
    }

    @Test
    fun `arvioijalistan kyselymäärä ei kasva arvioijien määrän mukana`() {
        val pieniLista = 3
        val suuriLista = 30
        repeat(pieniLista) { luoKayttaja(KOULUTTAJA).lisaaErikoisala() }

        val pienenListanKyselyt = arvioijalistanKyselymaara(pieniLista)
        repeat(suuriLista - pieniLista) { luoKayttaja(KOULUTTAJA).lisaaErikoisala() }

        val suurenListanKyselyt = arvioijalistanKyselymaara(suuriLista)
        assertThat(pienenListanKyselyt).isPositive()
        assertThat(suurenListanKyselyt).isEqualTo(pienenListanKyselyt)
    }

    private fun luoKayttaja(vararg roolit: String): Kayttaja {
        val user = KayttajaResourceWithMockUserIT.createEntity(nimi = "Testi Arvioija").apply {
            authorities = roolit.mapTo(mutableSetOf(), ::Authority)
        }
        em.persist(user)
        return KayttajaHelper.createEntity(em, user).also(em::persist)
    }

    private fun Kayttaja.lisaaErikoisala(
        muuta: KayttajaYliopistoErikoisala.() -> Unit = {}
    ): Kayttaja = apply {
        em.persist(
            KayttajaYliopistoErikoisala(kayttaja = this, yliopisto = opintooikeus.yliopisto, erikoisala = opintooikeus.erikoisala)
                .apply(muuta)
        )
    }

    private fun arvioijienTunnisteet(rajapinta: Rajapinta) =
        arvioijat(rajapinta).map { it.path("id").asLong() }

    private fun arvioijat(rajapinta: Rajapinta): JsonNode {
        val response = testMockMvc.perform(get(rajapinta.polku)).andExpect(status().isOk).andReturn().response
        val body = objectMapper.readTree(response.contentAsByteArray)
        val list = rajapinta.listanKentta?.let(body::path) ?: body
        assertThat(list.isArray).isTrue()
        return list
    }

    private fun arvioijalistanKyselymaara(odotettuKoko: Int): Long {
        flushClear()
        val statistics = em.entityManagerFactory.unwrap(SessionFactory::class.java).statistics
        val enabled = statistics.isStatisticsEnabled
        statistics.isStatisticsEnabled = true
        return try {
            val before = statistics.prepareStatementCount
            assertThat(arvioijienTunnisteet(Rajapinta.ARVIOIJALISTA)).hasSize(odotettuKoko)
            statistics.prepareStatementCount - before
        } finally {
            statistics.isStatisticsEnabled = enabled
        }
    }

    enum class Rajapinta(val polku: String, val listanKentta: String? = null) {
        ARVIOIJALISTA("/api/erikoistuva-laakari/kouluttajat-vastuuhenkilot"),
        RAJAIMET("/api/erikoistuva-laakari/suoritusarvioinnit-rajaimet", "kouluttajatAndVastuuhenkilot"),
        ARVIOINTIPYYNTO("/api/erikoistuva-laakari/arviointipyynto-lomake", "kouluttajatAndVastuuhenkilot")
    }
}
