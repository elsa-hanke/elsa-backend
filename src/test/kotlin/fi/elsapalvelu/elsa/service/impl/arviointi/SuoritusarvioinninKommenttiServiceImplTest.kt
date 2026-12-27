package fi.elsapalvelu.elsa.service.impl.arviointi

import fi.elsapalvelu.elsa.domain.arviointi.SuoritusarvioinninKommentti
import fi.elsapalvelu.elsa.domain.arviointi.Suoritusarviointi
import fi.elsapalvelu.elsa.domain.kayttaja.ErikoistuvaLaakari
import fi.elsapalvelu.elsa.domain.kayttaja.Kayttaja
import fi.elsapalvelu.elsa.domain.kayttaja.Opintooikeus
import fi.elsapalvelu.elsa.domain.kayttaja.User
import fi.elsapalvelu.elsa.domain.tyoskentely.Tyoskentelyjakso
import fi.elsapalvelu.elsa.repository.arviointi.SuoritusarvioinninKommenttiRepository
import fi.elsapalvelu.elsa.repository.arviointi.SuoritusarviointiRepository
import fi.elsapalvelu.elsa.repository.kayttaja.KayttajaRepository
import fi.elsapalvelu.elsa.service.dto.arviointi.SuoritusarvioinninKommenttiDTO
import fi.elsapalvelu.elsa.service.dto.kayttaja.KayttajaDTO
import fi.elsapalvelu.elsa.service.kayttaja.MailProperty
import fi.elsapalvelu.elsa.service.kayttaja.MailService
import fi.elsapalvelu.elsa.service.mapper.arviointi.SuoritusarvioinninKommenttiMapper
import fi.elsapalvelu.elsa.service.mapper.kayttaja.KayttajaMapper
import fi.elsapalvelu.elsa.web.rest.errors.BadRequestAlertException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.http.HttpStatus
import org.springframework.security.access.AccessDeniedException
import org.springframework.web.server.ResponseStatusException
import java.time.Instant
import java.util.Optional
import kotlin.test.assertFailsWith

class SuoritusarvioinninKommenttiServiceImplTest {

    private val kommenttiRepository = mock<SuoritusarvioinninKommenttiRepository>()
    private val kayttajaRepository = mock<KayttajaRepository>()
    private val suoritusarviointiRepository = mock<SuoritusarviointiRepository>()
    private val kommenttiMapper = mock<SuoritusarvioinninKommenttiMapper>()
    private val kayttajaMapper = mock<KayttajaMapper>()
    private val mailService = mock<MailService>()

    private val service = SuoritusarvioinninKommenttiServiceImpl(
        kommenttiRepository,
        kayttajaRepository,
        suoritusarviointiRepository,
        kommenttiMapper,
        kayttajaMapper,
        mailService
    )

    private val omistajaUser = User(id = "omistaja-user")
    private val omistaja = Kayttaja(id = 1L, user = omistajaUser)
    private val omistajaDto = KayttajaDTO(id = 1L, nimi = "Omistaja")

    private val kouluttajaUser = User(id = "kouluttaja-user")
    private val kouluttaja = Kayttaja(id = 2L, user = kouluttajaUser)

    private val hyokkaajaUser = User(id = "hyokkaaja-user")
    private val hyokkaaja = Kayttaja(id = 3L, user = hyokkaajaUser)
    private val hyokkaajaDto = KayttajaDTO(id = 3L, nimi = "Hyökkääjä")

    private val alkuperainenLuontiaika = Instant.parse("2025-01-01T10:00:00Z")
    private val alkuperainenMuokkausaika = Instant.parse("2025-01-01T10:00:00Z")
    private val uusiMuokkausaika = Instant.parse("2026-01-02T12:00:00Z")

    private fun suoritusarviointi(id: Long, erikoistuva: Kayttaja, antaja: Kayttaja) = Suoritusarviointi(
        id = id,
        arvioinninAntaja = antaja,
        tyoskentelyjakso = Tyoskentelyjakso(
            opintooikeus = Opintooikeus(
                erikoistuvaLaakari = ErikoistuvaLaakari(kayttaja = erikoistuva)
            )
        )
    )

    private fun kommentti(id: Long, arviointi: Suoritusarviointi, tekija: Kayttaja) = SuoritusarvioinninKommentti(
        id = id,
        teksti = "Alkuperäinen kommentti",
        luontiaika = alkuperainenLuontiaika,
        muokkausaika = alkuperainenMuokkausaika,
        kommentoija = tekija,
        suoritusarviointi = arviointi
    )

    @Test
    fun `omistaja voi paivittaa kommentin tekstin ilman etta tekija arviointi tai luontiaika muuttuu`() {
        val arviointi = suoritusarviointi(10L, omistaja, kouluttaja)
        val existing = kommentti(100L, arviointi, omistaja)
        val dto = SuoritusarvioinninKommenttiDTO(
            id = 100L,
            teksti = "Muokattu teksti",
            luontiaika = Instant.parse("2099-01-01T00:00:00Z"),
            muokkausaika = uusiMuokkausaika,
            kommentoija = null,
            suoritusarviointiId = 10L
        )
        val expectedDto = SuoritusarvioinninKommenttiDTO(id = 100L, teksti = "Muokattu teksti", suoritusarviointiId = 10L)

        whenever(kayttajaRepository.findOneByUserId("omistaja-user")).thenReturn(Optional.of(omistaja))
        whenever(kommenttiRepository.findById(100L)).thenReturn(Optional.of(existing))
        whenever(kommenttiRepository.save(existing)).thenReturn(existing)
        whenever(kayttajaRepository.findById(2L)).thenReturn(Optional.of(kouluttaja))
        whenever(kommenttiMapper.toDto(existing)).thenReturn(expectedDto)

        val result = service.update(10L, dto, "omistaja-user")

        assertThat(result).isEqualTo(expectedDto)
        assertThat(existing.teksti).isEqualTo("Muokattu teksti")
        assertThat(existing.muokkausaika).isEqualTo(uusiMuokkausaika)
        assertThat(existing.luontiaika).isEqualTo(alkuperainenLuontiaika)
        assertThat(existing.kommentoija).isSameAs(omistaja)
        assertThat(existing.suoritusarviointi).isSameAs(arviointi)
        verify(kommenttiRepository).save(existing)
        verify(mailService).sendEmailFromTemplate(
            user = eq(kouluttajaUser),
            cc = any(),
            templateName = eq("suoritusarvioinninKommenttiEmail.html"),
            titleKey = eq("email.suoritusarvioinninkommentti.title"),
            titleProperties = any(),
            properties = eq(mapOf(MailProperty.ID to "10"))
        )
    }

    @Test
    fun `toinen kayttaja ei voi ylikirjoittaa kommenttia asettamalla kommentoijan tyhjaksi tai omakseen`() {
        val uhrinArviointi = suoritusarviointi(10L, omistaja, kouluttaja)
        val existing = kommentti(100L, uhrinArviointi, omistaja)

        whenever(kayttajaRepository.findOneByUserId("hyokkaaja-user")).thenReturn(Optional.of(hyokkaaja))
        whenever(kommenttiRepository.findById(100L)).thenReturn(Optional.of(existing))

        for (forgedAuthor in listOf(null, hyokkaajaDto)) {
            val dto = SuoritusarvioinninKommenttiDTO(
                id = 100L,
                teksti = "Ylikirjoitettu",
                muokkausaika = uusiMuokkausaika,
                kommentoija = forgedAuthor,
                suoritusarviointiId = 10L
            )

            assertFailsWith<AccessDeniedException> {
                service.update(10L, dto, "hyokkaaja-user")
            }
        }

        assertThat(existing.teksti).isEqualTo("Alkuperäinen kommentti")
        assertThat(existing.kommentoija).isSameAs(omistaja)
        verify(kommenttiRepository, never()).save(any())
        verifyNoInteractions(mailService)
    }

    @Test
    fun `toinen kayttaja ei voi siirtaa uhrin kommenttia oman suoritusarviointinsa alle`() {
        val uhrinArviointi = suoritusarviointi(10L, omistaja, kouluttaja)
        val existing = kommentti(100L, uhrinArviointi, omistaja)
        val dto = SuoritusarvioinninKommenttiDTO(
            id = 100L,
            teksti = "Kaapattu",
            muokkausaika = uusiMuokkausaika,
            kommentoija = null,
            suoritusarviointiId = 20L
        )

        whenever(kayttajaRepository.findOneByUserId("hyokkaaja-user")).thenReturn(Optional.of(hyokkaaja))
        whenever(kommenttiRepository.findById(100L)).thenReturn(Optional.of(existing))

        assertFailsWith<AccessDeniedException> {
            service.update(20L, dto, "hyokkaaja-user")
        }

        assertThat(existing.suoritusarviointi).isSameAs(uhrinArviointi)
        assertThat(existing.teksti).isEqualTo("Alkuperäinen kommentti")
        verify(kommenttiRepository, never()).save(any())
        verifyNoInteractions(mailService)
    }

    @Test
    fun `omistajakaan ei voi siirtaa kommenttia toisen suoritusarvioinnin alle`() {
        val arviointi = suoritusarviointi(10L, omistaja, kouluttaja)
        val existing = kommentti(100L, arviointi, omistaja)

        whenever(kayttajaRepository.findOneByUserId("omistaja-user")).thenReturn(Optional.of(omistaja))
        whenever(kommenttiRepository.findById(100L)).thenReturn(Optional.of(existing))

        // Path ID mismatch
        assertFailsWith<AccessDeniedException> {
            service.update(
                20L,
                SuoritusarvioinninKommenttiDTO(id = 100L, teksti = "Muutos", suoritusarviointiId = 10L),
                "omistaja-user"
            )
        }

        // Body suoritusarviointiId mismatch
        assertFailsWith<AccessDeniedException> {
            service.update(
                10L,
                SuoritusarvioinninKommenttiDTO(id = 100L, teksti = "Muutos", suoritusarviointiId = 20L),
                "omistaja-user"
            )
        }

        verify(kommenttiRepository, never()).save(any())
        verifyNoInteractions(mailService)
    }

    @Test
    fun `olemattoman kommentin paivitys palauttaa 404`() {
        whenever(kayttajaRepository.findOneByUserId("omistaja-user")).thenReturn(Optional.of(omistaja))
        whenever(kommenttiRepository.findById(999L)).thenReturn(Optional.empty())

        val error = assertFailsWith<ResponseStatusException> {
            service.update(10L, SuoritusarvioinninKommenttiDTO(id = 999L, teksti = "Uusi"), "omistaja-user")
        }

        assertThat(error.statusCode).isEqualTo(HttpStatus.NOT_FOUND)
        verify(kommenttiRepository, never()).save(any())
    }

    @Test
    fun `save hylkaa olemassa olevan tunnisteen`() {
        assertFailsWith<BadRequestAlertException> {
            service.save(SuoritusarvioinninKommenttiDTO(id = 100L, teksti = "Päivitys"), "hyokkaaja-user")
        }

        verifyNoInteractions(kommenttiRepository, mailService)
    }

    @Test
    fun `kommentin luonti hylkaa vieraan kommentoijan ja asettaa kirjautuneen kayttajan tekijaksi`() {
        val arviointi = suoritusarviointi(10L, omistaja, kouluttaja)
        val mapped = SuoritusarvioinninKommentti(teksti = "Uusi")
        whenever(kayttajaRepository.findOneByUserId("omistaja-user")).thenReturn(Optional.of(omistaja))
        whenever(kayttajaMapper.toDto(omistaja)).thenReturn(omistajaDto)

        assertFailsWith<AccessDeniedException> {
            service.save(
                SuoritusarvioinninKommenttiDTO(
                    teksti = "Väärennetty",
                    kommentoija = hyokkaajaDto,
                    suoritusarviointiId = 10L
                ),
                "omistaja-user"
            )
        }

        whenever(suoritusarviointiRepository.findOneById(10L)).thenReturn(Optional.of(arviointi))
        whenever(kommenttiMapper.toEntity(any<SuoritusarvioinninKommenttiDTO>())).thenReturn(mapped)
        whenever(kommenttiRepository.save(mapped)).thenReturn(mapped)
        whenever(kayttajaRepository.findById(2L)).thenReturn(Optional.of(kouluttaja))
        whenever(kommenttiMapper.toDto(mapped)).thenReturn(SuoritusarvioinninKommenttiDTO(id = 101L))

        service.save(
            SuoritusarvioinninKommenttiDTO(teksti = "Uusi", kommentoija = null, suoritusarviointiId = 10L),
            "omistaja-user"
        )

        assertThat(mapped.kommentoija).isSameAs(omistaja)
        assertThat(mapped.suoritusarviointi).isSameAs(arviointi)
    }
}
