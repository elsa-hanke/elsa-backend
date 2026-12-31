package fi.elsapalvelu.elsa.cleanup

import fi.elsapalvelu.elsa.repository.koejakso.KoejaksonAloituskeskusteluRepository
import org.springframework.stereotype.Component

interface KoejaksonAloituskeskusteluCleanupService {
    fun cleanKoejaksonAloituskeskustelu(opintoOikeusId: Long)
}


@Component
class KoejaksonAloituskeskusteluCleanupServiceImpl(
    private val koejaksonAloituskeskusteluRepository: KoejaksonAloituskeskusteluRepository
) : KoejaksonAloituskeskusteluCleanupService {

    override fun  cleanKoejaksonAloituskeskustelu(opintoOikeusId: Long) {
        this.koejaksonAloituskeskusteluRepository.cleanKeskustelu(opintoOikeusId);
    }
}
