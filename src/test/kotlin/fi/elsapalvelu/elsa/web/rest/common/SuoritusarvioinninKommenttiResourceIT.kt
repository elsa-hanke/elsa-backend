package fi.elsapalvelu.elsa.web.rest.common

import fi.elsapalvelu.elsa.ElsaBackendApp
import fi.elsapalvelu.elsa.domain.arviointi.SuoritusarvioinninKommentti
import fi.elsapalvelu.elsa.domain.arviointi.Suoritusarviointi
import fi.elsapalvelu.elsa.domain.kayttaja.Authority
import fi.elsapalvelu.elsa.domain.kayttaja.Kayttaja
import fi.elsapalvelu.elsa.domain.kayttaja.User
import fi.elsapalvelu.elsa.repository.arviointi.SuoritusarvioinninKommenttiRepository
import fi.elsapalvelu.elsa.security.ERIKOISTUVA_LAAKARI
import fi.elsapalvelu.elsa.security.KOULUTTAJA
import fi.elsapalvelu.elsa.service.dto.arviointi.SuoritusarvioinninKommenttiDTO
import fi.elsapalvelu.elsa.service.dto.kayttaja.KayttajaDTO
import fi.elsapalvelu.elsa.web.rest.ResourceIntegrationTestBase
import fi.elsapalvelu.elsa.web.rest.convertObjectToJsonBytes
import fi.elsapalvelu.elsa.web.rest.helpers.KayttajaHelper
import fi.elsapalvelu.elsa.web.rest.helpers.SuoritusarviointiHelper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

@SpringBootTest(classes = [ElsaBackendApp::class])
class SuoritusarvioinninKommenttiResourceIT : ResourceIntegrationTestBase() {

    @Autowired
    private lateinit var kommenttiRepository: SuoritusarvioinninKommenttiRepository

    private data class KommenttiSkene(
        val suoritusarviointi: Suoritusarviointi,
        val kommentti: SuoritusarvioinninKommentti,
        val omistajaUser: User,
        val omistajaKayttaja: Kayttaja
    )

    private fun luoSkene(teksti: String, luontiaika: Instant): KommenttiSkene {
        val omistajaUser = KayttajaResourceWithMockUserIT.createEntity(authority = Authority(ERIKOISTUVA_LAAKARI))
        em.persist(omistajaUser)
        val antajaUser = KayttajaResourceWithMockUserIT.createEntity(authority = Authority(KOULUTTAJA))
        em.persist(antajaUser)
        val antajaKayttaja = KayttajaHelper.createEntity(em, antajaUser).also(em::persist)
        val suoritusarviointi = SuoritusarviointiHelper.createEntity(
            em,
            user = omistajaUser,
            arvioinninAntaja = antajaKayttaja
        ).also(em::persist)
        val omistajaKayttaja = suoritusarviointi.tyoskentelyjakso?.opintooikeus?.erikoistuvaLaakari?.kayttaja!!
        val kommentti = SuoritusarvioinninKommentti(
            teksti = teksti,
            luontiaika = luontiaika,
            muokkausaika = luontiaika,
            kommentoija = omistajaKayttaja,
            suoritusarviointi = suoritusarviointi
        ).also(em::persist)
        em.flush()
        return KommenttiSkene(suoritusarviointi, kommentti, omistajaUser, omistajaKayttaja)
    }

    private fun kirjaudu(user: User) {
        setSecurityContext(user.id!!, ERIKOISTUVA_LAAKARI)
    }

    @Test
    @Transactional
    fun `hyokkaaja ei voi muokata tai siirtaa toisen kayttajan kommenttia`() {
        val alkuperainenAika = Instant.parse("2025-05-01T08:00:00Z")
        val uhri = luoSkene("Uhrin kommentti", alkuperainenAika)
        val hyokkaaja = luoSkene("Hyökkääjän kommentti", alkuperainenAika)
        kirjaudu(hyokkaaja.omistajaUser)

        val reparentPayload = SuoritusarvioinninKommenttiDTO(
            id = uhri.kommentti.id,
            teksti = "Ylikirjoitettu",
            luontiaika = Instant.parse("2020-01-01T00:00:00Z"),
            kommentoija = null,
            suoritusarviointiId = hyokkaaja.suoritusarviointi.id
        )

        testMockMvc.perform(
            put("/api/suoritusarvioinnit/${hyokkaaja.suoritusarviointi.id}/kommentti")
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(reparentPayload))
                .with(csrf())
        ).andExpect(status().isForbidden)

        val spoofedAuthorPayload = SuoritusarvioinninKommenttiDTO(
            id = uhri.kommentti.id,
            teksti = "Ylikirjoitettu",
            kommentoija = KayttajaDTO(id = hyokkaaja.omistajaKayttaja.id, nimi = "Hyökkääjä"),
            suoritusarviointiId = uhri.suoritusarviointi.id
        )

        testMockMvc.perform(
            put("/api/suoritusarvioinnit/${uhri.suoritusarviointi.id}/kommentti")
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(spoofedAuthorPayload))
                .with(csrf())
        ).andExpect(status().isForbidden)

        em.flush()
        em.clear()
        val persisted = kommenttiRepository.findById(uhri.kommentti.id!!).get()
        assertThat(persisted.teksti).isEqualTo("Uhrin kommentti")
        assertThat(persisted.kommentoija?.id).isEqualTo(uhri.omistajaKayttaja.id)
        assertThat(persisted.suoritusarviointi?.id).isEqualTo(uhri.suoritusarviointi.id)
        assertThat(persisted.luontiaika).isEqualTo(alkuperainenAika)
    }

    @Test
    @Transactional
    fun `omistaja ei voi siirtaa omaa kommenttiaan toisen suoritusarvioinnin alle`() {
        val alkuperainenAika = Instant.parse("2025-05-01T08:00:00Z")
        val skene = luoSkene("Alkuperäinen teksti", alkuperainenAika)
        val toinenArviointi = SuoritusarviointiHelper.createEntity(
            em,
            user = skene.omistajaUser,
            arvioinninAntaja = skene.suoritusarviointi.arvioinninAntaja!!
        ).also(em::persist)
        em.flush()
        kirjaudu(skene.omistajaUser)

        val bodyMismatch = SuoritusarvioinninKommenttiDTO(
            id = skene.kommentti.id,
            teksti = "Siirretty",
            suoritusarviointiId = toinenArviointi.id
        )
        testMockMvc.perform(
            put("/api/suoritusarvioinnit/${skene.suoritusarviointi.id}/kommentti")
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(bodyMismatch))
                .with(csrf())
        ).andExpect(status().isForbidden)

        val pathMismatch = SuoritusarvioinninKommenttiDTO(
            id = skene.kommentti.id,
            teksti = "Siirretty",
            suoritusarviointiId = skene.suoritusarviointi.id
        )
        testMockMvc.perform(
            put("/api/suoritusarvioinnit/${toinenArviointi.id}/kommentti")
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(pathMismatch))
                .with(csrf())
        ).andExpect(status().isForbidden)

        em.flush()
        em.clear()
        val persisted = kommenttiRepository.findById(skene.kommentti.id!!).get()
        assertThat(persisted.teksti).isEqualTo("Alkuperäinen teksti")
        assertThat(persisted.suoritusarviointi?.id).isEqualTo(skene.suoritusarviointi.id)
        assertThat(persisted.kommentoija?.id).isEqualTo(skene.omistajaKayttaja.id)
    }

    @Test
    @Transactional
    fun `omistaja voi muokata omaa kommenttiaan ilman etta luontiaika tai omistajuus muuttuu`() {
        val alkuperainenAika = Instant.parse("2025-05-01T08:00:00Z")
        val skene = luoSkene("Alkuperäinen teksti", alkuperainenAika)
        kirjaudu(skene.omistajaUser)

        val payload = SuoritusarvioinninKommenttiDTO(
            id = skene.kommentti.id,
            teksti = "Päivitetty teksti",
            luontiaika = Instant.parse("2019-01-01T00:00:00Z"),
            kommentoija = null,
            suoritusarviointiId = skene.suoritusarviointi.id
        )

        testMockMvc.perform(
            put("/api/suoritusarvioinnit/${skene.suoritusarviointi.id}/kommentti")
                .contentType(MediaType.APPLICATION_JSON)
                .content(convertObjectToJsonBytes(payload))
                .with(csrf())
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.id").value(skene.kommentti.id))
            .andExpect(jsonPath("$.teksti").value("Päivitetty teksti"))
            .andExpect(jsonPath("$.suoritusarviointiId").value(skene.suoritusarviointi.id))
            .andExpect(jsonPath("$.kommentoija.id").value(skene.omistajaKayttaja.id))

        em.flush()
        em.clear()
        val persisted = kommenttiRepository.findById(skene.kommentti.id!!).get()
        assertThat(persisted.teksti).isEqualTo("Päivitetty teksti")
        assertThat(persisted.kommentoija?.id).isEqualTo(skene.omistajaKayttaja.id)
        assertThat(persisted.suoritusarviointi?.id).isEqualTo(skene.suoritusarviointi.id)
        assertThat(persisted.luontiaika).isEqualTo(alkuperainenAika)
    }
}
