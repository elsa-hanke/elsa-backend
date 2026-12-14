package fi.elsapalvelu.elsa.service.mapper.arviointi

import fi.elsapalvelu.elsa.domain.arviointi.Suoritusarviointi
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
        val trainerHtml = "<p><strong>Arviointi</strong></p><script>ignored</script>"
        val traineeHtml = """<table><tbody><tr><td colspan="2" style="color:red">Itsearviointi</td></tr></tbody></table>"""
        val assessment = Suoritusarviointi(sanallinenArviointi = trainerHtml, sanallinenItsearviointi = traineeHtml)

        val dto = mapper.toDto(assessment)

        assertThat(dto.sanallinenArviointi).isEqualTo("<p><strong>Arviointi</strong></p>")
        assertThat(dto.sanallinenItsearviointi).isEqualTo("""<table><tbody><tr><td colspan="2">Itsearviointi</td></tr></tbody></table>""")
        assertThat(assessment.sanallinenArviointi).isEqualTo(trainerHtml)
        assertThat(assessment.sanallinenItsearviointi).isEqualTo(traineeHtml)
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
    fun fromIdShouldCreateReferenceOnlyForNonNullId() {
        assertThat(mapper.fromId(1L)?.id).isEqualTo(1L)
        assertThat(mapper.fromId(null)).isNull()
    }
}
