package fi.elsapalvelu.elsa.cleanup

import fi.elsapalvelu.elsa.repository.koejakso.KoejaksonKoulutussopimusKouluttajaRepository
import fi.elsapalvelu.elsa.repository.koejakso.KoejaksonKoulutussopimusRepository
import org.springframework.stereotype.Component
import java.time.LocalDate

interface KoulutussopimuksenCleanupService {
    fun cleanup(opintooikeusId: Long)
}


@Component
class KoulutussopimuksenCleanupServiceImpl(
    private val koejaksonKoulutussopimusRepository: KoejaksonKoulutussopimusRepository,
    private val koejaksonKoulutussopimusKouluttajaRepository: KoejaksonKoulutussopimusKouluttajaRepository
) : KoulutussopimuksenCleanupService {

    override fun cleanup(opintooikeusId: Long) {
        val date = LocalDate.of(1970, 1, 1)
        val koulutusSopimusIds = koejaksonKoulutussopimusRepository.clean(date, opintooikeusId)
        if (koulutusSopimusIds.isNotEmpty()) {
            koejaksonKoulutussopimusKouluttajaRepository.cleanup(koulutusSopimusIds)
        }

    }

}
