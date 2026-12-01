package fi.elsapalvelu.elsa.web.rest.common

import fi.elsapalvelu.elsa.ElsaBackendApp
import fi.elsapalvelu.elsa.domain.kayttaja.*
import fi.elsapalvelu.elsa.domain.perustiedot.Yliopisto
import fi.elsapalvelu.elsa.domain.perustiedot.YliopistoEnum
import fi.elsapalvelu.elsa.security.*
import fi.elsapalvelu.elsa.service.dto.kayttajahallinta.KayttajienYhdistaminenDTO
import fi.elsapalvelu.elsa.web.rest.ResourceIntegrationTestBase
import fi.elsapalvelu.elsa.web.rest.helpers.ErikoistuvaLaakariHelper
import fi.elsapalvelu.elsa.web.rest.helpers.KayttajaHelper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.saml2.provider.service.authentication.Saml2Authentication
import org.springframework.security.test.context.TestSecurityContextHolder
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Transactional

@SpringBootTest(classes = [ElsaBackendApp::class])
@Transactional
class AccountMergeSearchResourceIT : ResourceIntegrationTestBase() {
    private lateinit var omaYliopisto: Yliopisto
    private lateinit var toinenYliopisto: Yliopisto

    @BeforeEach
    fun initUniversities() {
        omaYliopisto = persistYliopisto(YliopistoEnum.TAMPEREEN_YLIOPISTO)
        toinenYliopisto = persistYliopisto(YliopistoEnum.ITA_SUOMEN_YLIOPISTO)
    }

    @ParameterizedTest
    @ValueSource(strings = [ERIKOISTUVA_LAAKARI, YEK_KOULUTETTAVA, "no-authorities"])
    fun clerkOnlyFindsTraineesWithStudyRightInOwnUniversity(role: String) {
        login(OPINTOHALLINNON_VIRKAILIJA)
        val omanYliopistonErikoistuja = luoErikoistuja(omaYliopisto, role)
        luoErikoistuja(toinenYliopisto, role)
        assertThat(search()).containsExactly(omanYliopistonErikoistuja.kayttaja!!.id)
    }

    @Test
    fun clerkDoesNotFindForeignTraineeThroughAdditionalTrainerRole() {
        login(OPINTOHALLINNON_VIRKAILIJA)
        val toisenYliopistonErikoistuja = luoErikoistuja(toinenYliopisto)
        toisenYliopistonErikoistuja.kayttaja!!.user!!.authorities.add(Authority(KOULUTTAJA))
        assertThat(search()).isEmpty()
        val result = testMockMvc.perform(get("/api/virkailija/erikoistujat-ja-kouluttajat")
            .param("nimi.contains", "MergeSearch"))
            .andExpect(status().isOk).andReturn()
        assertThat(objectMapper.readTree(result.response.contentAsString).path("page").path("totalElements").asLong()).isZero()
    }

    @Test
    fun clerkStillFindsTrainerWithoutTraineeAccount() {
        login(OPINTOHALLINNON_VIRKAILIJA)
        val kouluttaja = luoKayttaja(KOULUTTAJA)
        assertThat(search()).containsExactly(kouluttaja.id)
    }

    @Test
    fun trainerRoleCannotExposeTraineeAccountWithoutStudyRights() {
        login(OPINTOHALLINNON_VIRKAILIJA)
        val kouluttaja = luoKayttaja(KOULUTTAJA)
        persistAndFlush(ErikoistuvaLaakari(kayttaja = kouluttaja))
        assertThat(search()).isEmpty()
    }

    @Test
    fun traineeRoleWithoutStudyRightsCannotBypassRestrictionAsTrainer() {
        login(OPINTOHALLINNON_VIRKAILIJA)
        val kouluttaja = luoKayttaja(KOULUTTAJA)
        kouluttaja.user!!.authorities.add(Authority(ERIKOISTUVA_LAAKARI))
        assertThat(search()).isEmpty()
    }

    @Test
    fun anyOwnUniversityStudyRightQualifiesRegardlessOfActiveRightAndWithoutDuplicates() {
        login(OPINTOHALLINNON_VIRKAILIJA)
        val resident = luoErikoistuja(toinenYliopisto)
        val original = resident.opintooikeudet.first()
        repeat(2) { index ->
            val ownRight = Opintooikeus(
                yliopisto = omaYliopisto, kaytossa = false, erikoistuvaLaakari = resident,
                yliopistoOpintooikeusId = "merge-search-$index", tila = original.tila,
                opintooikeudenMyontamispaiva = original.opintooikeudenMyontamispaiva,
                opintooikeudenPaattymispaiva = original.opintooikeudenPaattymispaiva,
                viimeinenKatselupaiva = original.viimeinenKatselupaiva,
                osaamisenArvioinninOppaanPvm = original.osaamisenArvioinninOppaanPvm,
                erikoisala = original.erikoisala, opintoopas = original.opintoopas, asetus = original.asetus
            )
            persistAndFlush(ownRight)
        }
        assertThat(resident.aktiivinenOpintooikeus).isEqualTo(original.id)
        assertThat(search()).containsExactly(resident.kayttaja!!.id)
    }

    @Test
    fun adminWithAdditionalClerkRoleSeesAllUniversities() {
        login(TEKNINEN_PAAKAYTTAJA, lisarooli = OPINTOHALLINNON_VIRKAILIJA)
        val omanYliopistonErikoistuja = luoErikoistuja(omaYliopisto)
        val toisenYliopistonErikoistuja = luoErikoistuja(toinenYliopisto)
        // Multiple matching roles must not duplicate a result or inflate the count.
        toisenYliopistonErikoistuja.kayttaja!!.user!!.authorities.add(Authority(KOULUTTAJA))
        assertThat(search("tekninen-paakayttaja")).containsExactlyInAnyOrder(omanYliopistonErikoistuja.kayttaja!!.id, toisenYliopistonErikoistuja.kayttaja!!.id)
    }

    @Test
    fun activeClerkWithAdditionalAdminRoleRemainsRestricted() {
        login(OPINTOHALLINNON_VIRKAILIJA, lisarooli = TEKNINEN_PAAKAYTTAJA)
        val omanYliopistonErikoistuja = luoErikoistuja(omaYliopisto)
        luoErikoistuja(toinenYliopisto)
        assertThat(search()).containsExactly(omanYliopistonErikoistuja.kayttaja!!.id)
    }

    @Test
    fun clerkWithoutUniversityCannotPerformUnrestrictedSearch() {
        login(OPINTOHALLINNON_VIRKAILIJA, liitaYliopistoon = false)
        luoErikoistuja(toinenYliopisto)
        testMockMvc.perform(get("/api/virkailija/erikoistujat-ja-kouluttajat")
            .param("nimi.contains", "MergeSearch"))
            .andExpect(status().is5xxServerError)
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun virkailijaEiVoiYhdistaaTilejaKunJompikumpiErikoistujaOnToisessaYliopistossa(sailytettavaToisessaYliopistossa: Boolean) {
        login(OPINTOHALLINNON_VIRKAILIJA)
        val sailytettavaKayttaja = luoErikoistuja(if (sailytettavaToisessaYliopistossa) toinenYliopisto else omaYliopisto).kayttaja!!
        val poistettavaKayttaja = luoErikoistuja(if (sailytettavaToisessaYliopistossa) omaYliopisto else toinenYliopisto).kayttaja!!
        poistettavaKayttaja.user!!.authorities.add(Authority(KOULUTTAJA))
        poistettavaKayttaja.user!!.activeAuthority = Authority(KOULUTTAJA)

        varmistaEttaYhdistaminenEstettiin(sailytettavaKayttaja, poistettavaKayttaja)
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun virkailijaEiVoiYhdistaaVainToiseenYliopistoonLiitettyaKouluttajaa(liitosErikoisalanKautta: Boolean) {
        login(OPINTOHALLINNON_VIRKAILIJA)
        val erikoistuja = luoErikoistuja(omaYliopisto)
        val poistettavaKayttaja = luoKayttaja(KOULUTTAJA)
        if (liitosErikoisalanKautta) {
            poistettavaKayttaja.yliopistotAndErikoisalat.add(
                KayttajaYliopistoErikoisala(
                    kayttaja = poistettavaKayttaja, yliopisto = toinenYliopisto, erikoisala = erikoistuja.opintooikeudet.first().erikoisala
                )
            )
        } else {
            poistettavaKayttaja.yliopistot.add(toinenYliopisto)
        }

        varmistaEttaYhdistaminenEstettiin(erikoistuja.kayttaja!!, poistettavaKayttaja)
    }

    @Test
    fun virkailijanYliopistorajausPateeMyosPaakayttajanReitilla() {
        login(OPINTOHALLINNON_VIRKAILIJA, lisarooli = TEKNINEN_PAAKAYTTAJA)
        val sailytettavaKayttaja = luoErikoistuja(toinenYliopisto).kayttaja!!
        val poistettavaKayttaja = luoKayttaja(KOULUTTAJA)
        varmistaEttaYhdistaminenEstettiin(sailytettavaKayttaja, poistettavaKayttaja, roolipolku = "tekninen-paakayttaja")
    }

    @Test
    fun virkailijaIlmanYliopistoaEiVoiYhdistaaTileja() {
        login(OPINTOHALLINNON_VIRKAILIJA, liitaYliopistoon = false)
        varmistaEttaYhdistaminenEstettiin(luoErikoistuja(omaYliopisto).kayttaja!!, luoKayttaja(KOULUTTAJA))
    }

    @ParameterizedTest
    @ValueSource(strings = ["ei-liitosta", "yliopisto", "erikoisala"])
    fun virkailijaVoiYhdistaaOmanYliopistonErikoistujanSallittuunKouluttajaan(yliopistoliitos: String) {
        login(OPINTOHALLINNON_VIRKAILIJA)
        val erikoistuja = luoErikoistuja(omaYliopisto)
        val sailytettavaKayttaja = erikoistuja.kayttaja!!
        val poistettavaKayttaja = luoKayttaja(KOULUTTAJA)
        when (yliopistoliitos) {
            "yliopisto" -> poistettavaKayttaja.yliopistot.add(omaYliopisto)
            "erikoisala" -> poistettavaKayttaja.yliopistotAndErikoisalat.add(
                KayttajaYliopistoErikoisala(
                    kayttaja = poistettavaKayttaja, yliopisto = omaYliopisto, erikoisala = erikoistuja.opintooikeudet.first().erikoisala
                )
            )
        }

        yhdistaKayttajatilit(sailytettavaKayttaja, poistettavaKayttaja).andExpect(status().isOk)

        em.flush()
        em.clear()
        assertThat(em.find(Kayttaja::class.java, poistettavaKayttaja.id)).isNull()
        assertThat(em.find(User::class.java, sailytettavaKayttaja.user!!.id).email).isEqualTo("merge.scope@example.com")
    }

    private fun varmistaEttaYhdistaminenEstettiin(sailytettavaKayttaja: Kayttaja, poistettavaKayttaja: Kayttaja, roolipolku: String = "virkailija") {
        yhdistaKayttajatilit(sailytettavaKayttaja, poistettavaKayttaja, roolipolku).andExpect(status().isForbidden)

        em.clear()
        listOf(sailytettavaKayttaja, poistettavaKayttaja).forEach { kayttaja ->
            val tallennettu = em.find(Kayttaja::class.java, kayttaja.id)
            assertThat(tallennettu).isNotNull
            assertThat(tallennettu.user?.email).isEqualTo(kayttaja.user?.email)
        }
    }

    private fun yhdistaKayttajatilit(sailytettavaKayttaja: Kayttaja, poistettavaKayttaja: Kayttaja, roolipolku: String = "virkailija") =
        testMockMvc.perform(patch("/api/$roolipolku/yhdista-kayttajatilit")
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsBytes(KayttajienYhdistaminenDTO(sailytettavaKayttaja.id, poistettavaKayttaja.id, "merge.scope@example.com"))))

    private fun luoKayttaja(rooli: String): Kayttaja {
        val kayttajatili = KayttajaResourceWithMockUserIT.createEntity(
            nimi = "MergeSearch Candidate", authority = Authority(if (rooli == "no-authorities") ERIKOISTUVA_LAAKARI else rooli)
        ).apply {
            activeAuthority = if (rooli == "no-authorities") null else Authority(rooli)
            if (rooli == "no-authorities") authorities.clear()
        }
        persistAndFlush(kayttajatili)
        return KayttajaHelper.createEntity(em, kayttajatili).also { persistAndFlush(it) }
    }

    private fun luoErikoistuja(yliopisto: Yliopisto, rooli: String = ERIKOISTUVA_LAAKARI): ErikoistuvaLaakari {
        val kayttaja = luoKayttaja(rooli)
        return ErikoistuvaLaakariHelper.createEntity(em, user = kayttaja.user, yliopisto = yliopisto)
    }

    private fun login(rooli: String, lisarooli: String? = null, liitaYliopistoon: Boolean = true) {
        val kirjautuja = luoKayttaja(rooli)
        kirjautuja.user!!.firstName = "SearchCaller"
        if (liitaYliopistoon) kirjautuja.yliopistot.add(omaYliopisto)
        lisarooli?.let { kirjautuja.user!!.authorities.add(Authority(it)) }
        em.flush()
        TestSecurityContextHolder.getContext().authentication = Saml2Authentication(
            testSamlPrincipal(kirjautuja.user!!.id, emptyMap()), "test", listOfNotNull(rooli, lisarooli).map(::SimpleGrantedAuthority)
        )
    }

    private fun search(rolePath: String = "virkailija"): List<Long> {
        em.flush()
        val response = testMockMvc.perform(get("/api/$rolePath/erikoistujat-ja-kouluttajat")
            .param("nimi.contains", "MergeSearch").param("size", "100"))
            .andExpect(status().isOk).andReturn().response
        return objectMapper.readTree(response.contentAsString).path("content").map { it.path("kayttajaId").asLong() }
    }
}
