package fi.elsapalvelu.elsa.service.dto.kayttajahallinta

import java.time.LocalDate
import fi.elsapalvelu.elsa.domain.kayttaja.KayttajatilinTila
import fi.elsapalvelu.elsa.service.dto.kayttaja.KayttajahallintaYliopistoErikoisalaDTO
import java.io.Serializable
import jakarta.validation.constraints.NotNull

data class KayttajahallintaKayttajaListItemDTO(

    @get: NotNull
    var kayttajaId: Long? = null,

    @get: NotNull
    var etunimi: String? = null,

    @get: NotNull
    var sukunimi: String? = null,

    var syntymaaika: LocalDate? = null,

    @get: NotNull
    var yliopistotAndErikoisalat: List<KayttajahallintaYliopistoErikoisalaDTO> = emptyList(),

    @get: NotNull
    var kayttajatilinTila: KayttajatilinTila? = null

) : Serializable {
    override fun toString() = "KayttajahallintaKayttajaListItemDTO"

    companion object {
        private const val serialVersionUID = 1L
    }
}

