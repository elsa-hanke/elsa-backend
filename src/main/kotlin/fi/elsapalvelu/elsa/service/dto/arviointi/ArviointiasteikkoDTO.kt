package fi.elsapalvelu.elsa.service.dto.arviointi

import fi.elsapalvelu.elsa.domain.arviointi.ArviointiasteikkoTyyppi
import java.io.Serializable
import jakarta.validation.constraints.NotNull

data class ArviointiasteikkoDTO(

    var id: Long? = null,

    @get: NotNull
    var nimi: ArviointiasteikkoTyyppi? = null,

    var tasot: Set<ArviointiasteikonTasoDTO>? = emptySet()

) : Serializable {

    companion object {
        private const val serialVersionUID = 1L
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ArviointiasteikkoDTO) return false
        return id != null && id == other.id
    }

    override fun hashCode() = 31
}
