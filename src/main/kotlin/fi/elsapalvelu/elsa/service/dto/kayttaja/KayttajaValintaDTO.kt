package fi.elsapalvelu.elsa.service.dto.kayttaja

import java.io.Serializable

data class KayttajaValintaDTO(
    val id: Long,
    val etunimi: String?,
    val sukunimi: String?,
    val sahkoposti: String?,
    val nimike: String?
) : Serializable {
    val nimi: String
        get() = "$etunimi $sukunimi"

    override fun toString() = "KayttajaValintaDTO{id=$id}"

    companion object {
        private const val serialVersionUID = 1L
    }
}
