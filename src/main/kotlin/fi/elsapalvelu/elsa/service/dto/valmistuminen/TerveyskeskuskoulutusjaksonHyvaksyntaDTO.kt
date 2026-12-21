package fi.elsapalvelu.elsa.service.dto.valmistuminen

import java.time.LocalDate
import fi.elsapalvelu.elsa.domain.perustiedot.YliopistoEnum
import fi.elsapalvelu.elsa.service.dto.enumeration.TerveyskeskuskoulutusjaksoTila
import java.io.Serializable
import java.util.*

import fi.elsapalvelu.elsa.service.dto.tyoskentely.TyoskentelyjaksoDTO
data class TerveyskeskuskoulutusjaksonHyvaksyntaDTO(

    var id: Long? = null,

    var erikoistuvanErikoisala: String? = null,

    var erikoistuvanNimi: String? = null,

    var erikoistuvanAvatar: ByteArray? = null,

    var erikoistuvanOpiskelijatunnus: String? = null,

    var erikoistuvanSyntymaaika: LocalDate? = null,

    var erikoistuvanYliopisto: YliopistoEnum? = null,

    var terveyskeskuskoulutusjaksonKesto: Double? = null,

    var laillistamispaiva: LocalDate? = null,

    var laillistamispaivanLiite: ByteArray? = null,

    var laillistamispaivanLiitteenNimi: String? = null,

    var laillistamispaivanLiitteenTyyppi: String? = null,

    var asetus: String? = null,

    var tyoskentelyjaksot: List<TyoskentelyjaksoDTO>? = emptyList(),

    var yleislaaketieteenVastuuhenkilonNimi: String? = null,

    var yleislaaketieteenVastuuhenkilonNimike: String? = null,

    var tila: TerveyskeskuskoulutusjaksoTila? = null,

    var virkailijanKorjausehdotus: String? = null,

    var vastuuhenkilonKorjausehdotus: String? = null,

    var lisatiedotVirkailijalta: String? = null,

    var virkailijanNimi: String? = null,

    var virkailijanNimike: String? = null,

    var virkailijanKuittausaika: LocalDate? = null,

    var vastuuhenkilonNimi: String? = null,

    var vastuuhenkilonNimike: String? = null,

    var vastuuhenkilonKuittausaika: LocalDate? = null,

    var opintooikeusId: Long? = null,

    var erikoisalaId: Long? = null

) : Serializable {

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TerveyskeskuskoulutusjaksonHyvaksyntaDTO) return false
        if (this.id == null) {
            return false
        }
        return Objects.equals(this.id, other.id)
    }

    override fun hashCode() = 31

    override fun toString() = "TerveyskeskuskoulutusjaksonHyvaksyntaDTO(id: $id)"

    companion object {
        private const val serialVersionUID = 1L
    }
}
