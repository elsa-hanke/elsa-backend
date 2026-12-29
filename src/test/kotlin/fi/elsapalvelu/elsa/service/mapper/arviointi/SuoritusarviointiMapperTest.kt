package fi.elsapalvelu.elsa.service.mapper.arviointi

import fi.elsapalvelu.elsa.domain.arviointi.Suoritusarviointi
import fi.elsapalvelu.elsa.domain.arviointi.SuoritusarvioinninKommentti
import fi.elsapalvelu.elsa.service.dto.arviointi.SuoritusarviointiDTO
import fi.elsapalvelu.elsa.service.mapper.kayttaja.KayttajaMapper
import fi.elsapalvelu.elsa.service.mapper.tyoskentely.TyoskentelyjaksoMapper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.springframework.test.util.ReflectionTestUtils

class SuoritusarviointiMapperTest {

    private val mapper = SuoritusarviointiMapperImpl()

    @Test
    fun sanitizesBothNarrativeAssessmentsOnReadWithoutChangingStoredValues() {
        ReflectionTestUtils.setField(mapper, "kayttajaMapper", mock<KayttajaMapper>())
        ReflectionTestUtils.setField(mapper, "tyoskentelyjaksoMapper", mock<TyoskentelyjaksoMapper>())
        ReflectionTestUtils.setField(mapper, "arviointiasteikkoMapper", mock<ArviointiasteikkoMapper>())
        val sanallinenArviointiHtml = "<p><strong>Arviointi</strong></p><script>ignored</script>"
        val sanallinenItsearviointiHtml = """<table><tbody><tr><td colspan="2" style="color:red">Itsearviointi</td></tr></tbody></table>"""
        val suoritusarviointi = Suoritusarviointi(sanallinenArviointi = sanallinenArviointiHtml, sanallinenItsearviointi = sanallinenItsearviointiHtml)

        val dto = mapper.toDto(suoritusarviointi)

        assertThat(dto.sanallinenArviointi).isEqualTo("<p><strong>Arviointi</strong></p>")
        assertThat(dto.sanallinenItsearviointi).isEqualTo("""<table><tbody><tr><td colspan="2">Itsearviointi</td></tr></tbody></table>""")
        assertThat(suoritusarviointi.sanallinenArviointi).isEqualTo(sanallinenArviointiHtml)
        assertThat(suoritusarviointi.sanallinenItsearviointi).isEqualTo(sanallinenItsearviointiHtml)
    }

    @Test
    fun partialUpdateShouldUpdateProvidedValuesAndPreserveNullValues() {
        val entity = Suoritusarviointi(
            id = 1L,
            arvioitavaTapahtuma = "Original event",
            lisatiedot = "Original details",
            lukittu = true,
            keskenerainen = true
        )
        val dto = SuoritusarviointiDTO(
            lisatiedot = "Updated details",
            lukittu = true,
            keskenerainen = true
        )

        mapper.partialUpdate(entity, dto)

        assertThat(entity.id).isEqualTo(1L)
        assertThat(entity.arvioitavaTapahtuma).isEqualTo("Original event")
        assertThat(entity.lisatiedot).isEqualTo("Updated details")
        assertThat(entity.lukittu).isTrue
        assertThat(entity.keskenerainen).isTrue
    }

    @Test
    fun partialUpdateShouldPreserveExistingCommentsWhenDtoCommentsAreNull() {
        val comment = SuoritusarvioinninKommentti(id = 1L, teksti = "Existing comment")
        val entity = Suoritusarviointi(kommentit = mutableSetOf(comment))
        val dto = SuoritusarviointiDTO(lisatiedot = "Updated details", kommentit = null)

        mapper.partialUpdate(entity, dto)

        assertThat(entity.kommentit).singleElement().isSameAs(comment)
        assertThat(entity.lisatiedot).isEqualTo("Updated details")
    }

    @Test
    fun fromIdShouldCreateReferenceOnlyForNonNullId() {
        assertThat(mapper.fromId(1L)?.id).isEqualTo(1L)
        assertThat(mapper.fromId(null)).isNull()
    }
}
