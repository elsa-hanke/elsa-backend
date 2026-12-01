package fi.elsapalvelu.elsa.service.impl.kayttaja

import fi.elsapalvelu.elsa.required

import fi.elsapalvelu.elsa.domain.*
import fi.elsapalvelu.elsa.domain.koejakso.*
import fi.elsapalvelu.elsa.domain.tyoskentely.*
import fi.elsapalvelu.elsa.domain.arviointi.*
import fi.elsapalvelu.elsa.domain.suoritteet.*
import fi.elsapalvelu.elsa.domain.koulutus.*
import fi.elsapalvelu.elsa.domain.seuranta.*
import fi.elsapalvelu.elsa.domain.valmistuminen.*
import fi.elsapalvelu.elsa.domain.kayttaja.*
import fi.elsapalvelu.elsa.domain.perustiedot.*
import fi.elsapalvelu.elsa.extensions.toNimiPredicate
import fi.elsapalvelu.elsa.repository.kayttaja.KayttajaRepository
import fi.elsapalvelu.elsa.security.ERIKOISTUVA_LAAKARI
import fi.elsapalvelu.elsa.security.YEK_KOULUTETTAVA
import fi.elsapalvelu.elsa.security.OPINTOHALLINNON_VIRKAILIJA
import fi.elsapalvelu.elsa.service.criteria.KayttajahallintaCriteria
import fi.elsapalvelu.elsa.service.dto.kayttaja.KayttajahallintaYliopistoErikoisalaDTO
import fi.elsapalvelu.elsa.service.dto.kayttajahallinta.KayttajahallintaErikoistujaJaKouluttajaListItemDTO
import fi.elsapalvelu.elsa.service.dto.kayttajahallinta.KayttajahallintaKayttajaListItemDTO
import fi.elsapalvelu.elsa.service.mapper.perustiedot.VastuuhenkilonTehtavatyyppiMapper
import jakarta.persistence.criteria.*
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.domain.Specification
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tech.jhipster.service.filter.LongFilter
import tech.jhipster.service.filter.StringFilter

@Service
@Transactional(readOnly = true)
class KayttajaQueryService(
    private val kayttajaRepository: KayttajaRepository,
    private val vastuuhenkilonTehtavatyyppiMapper: VastuuhenkilonTehtavatyyppiMapper,
) {

    @Transactional(readOnly = true)
    fun findByAuthorityAndCriteriaAndYliopistoId(
        criteria: KayttajahallintaCriteria?,
        authority: String,
        pageable: Pageable,
        yliopistoId: Long,
        langkey: String?
    ): Page<KayttajahallintaKayttajaListItemDTO> {
        val specification = hasYliopisto(authority, yliopistoId)
            .and(hasAuthority(authority))
            .and(hasName(criteria?.nimi, langkey))
            .and(hasErikoisala(criteria?.erikoisalaId))
        return kayttajaRepository.findAll(specification, pageable).map { mapKayttaja(it) }
    }

    @Transactional(readOnly = true)
    fun findByAuthorityAndCriteria(
        criteria: KayttajahallintaCriteria?,
        authority: String,
        pageable: Pageable,
        langkey: String?
    ): Page<KayttajahallintaKayttajaListItemDTO> {
        val specification = hasAuthority(authority)
            .and(hasName(criteria?.nimi, langkey))
            .and(hasErikoisala(criteria?.erikoisalaId))
        return kayttajaRepository.findAll(specification, pageable).map { mapKayttaja(it) }
    }

    @Transactional(readOnly = true)
    fun findByCriteriaAndAuthorities(
        criteria: KayttajahallintaCriteria?,
        pageable: Pageable,
        langkey: String?,
        authorities: List<String>,
        nullAuthority: Boolean?,
        erikoistujanYliopistoId: Long? = null,
        salliKouluttajaIlmanErikoistujatilia: Boolean = false
    ): Page<KayttajahallintaErikoistujaJaKouluttajaListItemDTO> {

        val specification = if (nullAuthority == true) {
            hasCertainOrNoAuthorities(authorities)
                .and(hasName(criteria?.nimi, langkey))
                .and(hasErikoisala(criteria?.erikoisalaId))
            } else {
                hasAuthorities(authorities)
                    .and(hasName(criteria?.nimi, langkey))
                    .and(hasErikoisala(criteria?.erikoisalaId))
            }

        val scopedSpecification = if (erikoistujanYliopistoId != null) {
            specification.and(erikoistujanYliopistorajaus(erikoistujanYliopistoId, salliKouluttajaIlmanErikoistujatilia))
        } else specification

        return kayttajaRepository.findAll(scopedSpecification, pageable).map { mapKayttajaErikoistujaKouluttaja(it) }
    }

    fun kuuluukoKayttajaYhdistamisenYliopistorajaukseen(
        kayttajaId: Long,
        yliopistoId: Long,
        salliKouluttajaIlmanErikoistujatilia: Boolean
    ): Boolean {
        val kayttajaIdRajaus = Specification<Kayttaja> { root, _, cb ->
            cb.equal(root.get(Kayttaja_.id), kayttajaId)
        }
        return kayttajaRepository.exists(
            kayttajaIdRajaus.and(erikoistujanYliopistorajaus(yliopistoId, salliKouluttajaIlmanErikoistujatilia))
        )
    }

    private fun erikoistujanYliopistorajaus(
        yliopistoId: Long,
        salliKouluttajaIlmanErikoistujatilia: Boolean
    ): Specification<Kayttaja> = Specification { root, query, cb ->
        val opintooikeusSubquery = query.required().subquery(Long::class.java)
        val opintooikeusRoot = opintooikeusSubquery.from(Opintooikeus::class.java)
        val erikoistuvaLaakariJoin = opintooikeusRoot.join(Opintooikeus_.erikoistuvaLaakari)
        opintooikeusSubquery.select(opintooikeusRoot.get(Opintooikeus_.id)).where(
            cb.equal(erikoistuvaLaakariJoin.get(ErikoistuvaLaakari_.kayttaja).get(Kayttaja_.id), root.get(Kayttaja_.id)),
            cb.equal(opintooikeusRoot.get(Opintooikeus_.yliopisto).get(Yliopisto_.id), yliopistoId)
        )
        val onOpintooikeus = cb.exists(opintooikeusSubquery)
        if (!salliKouluttajaIlmanErikoistujatilia) {
            onOpintooikeus
        } else {
            // Yliopistorajaus koskee myös kouluttajaa, jolla on erikoistujatili.
            val erikoistujaSubquery = query.subquery(Long::class.java)
            val erikoistuvaLaakariRoot = erikoistujaSubquery.from(ErikoistuvaLaakari::class.java)
            erikoistujaSubquery.select(erikoistuvaLaakariRoot.get(ErikoistuvaLaakari_.id)).where(
                cb.equal(erikoistuvaLaakariRoot.get(ErikoistuvaLaakari_.kayttaja).get(Kayttaja_.id), root.get(Kayttaja_.id))
            )
            val erikoistujanRoolitSubquery = query.subquery(Long::class.java)
            val account = erikoistujanRoolitSubquery.from(Kayttaja::class.java)
            val role = account.join(Kayttaja_.user).join(User_.authorities)
            erikoistujanRoolitSubquery.select(account.get(Kayttaja_.id)).where(
                cb.equal(account.get(Kayttaja_.id), root.get(Kayttaja_.id)),
                role.get(Authority_.name).`in`(listOf(ERIKOISTUVA_LAAKARI, YEK_KOULUTETTAVA))
            )
            cb.or(onOpintooikeus, cb.and(cb.not(cb.exists(erikoistujaSubquery)), cb.not(cb.exists(erikoistujanRoolitSubquery))))
        }
    }

    private fun hasYliopisto(authority: String, yliopistoId: Long): Specification<Kayttaja> {
        return (Specification<Kayttaja> { root, query, cb ->
            if (authority == OPINTOHALLINNON_VIRKAILIJA) {
                val rootJoin = root.join(Kayttaja_.yliopistot)
                cb.`in`(rootJoin.get(Yliopisto_.id)).value(yliopistoId)
            } else {
                val subquery = query.required().subquery(Long::class.java)
                val subRoot = subquery.from(KayttajaYliopistoErikoisala::class.java)
                val rootJoin = subRoot.join(KayttajaYliopistoErikoisala_.kayttaja)
                val yliopistoJoin = subRoot.join(KayttajaYliopistoErikoisala_.yliopisto)
                subquery.select(subRoot.get(KayttajaYliopistoErikoisala_.id))
                subquery.where(
                    cb.equal(yliopistoJoin.get(Yliopisto_.id), yliopistoId),
                    cb.equal(root.get(Kayttaja_.id), rootJoin.get(Kayttaja_.id))
                )
                cb.exists(subquery)
            }
        })
    }

    private fun hasAuthority(authority: String): Specification<Kayttaja> {
        return (Specification<Kayttaja> { root, _, cb ->
            val authorityJoin: Join<User, Authority> = root.join(Kayttaja_.user).join(User_.authorities)
            cb.`in`(authorityJoin.get(Authority_.name)).value(authority)
        })
    }

    private fun hasAuthorities(authorities: List<String>): Specification<Kayttaja> {
        return (Specification<Kayttaja> { root, query, _ ->
            query.required().distinct(true)
            val authorityJoin: Join<User, Authority> = root.join(Kayttaja_.user).join(User_.authorities)
            authorityJoin.get(Authority_.name).`in`(authorities)
        })
    }

    private fun hasCertainOrNoAuthorities(authorities: List<String>): Specification<Kayttaja> {
        return (Specification<Kayttaja> { root, query, cb ->
            query.required().distinct(true)
            val authorityJoin: Join<User, Authority> = root.join(Kayttaja_.user).join(User_.authorities, JoinType.LEFT)
            val predicate1 = authorityJoin.get(Authority_.name).`in`(authorities)
            val predicate2 = cb.isNull(authorityJoin.get(Authority_.name))
            cb.or(predicate1, predicate2)
        })
    }

    private fun hasName(nimiFilter: StringFilter?, langkey: String?): Specification<Kayttaja> {
        return (Specification<Kayttaja> { root, _, cb ->
            val user: Join<Kayttaja, User> = root.join(Kayttaja_.user)
            nimiFilter.toNimiPredicate(user, cb, langkey)
        })
    }

    private fun hasErikoisala(erikoisalaId: LongFilter?): Specification<Kayttaja> {
        return (Specification<Kayttaja> { root, query, cb ->
            erikoisalaId?.let {
                val subquery = query.required().subquery(Long::class.java)
                val subRoot = subquery.from(KayttajaYliopistoErikoisala::class.java)
                val rootJoin = subRoot.join(KayttajaYliopistoErikoisala_.kayttaja)
                val erikoisalaJoin = subRoot.join(KayttajaYliopistoErikoisala_.erikoisala)
                subquery.select(subRoot.get(KayttajaYliopistoErikoisala_.id))
                subquery.where(
                    cb.equal(erikoisalaJoin.get(Erikoisala_.id), erikoisalaId.equals),
                    cb.equal(root.get(Kayttaja_.id), rootJoin.get(Kayttaja_.id))
                )
                cb.exists(subquery)
            }
        })
    }

    private fun mapKayttaja(kayttaja: Kayttaja) =
        KayttajahallintaKayttajaListItemDTO(
            kayttajaId = kayttaja.id,
            etunimi = kayttaja.user?.firstName,
            sukunimi = kayttaja.user?.lastName,
            yliopistotAndErikoisalat = kayttaja.yliopistotAndErikoisalat.takeIf { it.isNotEmpty() }?.map { ye ->
                KayttajahallintaYliopistoErikoisalaDTO(
                    yliopisto = ye.yliopisto?.nimi,
                    erikoisala = ye.erikoisala?.nimi,
                    vastuuhenkilonTehtavat = ye.vastuuhenkilonTehtavat.map {
                        vastuuhenkilonTehtavatyyppiMapper.toDto(
                            it
                        )
                    }.toSet()
                )
            } ?: kayttaja.yliopistot.map { y ->
                KayttajahallintaYliopistoErikoisalaDTO(
                    yliopisto = y.nimi
                )
            },
            kayttajatilinTila = kayttaja.tila
        )

    private fun mapKayttajaErikoistujaKouluttaja(kayttaja: Kayttaja) =
        KayttajahallintaErikoistujaJaKouluttajaListItemDTO(
            kayttajaId = kayttaja.id,
            etunimi = kayttaja.user?.firstName,
            sukunimi = kayttaja.user?.lastName,
            yliopistotAndErikoisalat = kayttaja.yliopistotAndErikoisalat.takeIf { it.isNotEmpty() }?.map { ye ->
                KayttajahallintaYliopistoErikoisalaDTO(
                    yliopisto = ye.yliopisto?.nimi,
                    erikoisala = ye.erikoisala?.nimi,
                    vastuuhenkilonTehtavat = ye.vastuuhenkilonTehtavat.map {
                        vastuuhenkilonTehtavatyyppiMapper.toDto(
                            it
                        )
                    }.toSet()
                )
            } ?: kayttaja.yliopistot.map { y ->
                KayttajahallintaYliopistoErikoisalaDTO(
                    yliopisto = y.nimi
                )
            },
            authorities = kayttaja.user?.authorities?.takeIf { it.isNotEmpty() }?.map { a -> a.name.required() }?.toList(),
            kayttajatilinTila = kayttaja.tila,
            sahkoposti = kayttaja.user?.email.toString(),
        )
}
