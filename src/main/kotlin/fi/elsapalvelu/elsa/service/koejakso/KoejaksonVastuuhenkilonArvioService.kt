package fi.elsapalvelu.elsa.service.koejakso

import fi.elsapalvelu.elsa.service.dto.kayttaja.AsiakirjaDTO
import fi.elsapalvelu.elsa.service.dto.koejakso.KoejaksonVastuuhenkilonArvioDTO
import java.util.*

interface KoejaksonVastuuhenkilonArvioService {

    fun create(
        koejaksonVastuuhenkilonArvioDTO: KoejaksonVastuuhenkilonArvioDTO,
        opintooikeusId: Long,
        asiakirjat: Set<AsiakirjaDTO>?
    ): KoejaksonVastuuhenkilonArvioDTO?

    fun update(
        koejaksonVastuuhenkilonArvioDTO: KoejaksonVastuuhenkilonArvioDTO,
        kayttajaId: String,
        rooli: KoejaksonKasittelurooli,
        asiakirjat: Set<AsiakirjaDTO>? = null,
        deletedAsiakirjaIds: Set<Int>? = null
    ): KoejaksonVastuuhenkilonArvioDTO

    fun findOne(id: Long): Optional<KoejaksonVastuuhenkilonArvioDTO>

    fun findByOpintooikeusId(
        opintooikeusId: Long
    ): Optional<KoejaksonVastuuhenkilonArvioDTO>

    fun findOneByIdAndVastuuhenkiloUserId(
        id: Long,
        userId: String
    ): Optional<KoejaksonVastuuhenkilonArvioDTO>

    fun findTyoskentelyjaksoLiiteForVastuuhenkilo(arvioId: Long, asiakirjaId: Long, userId: String): AsiakirjaDTO?

    fun existsByIdAndVastuuhenkiloUserId(
        id: Long,
        userId: String
    ): Boolean

    fun findOneByIdAndVirkailijaUserId(
        id: Long,
        userId: String
    ): Optional<KoejaksonVastuuhenkilonArvioDTO>

    fun delete(id: Long)
}
