package fi.elsapalvelu.elsa.service.kayttaja

import fi.elsapalvelu.elsa.service.dto.kayttaja.UserDTO
import fi.elsapalvelu.elsa.service.dto.kayttajahallinta.KayttajienYhdistaminenDTO
import fi.elsapalvelu.elsa.service.dto.kayttajahallinta.KayttajienYhdistaminenResult

interface KayttajienYhdistaminenService {

    fun yhdistaKayttajatilit(
        kayttajienYhdistaminenDto: KayttajienYhdistaminenDTO,
        yhdistaja: UserDTO
    ): List<KayttajienYhdistaminenResult>

}
