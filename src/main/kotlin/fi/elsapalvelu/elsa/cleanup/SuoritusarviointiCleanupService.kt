package fi.elsapalvelu.elsa.cleanup

import fi.elsapalvelu.elsa.domain.arviointi.Suoritusarviointi
import org.springframework.stereotype.Component


interface SuoritusarviointiCleanupService {

    fun cleanSuoritusarviointi(suoritusarviointi: Suoritusarviointi)
    fun cleanSuoritusarvioinnit(suoritusarvioinnit: Set<Suoritusarviointi>?)

}

@Component
<<<<<<< HEAD
class SuoritusarviointiCleanupServiceImpl() : SuoritusarviointiCleanupService {
=======
class SuoritusarviointiCleanupServiceImpl : SuoritusarviointiCleanupService {
>>>>>>> ff512ba0c9dcd582ed25b0693dbc2c1b7dba8028

    override fun cleanSuoritusarvioinnit(suoritusarvioinnit: Set<Suoritusarviointi>?) {
        suoritusarvioinnit?.forEach { cleanSuoritusarviointi(it) }
    }

    override fun cleanSuoritusarviointi(suoritusarviointi: Suoritusarviointi) {
        val s = "s t o p"
<<<<<<< HEAD
=======

>>>>>>> ff512ba0c9dcd582ed25b0693dbc2c1b7dba8028
    }

}
