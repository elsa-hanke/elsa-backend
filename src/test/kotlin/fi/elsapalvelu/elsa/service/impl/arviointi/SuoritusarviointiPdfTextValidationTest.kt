package fi.elsapalvelu.elsa.service.impl.arviointi

import fi.elsapalvelu.elsa.domain.arviointi.ArviointityokaluKysymys
import fi.elsapalvelu.elsa.domain.arviointi.Suoritusarviointi
import fi.elsapalvelu.elsa.domain.kayttaja.ErikoistuvaLaakari
import fi.elsapalvelu.elsa.domain.kayttaja.Kayttaja
import fi.elsapalvelu.elsa.domain.kayttaja.Opintooikeus
import fi.elsapalvelu.elsa.domain.kayttaja.User
import fi.elsapalvelu.elsa.domain.tyoskentely.Tyoskentelyjakso
import fi.elsapalvelu.elsa.repository.arviointi.ArviointityokaluKysymysRepository
import fi.elsapalvelu.elsa.repository.arviointi.SuoritusarviointiRepository
import fi.elsapalvelu.elsa.repository.kayttaja.ErikoistuvaLaakariRepository
import fi.elsapalvelu.elsa.repository.kayttaja.KayttajaRepository
import fi.elsapalvelu.elsa.service.PdfTextFieldValidator
import fi.elsapalvelu.elsa.service.PdfTextValidator
import fi.elsapalvelu.elsa.service.dto.arviointi.SuoritusarvioinninArviointityokalunVastausDTO
import fi.elsapalvelu.elsa.service.dto.arviointi.SuoritusarviointiDTO
import fi.elsapalvelu.elsa.service.kayttaja.MailService
import fi.elsapalvelu.elsa.service.mapper.arviointi.SuoritusarviointiMapper
import fi.elsapalvelu.elsa.web.rest.errors.BadRequestAlertException
import fi.elsapalvelu.elsa.web.rest.errors.UnsupportedPdfCharactersException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.*
import org.springframework.core.io.ClassPathResource
import java.time.Clock
import java.time.LocalDate
import java.util.Optional
import kotlin.test.assertFailsWith

class SuoritusarviointiPdfTextValidationTest {
    private val repository = mock<SuoritusarviointiRepository>()
    private val erikoistuvaLaakariRepository = mock<ErikoistuvaLaakariRepository>()
    private val kayttajaRepository = mock<KayttajaRepository>()
    private val mapper = mock<SuoritusarviointiMapper>()
    private val kysymysRepository = mock<ArviointityokaluKysymysRepository>()
    private val mailService = mock<MailService>()
    private val validator = PdfTextFieldValidator(PdfTextValidator(
        ClassPathResource("fonts/LiberationSerif-Bold.ttf"),
        ClassPathResource("fonts/LiberationSerif-Regular.ttf"),
        ClassPathResource("fonts/NotoSans-Italic.ttf"),
        ClassPathResource("fonts/NotoSans-Regular.ttf")
    ))
    private val service = SuoritusarviointiServiceImpl(
        suoritusarviointiRepository = repository,
        erikoistuvaLaakariRepository = erikoistuvaLaakariRepository,
        tyoskentelyjaksoRepository = mock(),
        kayttajaRepository = kayttajaRepository,
        suoritusarviointiMapper = mapper,
        suoritusarvioinninArvioitavaKokonaisuusMapper = mock(),
        arviointityokaluRepository = mock(),
        mailService = mailService,
        asiakirjaRepository = mock(),
        asiakirjaMapper = mock(),
        arviointityokaluKysymysRepository = kysymysRepository,
        arviointityokaluKysymysVaihtoehtoRepository = mock(),
        pdfTextFieldValidator = validator,
        clock = Clock.systemUTC()
    )

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `rejects unsupported tool answers in drafts and final assessments before mutating data`(draft: Boolean) {
        val kouluttaja = Kayttaja(id = 2L, user = User(id = "kouluttaja"))
        val stored = Suoritusarviointi(id = 42L, arvioinninAntaja = kouluttaja, sanallinenArviointi = "Vanha arviointi")
        val date = LocalDate.of(2026, 10, 1)
        val dto = SuoritusarviointiDTO(
            id = 42L,
            sanallinenArviointi = "Uusi arviointi",
            tapahtumanAjankohta = date,
            keskenerainen = draft,
            arviointityokaluVastaukset = mutableSetOf(
                SuoritusarvioinninArviointityokalunVastausDTO(arviointityokaluKysymysId = 3L, tekstiVastaus = "Tuettu teksti"),
                SuoritusarvioinninArviointityokalunVastausDTO(arviointityokaluKysymysId = 4L, tekstiVastaus = "💗")
            )
        )
        whenever(repository.findOneById(42L)).thenReturn(Optional.of(stored))
        whenever(kayttajaRepository.findOneByUserId("kouluttaja")).thenReturn(Optional.of(kouluttaja))
        whenever(kysymysRepository.findById(3L)).thenReturn(Optional.of(ArviointityokaluKysymys(otsikko = "Erikoistujan nimi")))
        whenever(kysymysRepository.findById(4L)).thenReturn(Optional.of(ArviointityokaluKysymys(otsikko = "Ohjaajan nimi")))

        val exception = assertFailsWith<UnsupportedPdfCharactersException> {
            service.save(dto, mutableSetOf(), null, "kouluttaja")
        }

        assertThat(exception.field).isEqualTo("Ohjaajan nimi")
        assertThat(exception.unsupportedCharacters).containsExactly("💗 (U+1F497)")
        assertThat(exception.sourceId).isEqualTo(42L)
        assertThat(exception.sourceDate).isEqualTo(date)
        assertThat(stored.sanallinenArviointi).isEqualTo("Vanha arviointi")
        assertThat(stored.arviointityokaluVastaukset).isEmpty()
        verify(repository, never()).save(any())
        verifyNoInteractions(mailService)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `stores allowlisted rich text for both assessment authors`(itsearviointi: Boolean) {
        val stored = valmisteleArviointi()
        val html = "<p><strong>Arvio &amp; palaute</strong><br />Jatko</p>"
        val submitted = html + "<script>💗</script>"

        lahetaArviointi(submitted, itsearviointi, draft = !itsearviointi)

        assertThat(stored.sanallinenArviointi).isEqualTo(if (itsearviointi) "Arviointi" else html)
        assertThat(stored.sanallinenItsearviointi).isEqualTo(if (itsearviointi) html else "Itsearviointi")
        verify(repository).save(stored)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `validates decoded PDF text in both narrative fields before saving`(itsearviointi: Boolean) {
        valmisteleArviointi()

        val error = assertFailsWith<UnsupportedPdfCharactersException> {
            lahetaArviointi("<p>&#x1F497;</p>", itsearviointi)
        }

        assertThat(error.field).isEqualTo(if (itsearviointi) "sanallinen-itsearviointi" else "sanallinen-kokonaisarviointi")
        assertThat(error.unsupportedCharacters).containsExactly("💗 (U+1F497)")
        verify(repository, never()).save(any())
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `rejects an empty formatted submission before saving or editing the request`(itsearviointi: Boolean) {
        val stored = valmisteleArviointi()

        val error = assertFailsWith<BadRequestAlertException> {
            lahetaArviointi("<p>&nbsp;<br /></p><script>ignored</script>", itsearviointi)
        }

        assertThat(error.errorKey).isEqualTo("dataillegal.sanallinen-arviointi-pakollinen")
        assertThat(stored.arvioitavaTapahtuma).isEqualTo("Tapahtuma")
        verify(repository, never()).save(any())
    }

    @Test
    fun `saves a trainer draft with an empty rich-text field`() {
        val stored = valmisteleArviointi()

        lahetaArviointi("<p><br /></p>", itsearviointi = false, draft = true)

        assertThat(stored.sanallinenArviointi).isNull()
        assertThat(stored.arviointiAika).isNull()
        verify(repository).save(stored)
    }

    private fun valmisteleArviointi(): Suoritusarviointi {
        val kouluttaja = Kayttaja(id = 2L)
        val erikoistuvaLaakari = ErikoistuvaLaakari(id = 3L)
        val stored = Suoritusarviointi(
            id = 42L,
            arvioinninAntaja = kouluttaja,
            tyoskentelyjakso = Tyoskentelyjakso(opintooikeus = Opintooikeus(erikoistuvaLaakari = erikoistuvaLaakari)),
            arvioitavaTapahtuma = "Tapahtuma",
            sanallinenArviointi = "Arviointi",
            sanallinenItsearviointi = "Itsearviointi"
        )
        whenever(repository.findOneById(42L)).thenReturn(Optional.of(stored))
        whenever(repository.save(stored)).thenReturn(stored)
        whenever(kayttajaRepository.findOneByUserId("kouluttaja")).thenReturn(Optional.of(kouluttaja))
        whenever(erikoistuvaLaakariRepository.findOneByKayttajaUserId("erikoistuja")).thenReturn(erikoistuvaLaakari)
        whenever(mapper.toDto(stored)).thenReturn(SuoritusarviointiDTO(id = 42L))
        return stored
    }

    private fun lahetaArviointi(html: String, itsearviointi: Boolean, draft: Boolean = false) = service.save(
        SuoritusarviointiDTO(
            id = 42L,
            arvioitavaTapahtuma = "Päivitetty tapahtuma",
            sanallinenArviointi = html,
            sanallinenItsearviointi = html,
            keskenerainen = draft
        ),
        mutableSetOf(), null, if (itsearviointi) "erikoistuja" else "kouluttaja"
    )
}
