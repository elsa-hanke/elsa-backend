package fi.elsapalvelu.elsa.repository.kayttaja

import fi.elsapalvelu.elsa.domain.kayttaja.AsiakirjaData
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional

@Repository
interface AsiakirjaDataRepository : JpaRepository<AsiakirjaData, Long> {
    @Transactional
    @Modifying
    @Query("update asiakirja_data set data = :data where id = :id",
        nativeQuery = true)

    fun updateDataById(data: ByteArray, id: Long)

    @Transactional
    @Modifying
    @Query("update asiakirja_data set data = :data where id in :ids",
        nativeQuery = true)
    fun updateDataByIds(data: ByteArray, ids: List<Long>)

}
