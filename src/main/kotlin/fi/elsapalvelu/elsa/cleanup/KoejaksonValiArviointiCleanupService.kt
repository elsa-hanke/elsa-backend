package fi.elsapalvelu.elsa.cleanup

import org.springframework.stereotype.Component


interface KoejaksonValiArviointiCleanupService {
    fun cleanKoejaksonValiArviointi(opintoOikeusId: Long)
}

@Component
class KoejaksonValiArviointiCleanupServiceImpl(
    private val koejaksonValiarviointiRepository: fi.elsapalvelu.elsa.repository.koejakso.KoejaksonValiarviointiRepository
) : KoejaksonValiArviointiCleanupService {

    override fun  cleanKoejaksonValiArviointi(opintoOikeusId: Long) {
        this.koejaksonValiarviointiRepository.cleanKeskustelu(opintoOikeusId);
    }
}

