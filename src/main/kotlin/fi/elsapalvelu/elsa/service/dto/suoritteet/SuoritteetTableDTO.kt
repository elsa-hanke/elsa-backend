package fi.elsapalvelu.elsa.service.dto.suoritteet

import java.io.Serializable
import java.util.*

import fi.elsapalvelu.elsa.service.dto.arviointi.ArviointiasteikkoDTO
class SuoritteetTableDTO(

    var suoritteenKategoriat: Set<SuoritteenKategoriaDTO> = emptySet(),

    var aiemmatKategoriat: Set<SuoritteenKategoriaDTO> = emptySet(),

    var suoritemerkinnat: Set<SuoritemerkintaDTO> = emptySet(),

    var arviointiasteikko: ArviointiasteikkoDTO? = null

) : Serializable {
    companion object {
        private const val serialVersionUID = 1L
    }

    override fun toString() = "SuoritteetTableDTO"
}
