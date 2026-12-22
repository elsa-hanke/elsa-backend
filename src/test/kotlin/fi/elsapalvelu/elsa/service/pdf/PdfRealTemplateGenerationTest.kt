package fi.elsapalvelu.elsa.service.pdf

import fi.elsapalvelu.elsa.config.ThymeleafConfiguration
import fi.elsapalvelu.elsa.service.PdfContentValidator
import fi.elsapalvelu.elsa.service.impl.valmistuminen.pdf.PdfCachingResourceRetriever
import fi.elsapalvelu.elsa.service.impl.valmistuminen.pdf.PdfServiceImpl
import fi.elsapalvelu.elsa.service.metrics.PdfGenerationMetricsService
import fi.elsapalvelu.elsa.web.rest.errors.UnsupportedPdfCharactersException
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.apache.pdfbox.Loader
import org.apache.pdfbox.text.PDFTextStripper
import org.apache.pdfbox.text.TextPosition
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.context.support.ResourceBundleMessageSource
import org.springframework.core.io.ClassPathResource
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import kotlin.test.assertFailsWith

class PdfRealTemplateGenerationTest {
    private val engine = ThymeleafConfiguration().templateEngine().apply {
        setTemplateEngineMessageSource(ResourceBundleMessageSource().apply {
            setBasename("i18n/messages")
            setDefaultEncoding("UTF-8")
            setFallbackToSystemLocale(false)
        })
    }
    private val validator = PdfTextTestSupport.fieldValidator()
    private val service = PdfServiceImpl(
        engine, PdfGenerationMetricsService(SimpleMeterRegistry()), PdfContentValidator(), validator,
        PdfCachingResourceRetriever()
    ).apply {
        colorProfile = ClassPathResource("sRGB_CS_profile.icm")
        liberationSerifFont = ClassPathResource("fonts/LiberationSerif-Regular.ttf")
        liberationSerifFontBold = ClassPathResource("fonts/LiberationSerif-Bold.ttf")
        notoSansFont = ClassPathResource("fonts/NotoSans-Regular.ttf")
        notoSansFontItalic = ClassPathResource("fonts/NotoSans-Italic.ttf")
    }

    @ParameterizedTest
    @MethodSource("templates")
    fun `real Finnish templates preserve accepted text through HTML rewriting and PDF generation`(template: String) {
        val text = "Ääkköset – Jyväskylä → • €"
        validator.validate(listOf("kentta" to text))
        val output = ByteArrayOutputStream()
        service.luoPdf(template, PdfTemplateTestFixture(text).context(template), output)

        Loader.loadPDF(output.toByteArray()).use { document ->
            assertThat(document.numberOfPages).isGreaterThan(0)
            val extracted = PDFTextStripper().getText(document).replace(Regex("\\s+"), " ")
            assertThat(extracted).contains(text)
            assertThat(extracted).doesNotContain("�", "??")
            val xmp = document.documentCatalog.metadata.exportXMPMetadata().use { it.readAllBytes() }
            assertThat(String(xmp, StandardCharsets.UTF_8)).contains("pdfaid:part", "pdfaid:conformance")
        }
    }

    @ParameterizedTest
    @MethodSource("templates")
    fun `real templates reject legacy unsupported text before writing PDF bytes`(template: String) {
        val output = ByteArrayOutputStream()
        val error = assertFailsWith<UnsupportedPdfCharactersException> {
            service.luoPdf(template, PdfTemplateTestFixture("💗").context(template), output)
        }
        assertThat(error.unsupportedCharacters).containsExactly("💗 (U+1F497)")
        assertThat(output.size()).isZero()
    }

    @ParameterizedTest
    @ValueSource(strings = ["pdf/valmistumisenyhteenveto.html", "pdf/valmistumisenyhteenveto_yek.html"])
    fun `graduation summary renders the expired credits explanation`(template: String) {
        val html = "<p><strong>Työskentely &amp; suoritukset</strong><br />Perustelu &lt;10 vuotta</p>" +
            "<table><tbody><tr><td>Aiempi jakso</td><td>Kuusi kuukautta</td></tr></tbody></table>"
        val context = PdfTemplateTestFixture("Valmistuminen", selvitysVanhentuneistaSuorituksista = html).context(template)
        val output = ByteArrayOutputStream()
        service.luoPdf(template, context, output)

        Loader.loadPDF(output.toByteArray()).use { document ->
            val extracted = PDFTextStripper().getText(document)
            assertThat(extracted.lines().map(String::trim)).containsSubsequence("Työskentely & suoritukset", "Perustelu <10 vuotta")
            assertThat(extracted).contains("Aiempi jakso", "Kuusi kuukautta").doesNotContain("<strong>", "<table>", "&amp;")
        }
        assertThat(engine.process(template, context)).contains(html)
    }

    @Test
    fun `follow-up PDF renders formatted objectives and keeps line breaks and literal symbols`() {
        val template = "pdf/erikoistujantiedot/seurantajakso.html"
        val firstLine = "Vertaile <havaintoja> & kirjaa tulos."
        val secondLine = "Tarkista tulos seuraavalla jaksolla."
        val html = "<p><strong>Vertaile &lt;havaintoja&gt; &amp; kirjaa tulos.</strong><br /><br />$secondLine</p>"
        val context = PdfTemplateTestFixture("Seurantajakso", html).context(template)
        val output = ByteArrayOutputStream()
        service.luoPdf(template, context, output)

        Loader.loadPDF(output.toByteArray()).use { document ->
            val extracted = PDFTextStripper().getText(document)
            assertThat(extracted.lines().map(String::trim)).containsSubsequence(firstLine, secondLine)
            assertThat(extracted).doesNotContain("<strong>", "&amp;")
        }
        assertThat(engine.process(template, context)).contains(html)
    }

    @Test
    fun `follow-up PDF renders formatting in the trainee's notes and goals`() {
        val template = "pdf/erikoistujantiedot/seurantajakso.html"
        val html = "<p><strong>Oma arvio &amp; palaute</strong><br />Seuraava rivi</p>" +
            "<table><tbody><tr><td>Osaaminen</td><td>Ohjatusti</td></tr></tbody></table>"
        val lisahuomioita = "<p><em>Lisähuomio &amp; ehdotus</em><br /><br />Jatketaan :)</p>"
        val seuraavanJaksonTavoitteet = "<p><strong>Tavoitteet &amp; suunnitelma</strong><br />◦ Harjoittelu</p>"
        val context = PdfTemplateTestFixture("Seurantajakso").context(template).apply {
            val seurantajakso = getVariable("seurantajakso") as Map<*, *>
            setVariable(
                "seurantajakso",
                seurantajakso + mapOf("omaArviointi" to html, "lisahuomioita" to lisahuomioita, "seuraavanJaksonTavoitteet" to seuraavanJaksonTavoitteet)
            )
        }
        val output = ByteArrayOutputStream()
        service.luoPdf(template, context, output)

        Loader.loadPDF(output.toByteArray()).use { document ->
            val extracted = PDFTextStripper().getText(document)
            assertThat(extracted.lines().map(String::trim)).containsSubsequence("Oma arvio & palaute", "Seuraava rivi")
            assertThat(extracted.lines().map(String::trim)).containsSubsequence("Lisähuomio & ehdotus", "Jatketaan :)")
            assertThat(extracted.lines().map(String::trim)).containsSubsequence("Tavoitteet & suunnitelma", "◦ Harjoittelu")
            assertThat(extracted).contains("Osaaminen", "Ohjatusti").doesNotContain("<strong>", "<table>", "&amp;")
        }
        assertThat(engine.process(template, context)).contains(html, lisahuomioita, seuraavanJaksonTavoitteet)
    }

    @Test
    fun `follow-up PDF renders trainer assessment formatting and breaks`() {
        val template = "pdf/erikoistujantiedot/seurantajakso.html"
        val html = "<p><strong>Arvio &amp; palaute</strong><br />Seuraava tavoite :)</p>" +
            "<table><tbody><tr><td>Osaaminen</td><td>Ohjatusti</td></tr></tbody></table>"
        val context = PdfTemplateTestFixture("Seurantajakso").context(template).apply {
            val seurantajakso = getVariable("seurantajakso") as Map<*, *>
            setVariable("seurantajakso", seurantajakso + ("kouluttajanArvio" to html))
        }
        val output = ByteArrayOutputStream()
        service.luoPdf(template, context, output)

        Loader.loadPDF(output.toByteArray()).use { document ->
            val extracted = PDFTextStripper().getText(document)
            assertThat(extracted.lines().map(String::trim)).containsSubsequence("Arvio & palaute", "Seuraava tavoite :)")
            assertThat(extracted).contains("Osaaminen", "Ohjatusti").doesNotContain("<strong>", "<table>", "&amp;")
        }
        assertThat(engine.process(template, context)).contains(html)
    }

    @Test
    fun `follow-up PDF renders formatted specialty readiness`() {
        val template = "pdf/erikoistujantiedot/seurantajakso.html"
        val html = "<p><strong>Ohjattu\u00a0vastaanotto &amp; arviointi</strong><br />Seuraava rivi</p>" +
            "<table><tbody><tr><td>Osaaminen</td><td>Ohjatusti</td></tr></tbody></table>"
        val context = PdfTemplateTestFixture("Seurantajakso").context(template).apply {
            val seurantajakso = getVariable("seurantajakso") as Map<*, *>
            setVariable("seurantajakso", seurantajakso + ("erikoisalanTyoskentelyvalmiudet" to html))
        }
        val output = ByteArrayOutputStream()
        service.luoPdf(template, context, output)

        Loader.loadPDF(output.toByteArray()).use { document ->
            val extracted = PDFTextStripper().getText(document).replace('\u00a0', ' ')
            assertThat(extracted.lines().map(String::trim))
                .containsSubsequence("Ohjattu vastaanotto & arviointi", "Seuraava rivi")
            assertThat(extracted).contains("Osaaminen", "Ohjatusti").doesNotContain("<strong>", "<table>", "&amp;")
        }
        assertThat(engine.process(template, context)).contains(html)
    }

    @Test
    fun `follow-up PDF renders formatted actions and reporting`() {
        val template = "pdf/erikoistujantiedot/seurantajakso.html"
        val html = "<p><strong>Sovi seuranta &amp; arviointi</strong><br /><br />◦ Kirjaa tulos</p>"
        val context = PdfTemplateTestFixture("Seurantajakso").context(template).apply {
            val seurantajakso = getVariable("seurantajakso") as Map<*, *>
            setVariable("seurantajakso", seurantajakso + ("jatkotoimetJaRaportointi" to html))
        }
        val output = ByteArrayOutputStream()
        service.luoPdf(template, context, output)

        Loader.loadPDF(output.toByteArray()).use { document ->
            val extracted = PDFTextStripper().getText(document)
            assertThat(extracted.lines().map(String::trim))
                .containsSubsequence("Sovi seuranta & arviointi", "◦ Kirjaa tulos")
            assertThat(extracted).doesNotContain("<strong>", "&amp;")
        }
        assertThat(engine.process(template, context)).contains(html)
    }

    @Test
    fun `procedure PDF renders formatted additional details`() {
        val template = "pdf/erikoistujantiedot/suoritemerkinta.html"
        val html = "<p><strong>L&amp;T</strong><br />Lisätieto</p>"
        val context = PdfTemplateTestFixture("Suoritemerkintä", lisatiedot = html).context(template)
        val output = ByteArrayOutputStream()
        service.luoPdf(template, context, output)

        Loader.loadPDF(output.toByteArray()).use { document ->
            val extracted = PDFTextStripper().getText(document)
            assertThat(extracted.lines().map(String::trim)).containsSubsequence("L&T", "Lisätieto")
            assertThat(extracted).doesNotContain("<strong>", "&amp;")
        }
        assertThat(engine.process(template, context)).contains(html)
    }

    @Test
    fun `diary PDF renders formatted reflections`() {
        val template = "pdf/erikoistujantiedot/paivittaisetmerkinnat.html"
        val html = "<p><strong>Opitut asiat &amp; soveltaminen</strong><br />Seuraava rivi</p>"
        val context = PdfTemplateTestFixture("Päiväkirja", paivakirjamerkinnanReflektio = html).context(template)
        val output = ByteArrayOutputStream()
        service.luoPdf(template, context, output)

        Loader.loadPDF(output.toByteArray()).use { document ->
            val extracted = PDFTextStripper().getText(document)
            assertThat(extracted.lines().map(String::trim)).containsSubsequence("Opitut asiat & soveltaminen", "Seuraava rivi")
            assertThat(extracted).doesNotContain("<strong>", "&amp;")
        }
        assertThat(engine.process(template, context)).contains(html)
    }

    @Test
    fun `assessment PDF renders both narratives with breaks and table cells`() {
        val template = "pdf/erikoistujantiedot/arviointi.html"
        val sanallinenArviointiHtml = "<p><strong>Arvio &amp; palaute</strong><br />Seuraava tavoite</p>" +
            """<table><tbody><tr><td colspan="2">Arviointiperusteet</td></tr><tr><td>Osaaminen</td><td>3</td></tr></tbody></table>"""
        val sanallinenItsearviointiHtml = "<p><em>Oma arvio &lt;tavoitteesta&gt;</em><br />Sovellan opittua</p>"
        val context = PdfTemplateTestFixture("Arviointi").context(template).apply {
            val arviointi = getVariable("arviointi") as Map<*, *>
            setVariable("arviointi", arviointi + mapOf(
                "sanallinenArviointi" to sanallinenArviointiHtml,
                "sanallinenItsearviointi" to sanallinenItsearviointiHtml
            ))
        }
        val output = ByteArrayOutputStream()
        service.luoPdf(template, context, output)

        Loader.loadPDF(output.toByteArray()).use { document ->
            val extracted = PDFTextStripper().getText(document)
            assertThat(extracted.lines().map(String::trim)).containsSubsequence(
                "Arvio & palaute", "Seuraava tavoite", "Arviointiperusteet", "Oma arvio <tavoitteesta>", "Sovellan opittua"
            )
            assertThat(extracted).contains("Osaaminen").doesNotContain("<strong>", "<table>", "<em>", "&amp;")
        }
        assertThat(engine.process(template, context)).contains(sanallinenArviointiHtml, sanallinenItsearviointiHtml)
    }

    @Test
    fun `training plan PDF renders the formatted sections`() {
        val template = "pdf/erikoistujantiedot/koulutussuunnitelma.html"
        val html = "<p><strong>Työ &amp;#39;123&amp;#39;</strong><br />Opinnot jatkuvat</p>"
        val vahvuudet = "<p><strong>Vahva kuuntelija</strong><br />Tieto-osaaminen</p>"
        val tulevaisuudenVisiointi = "<p><strong>♦ Tavoite</strong><br />→ Seuraava askel</p>"
        val osaamisenKartuttaminen = "<p><strong>Osaamisen kehittäminen</strong><br />Harjoittelen palautetta</p>"
        val elamankentta = "<p>Vapaa-aika</p><table><tbody><tr><td>Viikonloppu</td><td>Retkeily</td></tr></tbody></table>" +
            "<p>Palautuminen</p>"
        val motivaatiokirje = "<p><strong>Motivaatio</strong><br />Haluan oppia lisää</p>"
        val context = PdfTemplateTestFixture("Koulutussuunnitelma").context(template).apply {
            setVariable("opiskeluJaTyohistoriaHtml", html)
            setVariable("vahvuudetHtml", vahvuudet)
            setVariable("tulevaisuudenVisiointiHtml", tulevaisuudenVisiointi)
            setVariable("osaamisenKartuttaminenHtml", osaamisenKartuttaminen)
            setVariable("elamankenttaHtml", elamankentta)
            setVariable("motivaatiokirjeHtml", motivaatiokirje)
        }
        val output = ByteArrayOutputStream()
        service.luoPdf(template, context, output)

        Loader.loadPDF(output.toByteArray()).use { document ->
            val positions = mutableListOf<TextPosition>()
            val extracted = object : PDFTextStripper() {
                override fun processTextPosition(text: TextPosition) {
                    positions.add(text)
                    super.processTextPosition(text)
                }
            }.getText(document)
            val lines = extracted.lines().map(String::trim)
            assertThat(lines).containsSubsequence("Työ &#39;123&#39;", "Opinnot jatkuvat")
            assertThat(lines).containsSubsequence("Vahva kuuntelija", "Tieto-osaaminen")
            assertThat(lines).containsSubsequence("♦ Tavoite", "→ Seuraava askel")
            assertThat(lines).containsSubsequence("Osaamisen kehittäminen", "Harjoittelen palautetta")
            assertThat(lines).containsSubsequence("Vapaa-aika", "Palautuminen")
            assertThat(lines).containsSubsequence("Motivaatio", "Haluan oppia lisää")
            assertThat(extracted).contains("Viikonloppu", "Retkeily")
            assertThat(extracted).doesNotContain("<strong>", "&amp;#39;")

            val renderedText = positions.joinToString("") { it.unicode }
            val positionsByCharacter = positions.flatMap { position -> position.unicode.map { position } }
            val firstCell = positionsByCharacter[renderedText.indexOf("Viikonloppu") + "Viikonloppu".lastIndex]
            val secondCell = positionsByCharacter[renderedText.indexOf("Retkeily")]
            assertThat(secondCell.yDirAdj).isEqualTo(firstCell.yDirAdj)
            assertThat(secondCell.xDirAdj - (firstCell.xDirAdj + firstCell.widthDirAdj)).isGreaterThan(8f)
        }
        assertThat(engine.process(template, context))
            .contains(html, vahvuudet, tulevaisuudenVisiointi, osaamisenKartuttaminen, elamankentta, motivaatiokirje)
    }

    @Test
    fun `template matrix covers every PDF template resource`() {
        // New templates must be added to this matrix instead of silently losing coverage.
        val resources = PathMatchingResourcePatternResolver()
            .getResources("classpath*:templates/pdf/**/*.html")
            .map { it.url.toString().substringAfter("templates/") }.toSet()
        assertThat(templates().toSet()).isEqualTo(resources)
    }

    companion object {
        @JvmStatic
        fun templates(): List<String> = listOf(
            "pdf/koulutussopimus.html", "pdf/vastuuhenkilonarvio.html",
            "pdf/valmistumisenyhteenveto.html", "pdf/valmistumisenyhteenveto_yek.html",
            "pdf/erikoistujantiedot/koulutussuunnitelma.html", "pdf/erikoistujantiedot/paivittaisetmerkinnat.html",
            "pdf/erikoistujantiedot/arviointi.html", "pdf/erikoistujantiedot/arvioinnit.html",
            "pdf/erikoistujantiedot/seurantajakso.html", "pdf/erikoistujantiedot/suoritemerkinta.html",
            "pdf/erikoistujantiedot/suoritemerkinnat.html"
        )
    }
}
