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
    fun `stores allowlisted rich text for both assessment authors`(selfAssessment: Boolean) {
        val stored = prepareAssessment()
        val html = "<p><strong>Arvio &amp; palaute</strong><br />Jatko</p>"
        val submitted = html + "<script>💗</script>"

        submitAssessment(submitted, selfAssessment, draft = !selfAssessment)

        assertThat(stored.sanallinenArviointi).isEqualTo(if (selfAssessment) "Arviointi" else html)
        assertThat(stored.sanallinenItsearviointi).isEqualTo(if (selfAssessment) html else "Itsearviointi")
        verify(repository).save(stored)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `validates decoded PDF text in both narrative fields before saving`(selfAssessment: Boolean) {
        prepareAssessment()

        val error = assertFailsWith<UnsupportedPdfCharactersException> {
            submitAssessment("<p>&#x1F497;</p>", selfAssessment)
        }

        assertThat(error.field).isEqualTo(if (selfAssessment) "sanallinen-itsearviointi" else "sanallinen-kokonaisarviointi")
        assertThat(error.unsupportedCharacters).containsExactly("💗 (U+1F497)")
        verify(repository, never()).save(any())
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `rejects an empty formatted submission before saving or editing the request`(selfAssessment: Boolean) {
        val stored = prepareAssessment()

        val error = assertFailsWith<BadRequestAlertException> {
            submitAssessment("<p>&nbsp;<br /></p><script>ignored</script>", selfAssessment)
        }

        assertThat(error.errorKey).isEqualTo("dataillegal.sanallinen-arviointi-pakollinen")
        assertThat(stored.arvioitavaTapahtuma).isEqualTo("Tapahtuma")
        verify(repository, never()).save(any())
    }

    @Test
    fun `saves a trainer draft with an empty rich-text field`() {
        val stored = prepareAssessment()

        submitAssessment("<p><br /></p>", selfAssessment = false, draft = true)

        assertThat(stored.sanallinenArviointi).isNull()
        assertThat(stored.arviointiAika).isNull()
        verify(repository).save(stored)
    }

    private fun prepareAssessment(): Suoritusarviointi {
        val trainer = Kayttaja(id = 2L)
        val trainee = ErikoistuvaLaakari(id = 3L)
        val stored = Suoritusarviointi(
            id = 42L,
            arvioinninAntaja = trainer,
            tyoskentelyjakso = Tyoskentelyjakso(opintooikeus = Opintooikeus(erikoistuvaLaakari = trainee)),
            arvioitavaTapahtuma = "Tapahtuma",
            sanallinenArviointi = "Arviointi",
            sanallinenItsearviointi = "Itsearviointi"
        )
        whenever(repository.findOneById(42L)).thenReturn(Optional.of(stored))
        whenever(repository.save(stored)).thenReturn(stored)
        whenever(kayttajaRepository.findOneByUserId("kouluttaja")).thenReturn(Optional.of(trainer))
        whenever(erikoistuvaLaakariRepository.findOneByKayttajaUserId("erikoistuja")).thenReturn(trainee)
        whenever(mapper.toDto(stored)).thenReturn(SuoritusarviointiDTO(id = 42L))
        return stored
    }

    private fun submitAssessment(html: String, selfAssessment: Boolean, draft: Boolean = false) = service.save(
        SuoritusarviointiDTO(
            id = 42L,
            arvioitavaTapahtuma = "Päivitetty tapahtuma",
            sanallinenArviointi = html,
            sanallinenItsearviointi = html,
            keskenerainen = draft
        ),
        mutableSetOf(), null, if (selfAssessment) "erikoistuja" else "kouluttaja"
    )
}
