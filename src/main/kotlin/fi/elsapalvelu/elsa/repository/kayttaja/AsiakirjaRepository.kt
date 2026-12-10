package fi.elsapalvelu.elsa.repository.kayttaja

import fi.elsapalvelu.elsa.domain.kayttaja.Asiakirja
import fi.elsapalvelu.elsa.domain.tyoskentely.TyoskentelyjaksoTyyppi
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.stereotype.Repository

@Repository
interface AsiakirjaRepository : JpaRepository<Asiakirja, Long> {

    @EntityGraph(attributePaths = ["asiakirjaData"])
    @Query("select a from Asiakirja a where a.id = :id")
    fun findOneWithDataById(id: Long): Asiakirja?

    // Scalar query reads the persisted flag, even if a managed entity's non-updatable flag was changed in memory.
    @Query("select a.archiveSnapshot from Asiakirja a where a.id = :id")
    fun findArchiveSnapshotFlagById(id: Long): Boolean?

    @Query(
        """
        select a from Asiakirja a join a.opintooikeus o
        where o.id in :opintooikeusId and a.arviointi.id is null and a.itsearviointi.id is null
          and a.archiveSnapshot = false
        """
    )
    fun findAllByOpintooikeusId(opintooikeusId: Long): List<Asiakirja>

    @Query("select a from Asiakirja a where a.opintooikeus.id = :opintooikeusId and a.archiveSnapshot = false " +
        "and ((:tyoskentelyJaksoId is null and a.tyoskentelyjakso is null) or a.tyoskentelyjakso.id = :tyoskentelyJaksoId)")
    fun findAllByOpintooikeusIdAndTyoskentelyjaksoId(
        opintooikeusId: Long,
        tyoskentelyJaksoId: Long?
    ): List<Asiakirja>

    fun findAllByTyoskentelyjaksoId(tyoskentelyJaksoId: Long?): List<Asiakirja>

    fun findOneByIdAndOpintooikeusId(id: Long, opintooikeusId: Long): Asiakirja?

    @Query(
        """
        select a from Asiakirja a join a.tyoskentelyjakso t join t.tyoskentelypaikka p join t.opintooikeus o
        where a.id = :id and p.tyyppi = :tyyppi
    """
    )
    fun findOneByIdAndTyoskentelyjaksoTyoskentelypaikkaTyyppi(
        id: Long,
        tyyppi: TyoskentelyjaksoTyyppi
    ): Asiakirja?

    @Query(
        """
        select a from Asiakirja a join a.tyoskentelyjakso t join t.tyoskentelypaikka p join t.opintooikeus o
        where a.id = :id and p.tyyppi = :tyyppi and o.yliopisto.id in :yliopistoIds
    """
    )
    fun findOneByIdAndTyoskentelyjaksoTyoskentelypaikkaTyyppiAndYliopistoIds(
        id: Long,
        tyyppi: TyoskentelyjaksoTyyppi,
        yliopistoIds: List<Long>
    ): Asiakirja?

    @Query(
        """
        select a from Asiakirja a join a.tyoskentelyjakso t join t.tyoskentelypaikka p join t.opintooikeus o
        where a.id = :id and o.yliopisto.id in :yliopistoIds
    """
    )
    fun findOneByIdAndYliopistoId(
        id: Long,
        yliopistoIds: List<Long>
    ): Asiakirja?

    @Query(
        """
        select a from Asiakirja a join a.tyoskentelyjakso t join t.opintooikeus o
        where a.id = :id and t.liitettyKoejaksoon = true and o.yliopisto.id in :yliopistoIds
    """
    )
    fun findOneByIdAndLiitettyKoejaksoon(
        id: Long,
        yliopistoIds: List<Long>
    ): Asiakirja?

    fun findOneByIdAndTyoskentelyjaksoLiitettyKoejaksoonTrue(id: Long): Asiakirja?

    @Query(
        """
        select a from Asiakirja a
        where a.id = :id and a.opintooikeus.id = :opintooikeusId and (a.arviointi.id = :arviointiId or a.itsearviointi.id = :arviointiId)
    """
    )
    fun findOneByIdAndOpintooikeusIdAndArviointiId(
        id: Long,
        opintooikeusId: Long,
        arviointiId: Long
    ): Asiakirja?

    @Query(
        """
        select a from Asiakirja a left join a.arviointi ar left join ar.arvioinninAntaja ara left join ara.user arau left join a.itsearviointi iar left join iar.arvioinninAntaja iara left join iara.user iarau
        where a.id = :id and ((ar.id = :arviointiId and arau.id = :userId) or (iar.id = :arviointiId and iarau.id = :userId))
    """
    )
    fun findOneByIdAndArviointiIdAndArviointiArvioinninAntajaUserId(
        id: Long,
        arviointiId: Long,
        userId: String
    ): Asiakirja?

    @Query(
        """
        update asiakirja a set nimi = :nimi
        where a.teoriakoulutus_id = :teoriakoulutusId returning asiakirja_data_id
    """,
        nativeQuery = true
    )
    @Modifying
    fun updateNimiByTeoriakoulutusId(nimi: String, teoriakoulutusId: Long): List<Long>

    @Query(
        """
        update asiakirja set nimi = :nimi
        where teoriakoulutus_id in(:teoriakoulutusIds) returning asiakirja_data_id
    """,
        nativeQuery = true
    )
    @Modifying
    fun updateNimiByTeoriakoulutusIds(nimi: String, teoriakoulutusIds: List<Long>): List<Long>

    @Query(
        """
        update asiakirja a set nimi = :nimi
        where a.tyoskentelyjakso_id = :tyoskentelyjaksoId returning asiakirja_data_id
    """,
        nativeQuery = true
    )
    @Modifying
    fun updateNimiByTyoskentelyjaksoId(nimi: String, tyoskentelyjaksoId: Long): List<Long>

    @Query(
        """
        update asiakirja a set nimi = :nimi
        where a.tyoskentelyjakso_id in(:tyoskentelyjaksoIds) returning asiakirja_data_id
    """,
        nativeQuery = true
    )
    @Modifying
    fun updateNimiByTyoskentelyjaksoIds(nimi: String, tyoskentelyjaksoId: List<Long>): List<Long>

}
