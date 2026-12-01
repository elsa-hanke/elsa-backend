package fi.elsapalvelu.elsa.service.dto.suoritteet

import java.io.Serializable

import fi.elsapalvelu.elsa.service.dto.arviointi.ArviointiasteikkoDTO
import fi.elsapalvelu.elsa.service.dto.perustiedot.ErikoisalaDTO
import fi.elsapalvelu.elsa.service.dto.perustiedot.KuntaDTO
import fi.elsapalvelu.elsa.service.dto.tyoskentely.TyoskentelyjaksoDTO
class SuoritemerkintaFormDTO(

    var tyoskentelyjaksot: Set<TyoskentelyjaksoDTO> = emptySet(),

    var kunnat: Set<KuntaDTO> = emptySet(),

    var erikoisalat: Set<ErikoisalaDTO> = emptySet(),

    var suoritteenKategoriat: Set<SuoritteenKategoriaDTO> = emptySet(),

    var arviointiasteikko: ArviointiasteikkoDTO? = null

) : Serializable {
    companion object {
        private const val serialVersionUID = 1L
    }
    override fun toString() = "SuoritemerkintaFormDTO"
}
