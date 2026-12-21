package fi.elsapalvelu.elsa.service.dto.arviointi

import java.io.Serializable

import fi.elsapalvelu.elsa.service.dto.kayttaja.KayttajaValintaDTO
import fi.elsapalvelu.elsa.service.dto.perustiedot.ErikoisalaDTO
import fi.elsapalvelu.elsa.service.dto.perustiedot.KuntaDTO
import fi.elsapalvelu.elsa.service.dto.tyoskentely.TyoskentelyjaksoDTO
data class ArviointipyyntoFormDTO(

    var tyoskentelyjaksot: Set<TyoskentelyjaksoDTO> = emptySet(),

    var kunnat: Set<KuntaDTO> = emptySet(),

    var erikoisalat: Set<ErikoisalaDTO> = emptySet(),

    var arvioitavanKokonaisuudenKategoriat: Set<ArvioitavanKokonaisuudenKategoriaDTO> = emptySet(),

    var kouluttajatAndVastuuhenkilot: Set<KayttajaValintaDTO> = emptySet()

) : Serializable {
    override fun toString() = "ArviointipyyntoFormDTO"

    companion object {
        private const val serialVersionUID = 1L
    }
}

