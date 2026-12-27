package fi.elsapalvelu.elsa.service.arviointi

import fi.elsapalvelu.elsa.service.dto.arviointi.SuoritusarvioinninKommenttiDTO
import java.util.*

interface SuoritusarvioinninKommenttiService {

    fun save(
        suoritusarvioinninKommenttiDTO: SuoritusarvioinninKommenttiDTO,
        userId: String
    ): SuoritusarvioinninKommenttiDTO

    fun update(
        suoritusarviointiId: Long,
        suoritusarvioinninKommenttiDTO: SuoritusarvioinninKommenttiDTO,
        userId: String
    ): SuoritusarvioinninKommenttiDTO

    fun findAll(): List<SuoritusarvioinninKommenttiDTO>

    fun findOne(id: Long): Optional<SuoritusarvioinninKommenttiDTO>

    fun delete(id: Long)
}
