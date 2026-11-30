package fi.elsapalvelu.elsa.cleanup

import fi.elsapalvelu.elsa.domain.koulutus.Opintosuoritus
import org.springframework.stereotype.Component

interface  OpintosuorituksetCleanupService {

    fun cleanOpintosuoritukset(opintosuoritukset: Set<Opintosuoritus>)

    fun cleanOpintosuoritus(opintosuoritus: Opintosuoritus)
}

@Component
<<<<<<< HEAD
class OpintosuorituksetCleanupServiceImpl () : OpintosuorituksetCleanupService {
=======
class OpintosuorituksetCleanupServiceImpl: OpintosuorituksetCleanupService {
>>>>>>> ff512ba0c9dcd582ed25b0693dbc2c1b7dba8028

    override fun cleanOpintosuoritukset(opintosuoritukset: Set<Opintosuoritus>) {
        opintosuoritukset.forEach { cleanOpintosuoritus(it) }
    }

    override fun cleanOpintosuoritus(opintosuoritus: Opintosuoritus) {
        val s = "s t o p"

    }
}
