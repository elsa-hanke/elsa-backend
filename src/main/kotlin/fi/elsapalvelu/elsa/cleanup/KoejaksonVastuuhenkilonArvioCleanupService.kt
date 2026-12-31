package fi.elsapalvelu.elsa.cleanup

import fi.elsapalvelu.elsa.repository.koejakso.KoejaksonVastuuhenkilonArvioRepository
import org.springframework.stereotype.Component

interface KoejaksonVastuuhenkilonArvioCleanupService {
    fun cleanupKoejaksonVastuuhenkilonArvio(opintooikeusId: Long)
}

@Component
class KoejaksonVastuuhenkilonArvioCleanupServiceImpl(
    private val koejaksonVastuuhenkilonArvioRepository: KoejaksonVastuuhenkilonArvioRepository
): KoejaksonVastuuhenkilonArvioCleanupService {

    override fun cleanupKoejaksonVastuuhenkilonArvio(opintooikeusId: Long) {
        koejaksonVastuuhenkilonArvioRepository.cleanup(opintooikeusId)

    }

}
