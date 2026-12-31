package fi.elsapalvelu.elsa.repository.koejakso

import fi.elsapalvelu.elsa.domain.koejakso.KoulutussopimuksenKouluttaja
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

@Repository
interface KoejaksonKoulutussopimusKouluttajaRepository: JpaRepository<KoulutussopimuksenKouluttaja, Long> {

    @Transactional(propagation = Propagation.MANDATORY)
    @Modifying
    @Query("update koulutussopimuksen_kouluttaja set toimipaikka= null, lahiosoite=null, postitoimipaikka=null, sopimus_hyvaksytty=null where koulutussopimus_id in :koulutussopimusIds",
        nativeQuery = true)
    fun cleanup(koulutussopimusIds: List<Long>)
}
