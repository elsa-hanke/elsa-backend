package fi.elsapalvelu.elsa.cleanup

import fi.elsapalvelu.elsa.repository.koejakso.KoejaksonKoulutussopimusRepository
import org.springframework.stereotype.Component

interface koulutussopimuksen_kouluttajaCleanupService {
}

@Component
class koulutussopimuksen_kouluttajaCleanupServiceImpl(
    private val KoejaksonKoulutussopimusRepository: KoejaksonKoulutussopimusRepository
) : koulutussopimuksen_kouluttajaCleanupService {

}
