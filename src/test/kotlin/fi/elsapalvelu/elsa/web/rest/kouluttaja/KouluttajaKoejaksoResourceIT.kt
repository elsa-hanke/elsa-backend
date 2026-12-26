package fi.elsapalvelu.elsa.web.rest.kouluttaja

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
import fi.elsapalvelu.elsa.domain.perustiedot.YliopistoEnum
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
import fi.elsapalvelu.elsa.security.KOULUTTAJA
import fi.elsapalvelu.elsa.service.dto.enumeration.*
import fi.elsapalvelu.elsa.service.mapper.*
import fi.elsapalvelu.elsa.service.mapper.koejakso.*
import fi.elsapalvelu.elsa.service.mapper.tyoskentely.*
import fi.elsapalvelu.elsa.service.mapper.arviointi.*
import fi.elsapalvelu.elsa.service.mapper.suoritteet.*
import fi.elsapalvelu.elsa.service.mapper.koulutus.*
import fi.elsapalvelu.elsa.service.mapper.seuranta.*
import fi.elsapalvelu.elsa.service.mapper.valmistuminen.*
import fi.elsapalvelu.elsa.service.mapper.kayttaja.*
import fi.elsapalvelu.elsa.service.mapper.perustiedot.*
import fi.elsapalvelu.elsa.web.rest.ResourceIntegrationTestBase
import fi.elsapalvelu.elsa.web.rest.common.KayttajaResourceWithMockUserIT
import fi.elsapalvelu.elsa.web.rest.convertObjectToJsonBytes
import fi.elsapalvelu.elsa.web.rest.helpers.*
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.*
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import kotlin.test.assertNotNull

private const val RICH_VAHVUUDET = "<p><strong>Vuorovaikutus &amp; palaute</strong><br />◦ Potilastyö</p>"
private const val UNSANITIZED_VAHVUUDET = RICH_VAHVUUDET + "<script>ignored</script>"
private const val RICH_KEHITTAMISTOIMENPITEET = "<p><strong>Ohjaus &amp; seuranta</strong><br />Seuraava tapaaminen</p>"
private const val UNSANITIZED_KEHITTAMISTOIMENPITEET = RICH_KEHITTAMISTOIMENPITEET + "<script>ignored</script>"

@SpringBootTest(classes = [ElsaBackendApp::class])
@Transactional
class KouluttajaKoejaksoResourceIT : ResourceIntegrationTestBase() {

    @Autowired private lateinit var koejaksonKoulutussopimusRepository: KoejaksonKoulutussopimusRepository
    @Autowired private lateinit var koejaksonAloituskeskusteluRepository: KoejaksonAloituskeskusteluRepository
    @Autowired private lateinit var koejaksonValiarviointiRepository: KoejaksonValiarviointiRepository
    @Autowired private lateinit var koejaksonKehittamistoimenpiteetRepository: KoejaksonKehittamistoimenpiteetRepository
    @Autowired private lateinit var koejaksonLoppukeskusteluRepository: KoejaksonLoppukeskusteluRepository
    @Autowired private lateinit var koejaksonKoulutussopimusMapper: KoejaksonKoulutussopimusMapper
    @Autowired private lateinit var koejaksonAloituskeskusteluMapper: KoejaksonAloituskeskusteluMapper
    @Autowired private lateinit var koejaksonValiarviointiMapper: KoejaksonValiarviointiMapper
    @Autowired private lateinit var koejaksonKehittamistoimenpiteetMapper: KoejaksonKehittamistoimenpiteetMapper
    @Autowired private lateinit var koejaksonLoppukeskusteluMapper: KoejaksonLoppukeskusteluMapper

    private lateinit var koejaksonKoulutussopimus: KoejaksonKoulutussopimus
    private lateinit var koejaksonAloituskeskustelu: KoejaksonAloituskeskustelu
    private lateinit var koejaksonValiarviointi: KoejaksonValiarviointi
    private lateinit var koejaksonKehittamistoimenpiteet: KoejaksonKehittamistoimenpiteet
    private lateinit var koejaksonLoppukeskustelu: KoejaksonLoppukeskustelu

    @Test
    fun getKoejaksotByKouluttaja() {
        initTest()
        koejaksonKoulutussopimus.vastuuhenkiloHyvaksynyt = true
        koejaksonKoulutussopimusRepository.saveAndFlush(koejaksonKoulutussopimus)
        koejaksonAloituskeskustelu.lahiesimiesHyvaksynyt = true
        koejaksonAloituskeskustelu.lahiesimiehenKuittausaika = LocalDate.now()
        koejaksonAloituskeskusteluRepository.saveAndFlush(koejaksonAloituskeskustelu)
        koejaksonValiarviointi.lahiesimiesHyvaksynyt = true
        koejaksonValiarviointi.kehittamistoimenpiteet = KoejaksonVaiheetHelper.DEFAULT_KEHITTAMISTOIMENPITEET
        koejaksonValiarviointiRepository.saveAndFlush(koejaksonValiarviointi)
        koejaksonKehittamistoimenpiteet.lahiesimiesHyvaksynyt = true
        koejaksonKehittamistoimenpiteetRepository.saveAndFlush(koejaksonKehittamistoimenpiteet)
        testMockMvc.perform(get("/api/kouluttaja/koejaksot")).andExpect(status().isOk).andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE))
            .andExpect(jsonPath("$[0].id").value(koejaksonLoppukeskustelu.id)).andExpect(jsonPath("$[0].tila").value(KoejaksoTila.ODOTTAA_HYVAKSYNTAA.name))
            .andExpect(jsonPath("$[0].tyyppi").value(KoejaksoTyyppi.LOPPUKESKUSTELU.name))
            .andExpect(jsonPath("$[0].erikoistuvanNimi").value(koejaksonLoppukeskustelu.opintooikeus?.erikoistuvaLaakari?.kayttaja?.getNimi()))
            .andExpect(jsonPath("$[0].hyvaksytytVaiheet[0].id").value(koejaksonKehittamistoimenpiteet.id))
            .andExpect(jsonPath("$[0].hyvaksytytVaiheet[0].tyyppi").value("KEHITTAMISTOIMENPITEET"))
            .andExpect(jsonPath("$[0].hyvaksytytVaiheet[1].id").value(koejaksonValiarviointi.id))
            .andExpect(jsonPath("$[0].hyvaksytytVaiheet[1].tyyppi").value("VALIARVIOINTI"))
            .andExpect(jsonPath("$[0].hyvaksytytVaiheet[2].id").value(koejaksonAloituskeskustelu.id))
            .andExpect(jsonPath("$[0].hyvaksytytVaiheet[2].tyyppi").value("ALOITUSKESKUSTELU"))
            .andExpect(jsonPath("$[1].id").value(koejaksonKoulutussopimus.id)).andExpect(jsonPath("$[1].tila").value(KoejaksoTila.HYVAKSYTTY.name))
            .andExpect(jsonPath("$[1].tyyppi").value("KOULUTUSSOPIMUS"))
            .andExpect(jsonPath("$[1].erikoistuvanNimi").value(koejaksonKoulutussopimus.opintooikeus?.erikoistuvaLaakari?.kayttaja?.getNimi()))
    }

    @Test
    fun getKoulutussopimus() {
        initTest()
        assertNotNull(koejaksonKoulutussopimus.id)
        testMockMvc.perform(get("/api/kouluttaja/koejakso/koulutussopimus/{id}", koejaksonKoulutussopimus.id))
            .andExpect(status().isOk).andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE)).andExpect(jsonPath("$.id").value(koejaksonKoulutussopimus.id))
            .andExpect(jsonPath("$.erikoistuvanNimi").value(koejaksonKoulutussopimus.opintooikeus?.erikoistuvaLaakari?.kayttaja?.getNimi()))
            .andExpect(jsonPath("$.erikoistuvanOpiskelijatunnus").value(koejaksonKoulutussopimus.opintooikeus?.opiskelijatunnus))
            .andExpect(jsonPath("$.erikoistuvanYliopisto").value(koejaksonKoulutussopimus.opintooikeus?.yliopisto?.nimi.toString()))
            .andExpect(jsonPath("$.erikoistuvanPuhelinnumero").value(koejaksonKoulutussopimus.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.phoneNumber))
            .andExpect(jsonPath("$.erikoistuvanSahkoposti").value(koejaksonKoulutussopimus.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.email))
            .andExpect(jsonPath("$.lahetetty").value(koejaksonKoulutussopimus.lahetetty))
            .andExpect(jsonPath("$.vastuuhenkilo.id").value(koejaksonKoulutussopimus.vastuuhenkilo?.id)).andExpect(jsonPath("$.korjausehdotus").isEmpty)
    }

    @Test
    fun getAloituskeskustelu() {
        initTest()
        assertNotNull(koejaksonAloituskeskustelu.id)
        testMockMvc.perform(get("/api/kouluttaja/koejakso/aloituskeskustelu/{id}", koejaksonAloituskeskustelu.id))
            .andExpect(status().isOk).andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE)).andExpect(jsonPath("$.id").value(koejaksonAloituskeskustelu.id))
            .andExpect(jsonPath("$.erikoistuvanNimi").value(koejaksonAloituskeskustelu.opintooikeus?.erikoistuvaLaakari?.kayttaja?.getNimi()))
            .andExpect(jsonPath("$.erikoistuvanOpiskelijatunnus").value(koejaksonAloituskeskustelu.opintooikeus?.opiskelijatunnus))
            .andExpect(jsonPath("$.erikoistuvanYliopisto").value(koejaksonAloituskeskustelu.opintooikeus?.yliopisto?.nimi.toString()))
            .andExpect(jsonPath("$.erikoistuvanSahkoposti").value(koejaksonAloituskeskustelu.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.email))
            .andExpect(jsonPath("$.lahetetty").value(koejaksonAloituskeskustelu.lahetetty))
            .andExpect(jsonPath("$.lahikouluttaja.id").value(koejaksonAloituskeskustelu.lahikouluttaja?.id))
            .andExpect(jsonPath("$.lahiesimies.id").value(koejaksonAloituskeskustelu.lahiesimies?.id)).andExpect(jsonPath("$.korjausehdotus").isEmpty)
    }

    @Nested
    inner class ValiarvioinninJaJatkovaiheidenHaku {
        @Test
        fun getValiarviointi() {
            initTest()
            koejaksonValiarviointi.vahvuudet = UNSANITIZED_VAHVUUDET
            koejaksonValiarviointi.kehittamistoimenpiteet = UNSANITIZED_KEHITTAMISTOIMENPITEET
            koejaksonValiarviointiRepository.saveAndFlush(koejaksonValiarviointi)
            assertNotNull(koejaksonValiarviointi.id)
            testMockMvc.perform(get("/api/kouluttaja/koejakso/valiarviointi/{id}", koejaksonValiarviointi.id))
                .andExpect(status().isOk).andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE)).andExpect(jsonPath("$.id").value(koejaksonValiarviointi.id))
                .andExpect(jsonPath("$.vahvuudet").value(RICH_VAHVUUDET))
                .andExpect(jsonPath("$.kehittamistoimenpiteet").value(RICH_KEHITTAMISTOIMENPITEET))
                .andExpect(jsonPath("$.erikoistuvanNimi").value(koejaksonValiarviointi.opintooikeus?.erikoistuvaLaakari?.kayttaja?.getNimi()))
                .andExpect(jsonPath("$.erikoistuvanOpiskelijatunnus").value(koejaksonValiarviointi.opintooikeus?.opiskelijatunnus))
                .andExpect(jsonPath("$.erikoistuvanYliopisto").value(koejaksonValiarviointi.opintooikeus?.yliopisto?.nimi.toString()))
                .andExpect(jsonPath("$.lahikouluttaja.id").value(koejaksonValiarviointi.lahikouluttaja?.id as Any))
                .andExpect(jsonPath("$.lahiesimies.id").value(koejaksonValiarviointi.lahiesimies?.id as Any)).andExpect(jsonPath("$.korjausehdotus").isEmpty)
        }

        @Test
        fun getKehittamistoimenpiteet() {
            initTest()
            koejaksonValiarviointi.kehittamistoimenpiteet = UNSANITIZED_KEHITTAMISTOIMENPITEET
            koejaksonValiarviointiRepository.saveAndFlush(koejaksonValiarviointi)
            assertNotNull(koejaksonKehittamistoimenpiteet.id)
            testMockMvc.perform(get("/api/kouluttaja/koejakso/kehittamistoimenpiteet/{id}", koejaksonKehittamistoimenpiteet.id))
                .andExpect(status().isOk).andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE)).andExpect(jsonPath("$.id").value(koejaksonKehittamistoimenpiteet.id))
                .andExpect(jsonPath("$.kehittamistoimenpiteetKuvaus").value(RICH_KEHITTAMISTOIMENPITEET))
                .andExpect(jsonPath("$.erikoistuvanNimi").value(koejaksonKehittamistoimenpiteet.opintooikeus?.erikoistuvaLaakari?.kayttaja?.getNimi()))
                .andExpect(jsonPath("$.erikoistuvanOpiskelijatunnus").value(koejaksonKehittamistoimenpiteet.opintooikeus?.opiskelijatunnus))
                .andExpect(jsonPath("$.erikoistuvanYliopisto").value(koejaksonKehittamistoimenpiteet.opintooikeus?.yliopisto?.nimi.toString()))
                .andExpect(jsonPath("$.lahikouluttaja.id").value(koejaksonKehittamistoimenpiteet.lahikouluttaja?.id))
                .andExpect(jsonPath("$.lahiesimies.id").value(koejaksonKehittamistoimenpiteet.lahiesimies?.id)).andExpect(jsonPath("$.korjausehdotus").isEmpty)
        }

        @Test
        fun getLoppukeskustelu() {
            initTest()
            koejaksonValiarviointi.vahvuudet = UNSANITIZED_VAHVUUDET
            koejaksonValiarviointi.kehittamistoimenpiteet = UNSANITIZED_KEHITTAMISTOIMENPITEET
            koejaksonValiarviointiRepository.saveAndFlush(koejaksonValiarviointi)
            assertNotNull(koejaksonLoppukeskustelu.id)
            testMockMvc.perform(get("/api/kouluttaja/koejakso/loppukeskustelu/{id}", koejaksonLoppukeskustelu.id))
                .andExpect(status().isOk).andExpect(content().contentType(MediaType.APPLICATION_JSON_VALUE)).andExpect(jsonPath("$.id").value(koejaksonLoppukeskustelu.id))
                .andExpect(jsonPath("$.vahvuudet").value(RICH_VAHVUUDET))
                .andExpect(jsonPath("$.kehittamistoimenpiteet").value(RICH_KEHITTAMISTOIMENPITEET))
                .andExpect(jsonPath("$.erikoistuvanNimi").value(koejaksonLoppukeskustelu.opintooikeus?.erikoistuvaLaakari?.kayttaja?.getNimi()))
                .andExpect(jsonPath("$.erikoistuvanOpiskelijatunnus").value(koejaksonLoppukeskustelu.opintooikeus?.opiskelijatunnus))
                .andExpect(jsonPath("$.erikoistuvanYliopisto").value(koejaksonLoppukeskustelu.opintooikeus?.yliopisto?.nimi.toString()))
                .andExpect(jsonPath("$.lahikouluttaja.id").value(koejaksonLoppukeskustelu.lahikouluttaja?.id))
                .andExpect(jsonPath("$.lahiesimies.id").value(koejaksonLoppukeskustelu.lahiesimies?.id)).andExpect(jsonPath("$.korjausehdotus").isEmpty)
        }
    }

    @Test
    fun ackKoulutussopimusInProgress() {
        initTest()
        koejaksonKoulutussopimus.lahetetty = false
        koejaksonKoulutussopimusRepository.saveAndFlush(koejaksonKoulutussopimus)
        val databaseSizeBeforeUpdate = koejaksonKoulutussopimusRepository.findAll().size
        assertNotNull(koejaksonKoulutussopimus.id)
        val updatedKoulutussopimus = koejaksonKoulutussopimusRepository.findById(koejaksonKoulutussopimus.id!!).get()
        val koulutussopimusDTO = koejaksonKoulutussopimusMapper.toDto(updatedKoulutussopimus)
        koulutussopimusDTO.kouluttajat?.forEach {
            it.lahiosoite = KoejaksonVaiheetHelper.UPDATED_LAHIOSOITE
            it.toimipaikka = KoejaksonVaiheetHelper.UPDATED_TOIMIPAIKKA
            it.postitoimipaikka = KoejaksonVaiheetHelper.UPDATED_POSTITOIMIPAIKKA
            it.sopimusHyvaksytty = true
        }
        testMockMvc.perform(put("/api/kouluttaja/koejakso/koulutussopimus").contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(koulutussopimusDTO)).with(csrf())).andExpect(status().isBadRequest)
        assertThat(koejaksonKoulutussopimusRepository.findAll()).hasSize(databaseSizeBeforeUpdate)
    }

    @Test
    fun ackKoulutussopimus() {
        initTest()
        val databaseSizeBeforeUpdate = koejaksonKoulutussopimusRepository.findAll().size
        assertNotNull(koejaksonKoulutussopimus.id)
        val updatedKoulutussopimus = koejaksonKoulutussopimusRepository.findById(koejaksonKoulutussopimus.id!!).get()
        val koulutussopimusDTO = koejaksonKoulutussopimusMapper.toDto(updatedKoulutussopimus)
        koulutussopimusDTO.kouluttajat?.forEach {
            it.puhelin = KoejaksonVaiheetHelper.UPDATED_PHONE
            it.lahiosoite = KoejaksonVaiheetHelper.UPDATED_LAHIOSOITE
            it.toimipaikka = KoejaksonVaiheetHelper.UPDATED_TOIMIPAIKKA
            it.postitoimipaikka = KoejaksonVaiheetHelper.UPDATED_POSTITOIMIPAIKKA
            it.sopimusHyvaksytty = true
        }

        testMockMvc.perform(put("/api/kouluttaja/koejakso/koulutussopimus").contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(koulutussopimusDTO)).with(csrf())).andExpect(status().isOk)

        val koulutussopimusList = koejaksonKoulutussopimusRepository.findAll()
        assertThat(koulutussopimusList).hasSize(databaseSizeBeforeUpdate)
        val testKoulutussopimus = koulutussopimusList[koulutussopimusList.size - 1]
        assertThat(testKoulutussopimus.korjausehdotus).isNull()
        assertThat(testKoulutussopimus.kouluttajat).hasSize(1)
        val testKouluttaja = testKoulutussopimus.kouluttajat?.iterator()?.next()
        assertThat(testKouluttaja?.kouluttaja?.user?.phoneNumber).isEqualTo(KoejaksonVaiheetHelper.UPDATED_PHONE)
        assertThat(testKouluttaja?.lahiosoite).isEqualTo(KoejaksonVaiheetHelper.UPDATED_LAHIOSOITE)
        assertThat(testKouluttaja?.toimipaikka).isEqualTo(KoejaksonVaiheetHelper.UPDATED_TOIMIPAIKKA)
        assertThat(testKouluttaja?.postitoimipaikka).isEqualTo(KoejaksonVaiheetHelper.UPDATED_POSTITOIMIPAIKKA)
        assertThat(testKouluttaja?.sopimusHyvaksytty).isEqualTo(true)
        assertThat(testKouluttaja?.kuittausaika).isNotNull
    }

    @Test
    fun declineKoulutussopimus() {
        initTest()
        val databaseSizeBeforeUpdate = koejaksonKoulutussopimusRepository.findAll().size
        assertNotNull(koejaksonKoulutussopimus.id)
        val updatedKoulutussopimus = koejaksonKoulutussopimusRepository.findById(koejaksonKoulutussopimus.id!!).get()
        val koulutussopimusDTO = koejaksonKoulutussopimusMapper.toDto(updatedKoulutussopimus)
        koulutussopimusDTO.korjausehdotus = KoejaksonVaiheetHelper.UPDATED_KORJAUSEHDOTUS
        koulutussopimusDTO.kouluttajat?.forEach {
            it.puhelin = KoejaksonVaiheetHelper.UPDATED_PHONE
            it.lahiosoite = KoejaksonVaiheetHelper.UPDATED_LAHIOSOITE
            it.toimipaikka = KoejaksonVaiheetHelper.UPDATED_TOIMIPAIKKA
            it.postitoimipaikka = KoejaksonVaiheetHelper.UPDATED_POSTITOIMIPAIKKA
            it.sopimusHyvaksytty = false
        }

        testMockMvc.perform(put("/api/kouluttaja/koejakso/koulutussopimus").contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(koulutussopimusDTO)).with(csrf())).andExpect(status().isOk)

        val koulutussopimusList = koejaksonKoulutussopimusRepository.findAll()
        assertThat(koulutussopimusList).hasSize(databaseSizeBeforeUpdate)
        val testKoulutussopimus = koulutussopimusList[koulutussopimusList.size - 1]
        assertThat(testKoulutussopimus.korjausehdotus).isEqualTo(KoejaksonVaiheetHelper.UPDATED_KORJAUSEHDOTUS)
        assertThat(testKoulutussopimus.lahetetty).isEqualTo(false)
        assertThat(testKoulutussopimus.kouluttajat).hasSize(1)
        val testKouluttaja = testKoulutussopimus.kouluttajat?.iterator()?.next()
        assertThat(testKouluttaja?.kouluttaja?.user?.phoneNumber).isEqualTo(KoejaksonVaiheetHelper.UPDATED_PHONE)
        assertThat(testKouluttaja?.lahiosoite).isEqualTo(KoejaksonVaiheetHelper.UPDATED_LAHIOSOITE)
        assertThat(testKouluttaja?.toimipaikka).isEqualTo(KoejaksonVaiheetHelper.UPDATED_TOIMIPAIKKA)
        assertThat(testKouluttaja?.postitoimipaikka).isEqualTo(KoejaksonVaiheetHelper.UPDATED_POSTITOIMIPAIKKA)
        assertThat(testKouluttaja?.sopimusHyvaksytty).isEqualTo(false)
        assertThat(testKouluttaja?.kuittausaika).isNull()
    }

    @Test
    fun ackAloituskeskusteluInProgress() {
        initTest()
        koejaksonAloituskeskustelu.lahetetty = false
        koejaksonAloituskeskusteluRepository.saveAndFlush(koejaksonAloituskeskustelu)

        val databaseSizeBeforeUpdate = koejaksonAloituskeskusteluRepository.findAll().size
        assertNotNull(koejaksonAloituskeskustelu.id)
        val updatedAloituskeskustelu = koejaksonAloituskeskusteluRepository.findById(koejaksonAloituskeskustelu.id!!).get()
        em.detach(updatedAloituskeskustelu)
        updatedAloituskeskustelu.lahikouluttajaHyvaksynyt = true
        updatedAloituskeskustelu.lahikouluttajanKuittausaika = LocalDate.now()
        val aloituskeskusteluDTO = koejaksonAloituskeskusteluMapper.toDto(updatedAloituskeskustelu)
        testMockMvc.perform(put("/api/kouluttaja/koejakso/aloituskeskustelu").contentType(MediaType.APPLICATION_JSON)
            .content(convertObjectToJsonBytes(aloituskeskusteluDTO)).with(csrf())).andExpect(status().isBadRequest)
        val aloituskeskusteluList = koejaksonAloituskeskusteluRepository.findAll()
        assertThat(aloituskeskusteluList).hasSize(databaseSizeBeforeUpdate)
    }

    @Test
    fun ackAloituskeskusteluKouluttaja() {
        initTest()
        val databaseSizeBeforeUpdate = koejaksonAloituskeskusteluRepository.findAll().size
        assertNotNull(koejaksonAloituskeskustelu.id)
        val updatedAloituskeskustelu = koejaksonAloituskeskusteluRepository.findById(koejaksonAloituskeskustelu.id!!).get()
        em.detach(updatedAloituskeskustelu)
        updatedAloituskeskustelu.lahikouluttajaHyvaksynyt = true
        updatedAloituskeskustelu.lahikouluttajanKuittausaika = KoejaksonVaiheetHelper.DEFAULT_MYONTAMISPAIVA

        val aloituskeskusteluDTO = koejaksonAloituskeskusteluMapper.toDto(updatedAloituskeskustelu)
        testMockMvc.perform(put("/api/kouluttaja/koejakso/aloituskeskustelu").contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(aloituskeskusteluDTO)).with(csrf())).andExpect(status().isOk)

        val aloituskeskusteluList = koejaksonAloituskeskusteluRepository.findAll()
        assertThat(aloituskeskusteluList).hasSize(databaseSizeBeforeUpdate)
        val testAloituskeskustelu = aloituskeskusteluList[aloituskeskusteluList.size - 1]
        assertThat(testAloituskeskustelu.korjausehdotus).isNull()
        assertThat(testAloituskeskustelu.lahikouluttajaHyvaksynyt).isEqualTo(true)
        assertThat(testAloituskeskustelu.lahikouluttajanKuittausaika).isNotNull
        assertThat(testAloituskeskustelu.lahiesimiesHyvaksynyt).isEqualTo(false)
        assertThat(testAloituskeskustelu.lahiesimiehenKuittausaika).isNull()
        assertThat(testAloituskeskustelu.lahetetty).isEqualTo(true)
    }

    @Test
    fun declineAloituskeskusteluKouluttaja() {
        initTest()
        val databaseSizeBeforeUpdate = koejaksonAloituskeskusteluRepository.findAll().size
        assertNotNull(koejaksonAloituskeskustelu.id)
        val updatedAloituskeskustelu = koejaksonAloituskeskusteluRepository.findById(koejaksonAloituskeskustelu.id!!).get()
        em.detach(updatedAloituskeskustelu)
        updatedAloituskeskustelu.lahikouluttajaHyvaksynyt = false
        updatedAloituskeskustelu.korjausehdotus = KoejaksonVaiheetHelper.UPDATED_KORJAUSEHDOTUS
        val aloituskeskusteluDTO = koejaksonAloituskeskusteluMapper.toDto(updatedAloituskeskustelu)
        testMockMvc.perform(put("/api/kouluttaja/koejakso/aloituskeskustelu").contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(aloituskeskusteluDTO)).with(csrf())).andExpect(status().isOk)
        val aloituskeskusteluList = koejaksonAloituskeskusteluRepository.findAll()
        assertThat(aloituskeskusteluList).hasSize(databaseSizeBeforeUpdate)
        val testAloituskeskustelu = aloituskeskusteluList[aloituskeskusteluList.size - 1]
        assertThat(testAloituskeskustelu.korjausehdotus).isEqualTo(KoejaksonVaiheetHelper.UPDATED_KORJAUSEHDOTUS)
        assertThat(testAloituskeskustelu.lahiesimiesHyvaksynyt).isEqualTo(false)
        assertThat(testAloituskeskustelu.lahiesimiehenKuittausaika).isNull()
        assertThat(testAloituskeskustelu.lahikouluttajaHyvaksynyt).isEqualTo(false)
        assertThat(testAloituskeskustelu.lahikouluttajanKuittausaika).isNull()
        assertThat(testAloituskeskustelu.lahetetty).isEqualTo(false)
    }

    @Test
    fun ackAloituskeskusteluEsimies() {
        initTest(true)
        koejaksonAloituskeskustelu.lahikouluttajaHyvaksynyt = true
        koejaksonAloituskeskustelu.lahikouluttajanKuittausaika = KoejaksonVaiheetHelper.DEFAULT_MYONTAMISPAIVA
        koejaksonAloituskeskusteluRepository.saveAndFlush(koejaksonAloituskeskustelu)

        val databaseSizeBeforeUpdate = koejaksonAloituskeskusteluRepository.findAll().size
        assertNotNull(koejaksonAloituskeskustelu.id)
        val updatedAloituskeskustelu = koejaksonAloituskeskusteluRepository.findById(koejaksonAloituskeskustelu.id!!).get()
        em.detach(updatedAloituskeskustelu)
        updatedAloituskeskustelu.lahiesimiesHyvaksynyt = true
        updatedAloituskeskustelu.lahiesimiehenKuittausaika = KoejaksonVaiheetHelper.DEFAULT_MYONTAMISPAIVA
        val aloituskeskusteluDTO = koejaksonAloituskeskusteluMapper.toDto(updatedAloituskeskustelu)
        testMockMvc.perform(put("/api/kouluttaja/koejakso/aloituskeskustelu").contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(aloituskeskusteluDTO)).with(csrf())).andExpect(status().isOk)
        val aloituskeskusteluList = koejaksonAloituskeskusteluRepository.findAll()
        assertThat(aloituskeskusteluList).hasSize(databaseSizeBeforeUpdate)
        val testAloituskeskustelu = aloituskeskusteluList[aloituskeskusteluList.size - 1]
        assertThat(testAloituskeskustelu.korjausehdotus).isNull()
        assertThat(testAloituskeskustelu.lahiesimiesHyvaksynyt).isEqualTo(true)
        assertThat(testAloituskeskustelu.lahiesimiehenKuittausaika).isNotNull
        assertThat(testAloituskeskustelu.lahikouluttajaHyvaksynyt).isEqualTo(true)
        assertThat(testAloituskeskustelu.lahikouluttajanKuittausaika).isNotNull
        assertThat(testAloituskeskustelu.lahetetty).isEqualTo(true)
    }

    @Test
    fun declineAloituskeskusteluEsimies() {
        initTest(true)
        koejaksonAloituskeskustelu.lahikouluttajaHyvaksynyt = true
        koejaksonAloituskeskustelu.lahikouluttajanKuittausaika = KoejaksonVaiheetHelper.DEFAULT_MYONTAMISPAIVA
        koejaksonAloituskeskusteluRepository.saveAndFlush(koejaksonAloituskeskustelu)
        val databaseSizeBeforeUpdate = koejaksonAloituskeskusteluRepository.findAll().size
        assertNotNull(koejaksonAloituskeskustelu.id)
        val updatedAloituskeskustelu = koejaksonAloituskeskusteluRepository.findById(koejaksonAloituskeskustelu.id!!).get()
        em.detach(updatedAloituskeskustelu)
        updatedAloituskeskustelu.lahiesimiesHyvaksynyt = false
        updatedAloituskeskustelu.korjausehdotus = KoejaksonVaiheetHelper.UPDATED_KORJAUSEHDOTUS
        val aloituskeskusteluDTO = koejaksonAloituskeskusteluMapper.toDto(updatedAloituskeskustelu)
        testMockMvc.perform(put("/api/kouluttaja/koejakso/aloituskeskustelu").contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(aloituskeskusteluDTO)).with(csrf())).andExpect(status().isOk)

        val aloituskeskusteluList = koejaksonAloituskeskusteluRepository.findAll()
        assertThat(aloituskeskusteluList).hasSize(databaseSizeBeforeUpdate)
        val testAloituskeskustelu = aloituskeskusteluList[aloituskeskusteluList.size - 1]
        assertThat(testAloituskeskustelu.korjausehdotus).isEqualTo(KoejaksonVaiheetHelper.UPDATED_KORJAUSEHDOTUS)
        assertThat(testAloituskeskustelu.lahiesimiesHyvaksynyt).isEqualTo(false)
        assertThat(testAloituskeskustelu.lahiesimiehenKuittausaika).isNull()
        assertThat(testAloituskeskustelu.lahikouluttajaHyvaksynyt).isEqualTo(false)
        assertThat(testAloituskeskustelu.lahikouluttajanKuittausaika).isNull()
        assertThat(testAloituskeskustelu.lahetetty).isEqualTo(false)
    }

    @Test
    fun updateValiarviointiKouluttaja() {
        initTest()
        koejaksonAloituskeskustelu.lahiesimiesHyvaksynyt = true
        koejaksonAloituskeskustelu.lahiesimiehenKuittausaika = LocalDate.now()
        koejaksonAloituskeskusteluRepository.saveAndFlush(koejaksonAloituskeskustelu)
        val databaseSizeBeforeUpdate = koejaksonValiarviointiRepository.findAll().size
        assertNotNull(koejaksonValiarviointi.id)
        val updatedValiarviointi = koejaksonValiarviointiRepository.findById(koejaksonValiarviointi.id!!).get()
        em.detach(updatedValiarviointi)
        updatedValiarviointi.edistyminenTavoitteidenMukaista = false
        updatedValiarviointi.lahikouluttajaHyvaksynyt = true
        updatedValiarviointi.lahikouluttajanKuittausaika = KoejaksonVaiheetHelper.DEFAULT_MYONTAMISPAIVA

        val valiarvointiDTO = koejaksonValiarviointiMapper.toDto(updatedValiarviointi).apply {
            vahvuudet = UNSANITIZED_VAHVUUDET
            kehittamistoimenpiteet = UNSANITIZED_KEHITTAMISTOIMENPITEET
        }
        testMockMvc.perform(put("/api/kouluttaja/koejakso/valiarviointi").contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(valiarvointiDTO)).with(csrf())).andExpect(status().isOk)
        val valiarviointiList = koejaksonValiarviointiRepository.findAll()
        assertThat(valiarviointiList).hasSize(databaseSizeBeforeUpdate)
        val testValiarviointi = valiarviointiList[valiarviointiList.size - 1]
        assertThat(testValiarviointi.korjausehdotus).isNull()
        assertThat(testValiarviointi.lahikouluttajaHyvaksynyt).isEqualTo(true)
        assertThat(testValiarviointi.lahikouluttajanKuittausaika).isNotNull
        assertThat(testValiarviointi.lahiesimiesHyvaksynyt).isEqualTo(false)
        assertThat(testValiarviointi.lahiesimiehenKuittausaika).isNull()
        assertThat(testValiarviointi.edistyminenTavoitteidenMukaista).isEqualTo(false)
        assertThat(testValiarviointi.kehittamistoimenpiteet).isEqualTo(RICH_KEHITTAMISTOIMENPITEET)
        assertThat(testValiarviointi.vahvuudet).isEqualTo(RICH_VAHVUUDET)
    }

    @Test
    fun ackValiarviointiEsimies() {
        initTest(true)
        koejaksonAloituskeskustelu.lahiesimiesHyvaksynyt = true
        koejaksonAloituskeskustelu.lahiesimiehenKuittausaika = LocalDate.now()
        koejaksonAloituskeskusteluRepository.saveAndFlush(koejaksonAloituskeskustelu)
        koejaksonValiarviointi.lahikouluttajaHyvaksynyt = true
        koejaksonValiarviointi.lahikouluttajanKuittausaika = KoejaksonVaiheetHelper.DEFAULT_MYONTAMISPAIVA
        koejaksonValiarviointiRepository.saveAndFlush(koejaksonValiarviointi)
        val databaseSizeBeforeUpdate = koejaksonValiarviointiRepository.findAll().size
        assertNotNull(koejaksonValiarviointi.id)
        val updatedValiarviointi = koejaksonValiarviointiRepository.findById(koejaksonValiarviointi.id!!).get()
        em.detach(updatedValiarviointi)
        updatedValiarviointi.lahiesimiesHyvaksynyt = true
        updatedValiarviointi.lahiesimiehenKuittausaika = KoejaksonVaiheetHelper.DEFAULT_MYONTAMISPAIVA
        val valiarviointiDTO = koejaksonValiarviointiMapper.toDto(updatedValiarviointi)
        testMockMvc.perform(put("/api/kouluttaja/koejakso/valiarviointi").contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(valiarviointiDTO)).with(csrf())).andExpect(status().isOk)
        val valiarviointiList = koejaksonValiarviointiRepository.findAll()
        assertThat(valiarviointiList).hasSize(databaseSizeBeforeUpdate)
        val testValiarviointi = valiarviointiList[valiarviointiList.size - 1]
        assertThat(testValiarviointi.korjausehdotus).isNull()
        assertThat(testValiarviointi.lahiesimiesHyvaksynyt).isEqualTo(true)
        assertThat(testValiarviointi.lahiesimiehenKuittausaika).isNotNull
        assertThat(testValiarviointi.lahikouluttajaHyvaksynyt).isEqualTo(true)
        assertThat(testValiarviointi.lahikouluttajanKuittausaika).isNotNull
    }

    @Test
    fun declineValiarviointiEsimies() {
        initTest(true)
        koejaksonAloituskeskustelu.lahiesimiesHyvaksynyt = true
        koejaksonAloituskeskustelu.lahiesimiehenKuittausaika = LocalDate.now()
        koejaksonAloituskeskusteluRepository.saveAndFlush(koejaksonAloituskeskustelu)
        koejaksonValiarviointi.lahikouluttajaHyvaksynyt = true
        koejaksonValiarviointi.lahikouluttajanKuittausaika = KoejaksonVaiheetHelper.DEFAULT_MYONTAMISPAIVA
        koejaksonValiarviointiRepository.saveAndFlush(koejaksonValiarviointi)
        val databaseSizeBeforeUpdate = koejaksonValiarviointiRepository.findAll().size
        assertNotNull(koejaksonValiarviointi.id)
        val updatedValiarviointi = koejaksonValiarviointiRepository.findById(koejaksonValiarviointi.id!!).get()
        em.detach(updatedValiarviointi)
        updatedValiarviointi.lahiesimiesHyvaksynyt = false
        updatedValiarviointi.korjausehdotus = KoejaksonVaiheetHelper.UPDATED_KORJAUSEHDOTUS
        val valiarviointiDTO = koejaksonValiarviointiMapper.toDto(updatedValiarviointi)
        testMockMvc.perform(put("/api/kouluttaja/koejakso/valiarviointi").contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(valiarviointiDTO)).with(csrf())).andExpect(status().isOk)
        val valiarviointiList = koejaksonValiarviointiRepository.findAll()
        assertThat(valiarviointiList).hasSize(databaseSizeBeforeUpdate)
        val testValiarviointi = valiarviointiList[valiarviointiList.size - 1]
        assertThat(testValiarviointi.korjausehdotus).isEqualTo(KoejaksonVaiheetHelper.UPDATED_KORJAUSEHDOTUS)
        assertThat(testValiarviointi.lahiesimiesHyvaksynyt).isEqualTo(false)
        assertThat(testValiarviointi.lahiesimiehenKuittausaika).isNull()
        assertThat(testValiarviointi.lahikouluttajaHyvaksynyt).isEqualTo(false)
        assertThat(testValiarviointi.lahikouluttajanKuittausaika).isNull()
    }

    @Test
    fun updateKehittamistoimenpiteetKouluttaja() {
        initTest()
        koejaksonAloituskeskustelu.lahiesimiesHyvaksynyt = true
        koejaksonAloituskeskustelu.lahiesimiehenKuittausaika = LocalDate.now()
        koejaksonAloituskeskusteluRepository.saveAndFlush(koejaksonAloituskeskustelu)
        koejaksonValiarviointi.lahiesimiesHyvaksynyt = true
        koejaksonValiarviointi.muokkauspaiva = LocalDate.now()
        koejaksonValiarviointi.kehittamistoimenpiteet = KoejaksonVaiheetHelper.DEFAULT_KEHITTAMISTOIMENPITEET
        koejaksonValiarviointiRepository.saveAndFlush(koejaksonValiarviointi)
        val databaseSizeBeforeUpdate = koejaksonKehittamistoimenpiteetRepository.findAll().size
        assertNotNull(koejaksonKehittamistoimenpiteet.id)
        val updatedKehittamistoimenpiteet = koejaksonKehittamistoimenpiteetRepository.findById(koejaksonKehittamistoimenpiteet.id!!).get()
        em.detach(updatedKehittamistoimenpiteet)
        updatedKehittamistoimenpiteet.kehittamistoimenpiteetRiittavat = true
        updatedKehittamistoimenpiteet.lahikouluttajaHyvaksynyt = true
        updatedKehittamistoimenpiteet.lahikouluttajanKuittausaika = KoejaksonVaiheetHelper.DEFAULT_MYONTAMISPAIVA
        val kehittamistoimenpiteetDTO = koejaksonKehittamistoimenpiteetMapper.toDto(updatedKehittamistoimenpiteet)
        testMockMvc.perform(put("/api/kouluttaja/koejakso/kehittamistoimenpiteet").contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(kehittamistoimenpiteetDTO)).with(csrf())).andExpect(status().isOk)
        val kehittamistoimenpiteetList = koejaksonKehittamistoimenpiteetRepository.findAll()
        assertThat(kehittamistoimenpiteetList).hasSize(databaseSizeBeforeUpdate)
        val testKehittamistoimenpiteet = kehittamistoimenpiteetList[kehittamistoimenpiteetList.size - 1]
        assertThat(testKehittamistoimenpiteet.korjausehdotus).isNull()
        assertThat(testKehittamistoimenpiteet.lahikouluttajaHyvaksynyt).isEqualTo(true)
        assertThat(testKehittamistoimenpiteet.lahikouluttajanKuittausaika).isNotNull
        assertThat(testKehittamistoimenpiteet.lahiesimiesHyvaksynyt).isEqualTo(false)
        assertThat(testKehittamistoimenpiteet.lahiesimiehenKuittausaika).isNull()
        assertThat(testKehittamistoimenpiteet.kehittamistoimenpiteetRiittavat).isEqualTo(true)
    }

    @Test
    fun ackKehittamistoimenpiteetEsimies() {
        initTest(true)
        koejaksonAloituskeskustelu.lahiesimiesHyvaksynyt = true
        koejaksonAloituskeskustelu.lahiesimiehenKuittausaika = LocalDate.now()
        koejaksonAloituskeskusteluRepository.saveAndFlush(koejaksonAloituskeskustelu)
        koejaksonValiarviointi.lahiesimiesHyvaksynyt = true
        koejaksonValiarviointi.muokkauspaiva = LocalDate.now()
        koejaksonValiarviointi.kehittamistoimenpiteet = KoejaksonVaiheetHelper.DEFAULT_KEHITTAMISTOIMENPITEET
        koejaksonValiarviointiRepository.saveAndFlush(koejaksonValiarviointi)
        koejaksonKehittamistoimenpiteet.lahikouluttajaHyvaksynyt = true
        koejaksonKehittamistoimenpiteet.lahikouluttajanKuittausaika = KoejaksonVaiheetHelper.DEFAULT_MYONTAMISPAIVA
        koejaksonKehittamistoimenpiteetRepository.saveAndFlush(koejaksonKehittamistoimenpiteet)
        val databaseSizeBeforeUpdate = koejaksonKehittamistoimenpiteetRepository.findAll().size
        assertNotNull(koejaksonKehittamistoimenpiteet.id)
        val updatedKehittamistoimenpiteet = koejaksonKehittamistoimenpiteetRepository.findById(koejaksonKehittamistoimenpiteet.id!!).get()
        em.detach(updatedKehittamistoimenpiteet)
        updatedKehittamistoimenpiteet.lahiesimiesHyvaksynyt = true
        updatedKehittamistoimenpiteet.lahiesimiehenKuittausaika = KoejaksonVaiheetHelper.DEFAULT_MYONTAMISPAIVA
        val kehittamistoimenpiteetDTO = koejaksonKehittamistoimenpiteetMapper.toDto(updatedKehittamistoimenpiteet)
        testMockMvc.perform(put("/api/kouluttaja/koejakso/kehittamistoimenpiteet").contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(kehittamistoimenpiteetDTO)).with(csrf())).andExpect(status().isOk)
        val kehittamistoimenpiteetList = koejaksonKehittamistoimenpiteetRepository.findAll()
        assertThat(kehittamistoimenpiteetList).hasSize(databaseSizeBeforeUpdate)
        val testKehittamistoimenpiteet = kehittamistoimenpiteetList[kehittamistoimenpiteetList.size - 1]
        assertThat(testKehittamistoimenpiteet.korjausehdotus).isNull()
        assertThat(testKehittamistoimenpiteet.lahiesimiesHyvaksynyt).isEqualTo(true)
        assertThat(testKehittamistoimenpiteet.lahiesimiehenKuittausaika).isNotNull
        assertThat(testKehittamistoimenpiteet.lahikouluttajaHyvaksynyt).isEqualTo(true)
        assertThat(testKehittamistoimenpiteet.lahikouluttajanKuittausaika).isNotNull
    }

    @Test
    fun declineKehittamistoimenpiteetEsimies() {
        initTest(true)
        koejaksonAloituskeskustelu.lahiesimiesHyvaksynyt = true
        koejaksonAloituskeskustelu.lahiesimiehenKuittausaika = LocalDate.now()
        koejaksonAloituskeskusteluRepository.saveAndFlush(koejaksonAloituskeskustelu)
        koejaksonValiarviointi.lahiesimiesHyvaksynyt = true
        koejaksonValiarviointi.muokkauspaiva = LocalDate.now()
        koejaksonValiarviointi.kehittamistoimenpiteet = KoejaksonVaiheetHelper.DEFAULT_KEHITTAMISTOIMENPITEET
        koejaksonValiarviointiRepository.saveAndFlush(koejaksonValiarviointi)
        koejaksonKehittamistoimenpiteet.lahikouluttajaHyvaksynyt = true
        koejaksonKehittamistoimenpiteet.lahikouluttajanKuittausaika = KoejaksonVaiheetHelper.DEFAULT_MYONTAMISPAIVA
        koejaksonKehittamistoimenpiteetRepository.saveAndFlush(koejaksonKehittamistoimenpiteet)
        val databaseSizeBeforeUpdate = koejaksonKehittamistoimenpiteetRepository.findAll().size
        assertNotNull(koejaksonKehittamistoimenpiteet.id)
        val updatedKehittamistoimenpiteet = koejaksonKehittamistoimenpiteetRepository.findById(koejaksonKehittamistoimenpiteet.id!!).get()
        em.detach(updatedKehittamistoimenpiteet)
        updatedKehittamistoimenpiteet.lahiesimiesHyvaksynyt = false
        updatedKehittamistoimenpiteet.korjausehdotus = KoejaksonVaiheetHelper.UPDATED_KORJAUSEHDOTUS
        val kehittamistoimenpiteetDTO = koejaksonKehittamistoimenpiteetMapper.toDto(updatedKehittamistoimenpiteet)
        testMockMvc.perform(put("/api/kouluttaja/koejakso/kehittamistoimenpiteet").contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(kehittamistoimenpiteetDTO)).with(csrf())).andExpect(status().isOk)
        val kehittamistoimenpiteetList = koejaksonKehittamistoimenpiteetRepository.findAll()
        assertThat(kehittamistoimenpiteetList).hasSize(databaseSizeBeforeUpdate)
        val testKehittamistoimenpiteet = kehittamistoimenpiteetList[kehittamistoimenpiteetList.size - 1]
        assertThat(testKehittamistoimenpiteet.korjausehdotus).isEqualTo(KoejaksonVaiheetHelper.UPDATED_KORJAUSEHDOTUS)
        assertThat(testKehittamistoimenpiteet.lahiesimiesHyvaksynyt).isEqualTo(false)
        assertThat(testKehittamistoimenpiteet.lahiesimiehenKuittausaika).isNull()
        assertThat(testKehittamistoimenpiteet.lahikouluttajaHyvaksynyt).isEqualTo(false)
        assertThat(testKehittamistoimenpiteet.lahikouluttajanKuittausaika).isNull()
    }

    @Test
    fun updateLoppukeskusteluKouluttaja() {
        initTest()
        koejaksonAloituskeskustelu.lahiesimiesHyvaksynyt = true
        koejaksonAloituskeskustelu.lahiesimiehenKuittausaika = LocalDate.now()
        koejaksonAloituskeskusteluRepository.saveAndFlush(koejaksonAloituskeskustelu)
        koejaksonValiarviointi.lahiesimiesHyvaksynyt = true
        koejaksonValiarviointi.muokkauspaiva = LocalDate.now()
        koejaksonValiarviointiRepository.saveAndFlush(koejaksonValiarviointi)
        val databaseSizeBeforeUpdate = koejaksonLoppukeskusteluRepository.findAll().size
        assertNotNull(koejaksonLoppukeskustelu.id)
        val updatedLoppukeskustelu = koejaksonLoppukeskusteluRepository.findById(koejaksonLoppukeskustelu.id!!).get()
        em.detach(updatedLoppukeskustelu)
        updatedLoppukeskustelu.esitetaanKoejaksonHyvaksymista = true
        updatedLoppukeskustelu.lahikouluttajaHyvaksynyt = true
        updatedLoppukeskustelu.lahikouluttajanKuittausaika = KoejaksonVaiheetHelper.DEFAULT_MYONTAMISPAIVA
        val loppukeskusteluDTO = koejaksonLoppukeskusteluMapper.toDto(updatedLoppukeskustelu)
        testMockMvc.perform(put("/api/kouluttaja/koejakso/loppukeskustelu").contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(loppukeskusteluDTO)).with(csrf())).andExpect(status().isOk)
        val loppukeskusteluList = koejaksonLoppukeskusteluRepository.findAll()
        assertThat(loppukeskusteluList).hasSize(databaseSizeBeforeUpdate)
        val testLoppukeskustelu = loppukeskusteluList[loppukeskusteluList.size - 1]
        assertThat(testLoppukeskustelu.korjausehdotus).isNull()
        assertThat(testLoppukeskustelu.lahikouluttajaHyvaksynyt).isEqualTo(true)
        assertThat(testLoppukeskustelu.lahikouluttajanKuittausaika).isNotNull
        assertThat(testLoppukeskustelu.lahiesimiesHyvaksynyt).isEqualTo(false)
        assertThat(testLoppukeskustelu.lahiesimiehenKuittausaika).isNull()
        assertThat(testLoppukeskustelu.esitetaanKoejaksonHyvaksymista).isEqualTo(true)
    }

    @Test
    fun ackLoppukeskusteluEsimies() {
        initTest(true)
        koejaksonAloituskeskustelu.lahiesimiesHyvaksynyt = true
        koejaksonAloituskeskustelu.lahiesimiehenKuittausaika = LocalDate.now()
        koejaksonAloituskeskusteluRepository.saveAndFlush(koejaksonAloituskeskustelu)
        koejaksonValiarviointi.lahiesimiesHyvaksynyt = true
        koejaksonValiarviointi.muokkauspaiva = LocalDate.now()
        koejaksonValiarviointiRepository.saveAndFlush(koejaksonValiarviointi)
        koejaksonLoppukeskustelu.lahikouluttajaHyvaksynyt = true
        koejaksonLoppukeskustelu.lahikouluttajanKuittausaika = KoejaksonVaiheetHelper.DEFAULT_MYONTAMISPAIVA
        koejaksonLoppukeskusteluRepository.saveAndFlush(koejaksonLoppukeskustelu)
        val databaseSizeBeforeUpdate = koejaksonLoppukeskusteluRepository.findAll().size
        assertNotNull(koejaksonLoppukeskustelu.id)
        val updatedLoppukeskustelu = koejaksonLoppukeskusteluRepository.findById(koejaksonLoppukeskustelu.id!!).get()
        em.detach(updatedLoppukeskustelu)
        updatedLoppukeskustelu.lahiesimiesHyvaksynyt = true
        updatedLoppukeskustelu.lahiesimiehenKuittausaika = KoejaksonVaiheetHelper.DEFAULT_MYONTAMISPAIVA
        val loppukeskusteluDTO = koejaksonLoppukeskusteluMapper.toDto(updatedLoppukeskustelu)
        testMockMvc.perform(put("/api/kouluttaja/koejakso/loppukeskustelu").contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(loppukeskusteluDTO)).with(csrf())).andExpect(status().isOk)
        val loppukeskusteluList = koejaksonLoppukeskusteluRepository.findAll()
        assertThat(loppukeskusteluList).hasSize(databaseSizeBeforeUpdate)
        val testLoppukeskustelu = loppukeskusteluList[loppukeskusteluList.size - 1]
        assertThat(testLoppukeskustelu.korjausehdotus).isNull()
        assertThat(testLoppukeskustelu.lahiesimiesHyvaksynyt).isEqualTo(true)
        assertThat(testLoppukeskustelu.lahiesimiehenKuittausaika).isNotNull
        assertThat(testLoppukeskustelu.lahikouluttajaHyvaksynyt).isEqualTo(true)
        assertThat(testLoppukeskustelu.lahikouluttajanKuittausaika).isNotNull
    }

    @Test
    fun declineLoppukeskusteluEsimies() {
        initTest(true)
        koejaksonAloituskeskustelu.lahiesimiesHyvaksynyt = true
        koejaksonAloituskeskustelu.lahiesimiehenKuittausaika = LocalDate.now()
        koejaksonAloituskeskusteluRepository.saveAndFlush(koejaksonAloituskeskustelu)
        koejaksonValiarviointi.lahiesimiesHyvaksynyt = true
        koejaksonValiarviointi.muokkauspaiva = LocalDate.now()
        koejaksonValiarviointiRepository.saveAndFlush(koejaksonValiarviointi)
        koejaksonLoppukeskustelu.lahikouluttajaHyvaksynyt = true
        koejaksonLoppukeskustelu.lahikouluttajanKuittausaika = KoejaksonVaiheetHelper.DEFAULT_MYONTAMISPAIVA
        koejaksonLoppukeskusteluRepository.saveAndFlush(koejaksonLoppukeskustelu)
        val databaseSizeBeforeUpdate = koejaksonLoppukeskusteluRepository.findAll().size
        assertNotNull(koejaksonLoppukeskustelu.id)
        val updatedLoppukeskustelu = koejaksonLoppukeskusteluRepository.findById(koejaksonLoppukeskustelu.id!!).get()
        em.detach(updatedLoppukeskustelu)
        updatedLoppukeskustelu.lahiesimiesHyvaksynyt = false
        updatedLoppukeskustelu.korjausehdotus = KoejaksonVaiheetHelper.UPDATED_KORJAUSEHDOTUS
        val loppukeskusteluDTO = koejaksonLoppukeskusteluMapper.toDto(updatedLoppukeskustelu)
        testMockMvc.perform(put("/api/kouluttaja/koejakso/loppukeskustelu").contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(loppukeskusteluDTO)).with(csrf())).andExpect(status().isOk)
        val loppukeskusteluList = koejaksonLoppukeskusteluRepository.findAll()
        assertThat(loppukeskusteluList).hasSize(databaseSizeBeforeUpdate)
        val testLoppukeskustelu = loppukeskusteluList[loppukeskusteluList.size - 1]
        assertThat(testLoppukeskustelu.korjausehdotus).isEqualTo(KoejaksonVaiheetHelper.UPDATED_KORJAUSEHDOTUS)
        assertThat(testLoppukeskustelu.lahiesimiesHyvaksynyt).isEqualTo(false)
        assertThat(testLoppukeskustelu.lahiesimiehenKuittausaika).isNull()
        assertThat(testLoppukeskustelu.lahikouluttajaHyvaksynyt).isEqualTo(false)
        assertThat(testLoppukeskustelu.lahikouluttajanKuittausaika).isNull()
    }

    fun initTest(isEsimies: Boolean = false) {
        user = KayttajaResourceWithMockUserIT.createEntity()
        em.persist(user)
        em.flush()
        setSecurityContext(user.id!!, KOULUTTAJA)
        val erikoistuvaLaakari = ErikoistuvaLaakariHelper.createEntity(em)
        em.persist(erikoistuvaLaakari)
        val vastuuhenkilo = KayttajaHelper.createEntity(em)
        em.persist(vastuuhenkilo)
        val kouluttaja = KayttajaHelper.createEntity(em, if (isEsimies) null else user)
        em.persist(kouluttaja)
        val esimies = KayttajaHelper.createEntity(em, if (isEsimies) user else null)
        em.persist(esimies)
        val yliopisto = Yliopisto(nimi = YliopistoEnum.TAMPEREEN_YLIOPISTO)
        em.persist(yliopisto)
        val vaiheet = KoejaksonVaiheetHelper.persistKoejaksoVaiheet(em, erikoistuvaLaakari, kouluttaja, esimies, vastuuhenkilo, yliopisto)
        koejaksonKoulutussopimus = vaiheet.koulutussopimus
        koejaksonAloituskeskustelu = vaiheet.aloituskeskustelu
        koejaksonValiarviointi = vaiheet.valiarviointi
        koejaksonKehittamistoimenpiteet = vaiheet.kehittamistoimenpiteet
        koejaksonLoppukeskustelu = vaiheet.loppukeskustelu
    }
}
