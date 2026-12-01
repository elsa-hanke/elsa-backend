package fi.elsapalvelu.elsa.service.impl.kayttaja

import fi.elsapalvelu.elsa.required

import fi.elsapalvelu.elsa.audit.AuditLoggingWrapper
import fi.elsapalvelu.elsa.domain.kayttaja.Authority
import fi.elsapalvelu.elsa.domain.kayttaja.Kayttaja
import fi.elsapalvelu.elsa.domain.kayttaja.KayttajaYliopistoErikoisala
import fi.elsapalvelu.elsa.domain.kayttaja.User
import fi.elsapalvelu.elsa.extensions.runAfterCommit
import fi.elsapalvelu.elsa.repository.*
import fi.elsapalvelu.elsa.repository.koejakso.*
import fi.elsapalvelu.elsa.repository.tyoskentely.*
import fi.elsapalvelu.elsa.repository.arviointi.*
import fi.elsapalvelu.elsa.repository.suoritteet.*
import fi.elsapalvelu.elsa.repository.koulutus.*
import fi.elsapalvelu.elsa.repository.seuranta.*
import fi.elsapalvelu.elsa.repository.valmistuminen.*
import fi.elsapalvelu.elsa.repository.kayttaja.*
import fi.elsapalvelu.elsa.repository.perustiedot.*
import fi.elsapalvelu.elsa.security.ERIKOISTUVA_LAAKARI
import fi.elsapalvelu.elsa.security.HENKILOKUNNAN_ROOLIT
import fi.elsapalvelu.elsa.security.KOULUTTAJA
import fi.elsapalvelu.elsa.security.OPINTOHALLINNON_VIRKAILIJA
import fi.elsapalvelu.elsa.security.TEKNINEN_PAAKAYTTAJA
import fi.elsapalvelu.elsa.security.YEK_KOULUTETTAVA
import fi.elsapalvelu.elsa.service.kayttaja.KayttajienYhdistaminenService
import fi.elsapalvelu.elsa.service.dto.kayttaja.UserDTO
import fi.elsapalvelu.elsa.service.dto.kayttajahallinta.KayttajienYhdistaminenDTO
import fi.elsapalvelu.elsa.service.dto.kayttajahallinta.KayttajienYhdistaminenResult
import fi.elsapalvelu.elsa.web.rest.errors.BadRequestAlertException
import jakarta.persistence.EntityManager
import org.slf4j.LoggerFactory
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class KayttajienYhdistaminenServiceImpl(
    private val kayttajaRepository: KayttajaRepository,
    private val userRepository: UserRepository,
    private val kouluttajavaltuutusRepository: KouluttajavaltuutusRepository,
    private val kayttajaYliopistoErikoisalaRepository: KayttajaYliopistoErikoisalaRepository,
    private val verificationTokenRepository: VerificationTokenRepository,
    private val koejaksonAloituskeskusteluRepository: KoejaksonAloituskeskusteluRepository,
    private val koejaksonValiarviointiRepository: KoejaksonValiarviointiRepository,
    private val koejaksonLoppukeskusteluRepository: KoejaksonLoppukeskusteluRepository,
    private val koejaksonKehittamistoimenpiteetRepository: KoejaksonKehittamistoimenpiteetRepository,
    private val koejaksonKoulutussopimusRepository: KoejaksonKoulutussopimusRepository,
    private val suoritusarviointiRepository: SuoritusarviointiRepository,
    private val suoritusarvioinninKommenttiRepository: SuoritusarvioinninKommenttiRepository,
    private val arviointityokaluRepository: ArviointityokaluRepository,
    private val seurantajaksoRepository: SeurantajaksoRepository,
    private val kayttajaQueryService: KayttajaQueryService,
    private val entityManager: EntityManager
) : KayttajienYhdistaminenService {

    private val log = LoggerFactory.getLogger(javaClass)

    @Transactional(rollbackFor = [Exception::class])
    override fun yhdistaKayttajatilit(
        kayttajienYhdistaminenDto: KayttajienYhdistaminenDTO,
        yhdistaja: UserDTO
    ): List<KayttajienYhdistaminenResult> {
        val yhdistajaId = yhdistaja.id.required()
        val yhdistajanRooli = tarkistaYhdistajanRooli(yhdistajaId, yhdistaja.authorities.orEmpty())
        val ensimmainenId = kayttajienYhdistaminenDto.ensimmainenKayttajaId.required()
        val toinenId = kayttajienYhdistaminenDto.toinenKayttajaId.required()
        val ensimmainenKayttaja = kayttajaRepository.findById(ensimmainenId)
            .orElseThrow { yhdistaminenEstetty() }
        val toinenKayttaja = kayttajaRepository.findById(toinenId)
            .orElseThrow { yhdistaminenEstetty() }

        if (yhdistajanRooli == OPINTOHALLINNON_VIRKAILIJA) {
            tarkistaVirkailijanKohteet(yhdistajaId, ensimmainenId, toinenKayttaja)
        }

        val sailytettavaTili = ensimmainenKayttaja.user.required()
        val poistettavaTili = toinenKayttaja.user.required()
        tarkistaKohteidenRoolit(sailytettavaTili, poistettavaTili)
        val sahkoposti = kayttajienYhdistaminenDto.yhteinenSahkoposti
        tarkistaSahkopostinYksilollisyys(sahkoposti, sailytettavaTili.id.required(), poistettavaTili.id.required())

        val tilanne: ArrayList<KayttajienYhdistaminenResult> = arrayListOf()
        kasitteleKouluttajavaltuutukset(tilanne, ensimmainenKayttaja, toinenKayttaja)
        kasitteleKayttajaYliopistoErikoisalat(tilanne, ensimmainenKayttaja, toinenKayttaja)
        kasitteleKoejaksonAloituskeskustelut(tilanne, ensimmainenKayttaja, toinenKayttaja)
        kasitteleKoejaksonValiarvioinnit(tilanne, ensimmainenKayttaja, toinenKayttaja)
        kasitteleKoejaksonLoppukeskustelut(tilanne, ensimmainenKayttaja, toinenKayttaja)
        kasitteleKoejaksonKehittamistoimenpiteet(tilanne, ensimmainenKayttaja, toinenKayttaja)
        kasitteleSeurantajaksot(tilanne, ensimmainenKayttaja, toinenKayttaja)
        kasitteleKoulutussopimukset(tilanne, ensimmainenKayttaja, toinenKayttaja)
        kasitteleSuoritusarvioinnit(tilanne, ensimmainenKayttaja, toinenKayttaja)
        kasitteleArvioinninKommentit(tilanne, ensimmainenKayttaja, toinenKayttaja)
        kasitteleArviointityokalut(tilanne, ensimmainenKayttaja, toinenKayttaja)
        poistaVerificationToken(tilanne, toinenKayttaja)
        poistaToinenKayttaja(tilanne, toinenKayttaja)
        lisaaKayttajalleRooli(tilanne, sailytettavaTili, Authority(KOULUTTAJA))
        sailytettavaTili.email = sahkoposti
        userRepository.save(sailytettavaTili)
        tilanne.add(KayttajienYhdistaminenResult("YhteinenSahkoposti", true))

        runAfterCommit {
            AuditLoggingWrapper.info(
                "Käyttäjätilit yhdistetty: yhdistäjä $yhdistajaId, säilytetty $ensimmainenId, poistettu $toinenId"
            )
        }
        return tilanne
    }

    private fun tarkistaYhdistajanRooli(yhdistajaId: String, istunnonRoolit: Set<String>): String {
        val user = userRepository.findByIdWithAuthorities(yhdistajaId).orElseThrow { yhdistaminenEstetty() }
        val rooli = user.activeAuthority?.name
        if (rooli !in yhdistajanRoolit || rooli !in istunnonRoolit || user.activeAuthority !in user.authorities) {
            throw yhdistaminenEstetty()
        }
        return rooli.required()
    }

    private fun tarkistaVirkailijanKohteet(yhdistajaId: String, ensimmainenId: Long, toinenKayttaja: Kayttaja) {
        val yliopistoId = kayttajaRepository.findOneByUserId(yhdistajaId).orElseThrow { yhdistaminenEstetty() }
            .yliopistot.firstOrNull()?.id ?: throw yhdistaminenEstetty()
        val kouluttajanYliopistot = toinenKayttaja.yliopistot.map { it.id } +
            toinenKayttaja.yliopistotAndErikoisalat.map { it.yliopisto?.id }
        if (!kayttajaQueryService.kuuluukoKayttajaYhdistamisenYliopistorajaukseen(
                ensimmainenId, yliopistoId, salliKouluttajaIlmanErikoistujatilia = false
            ) ||
            !kayttajaQueryService.kuuluukoKayttajaYhdistamisenYliopistorajaukseen(
                toinenKayttaja.id.required(), yliopistoId, salliKouluttajaIlmanErikoistujatilia = true
            ) ||
            (kouluttajanYliopistot.isNotEmpty() && yliopistoId !in kouluttajanYliopistot)
        ) {
            throw yhdistaminenEstetty()
        }
    }

    private fun tarkistaKohteidenRoolit(ensimmainen: User, toinen: User) {
        val ensimmainenRooli = ensimmainen.activeAuthority?.name
        if (ensimmainenRooli !in erikoistujanRoolit || toinen.activeAuthority?.name != KOULUTTAJA ||
            (ensimmainen.authorities + toinen.authorities).any { it.name in suojatutRoolit }
        ) {
            throw BadRequestAlertException(
                "Valituilla käyttäjillä on roolit joiden yhdistystä ei tällä hetkellä tueta",
                "user", "invalidauthorities"
            )
        }
    }

    private fun tarkistaSahkopostinYksilollisyys(sahkoposti: String, ensimmainenId: String, toinenId: String) {
        if (userRepository.existsByEmailIgnoreCaseAndIdNotIn(sahkoposti, listOf(ensimmainenId, toinenId))) {
            throw BadRequestAlertException(
                "Samalla sähköpostilla löytyy jo toinen käyttäjä.",
                "user", "dataillegal.samalla-sahkopostilla-loytyy-jo-toinen-kayttaja"
            )
        }
    }

    private fun yhdistaminenEstetty() = AccessDeniedException("Käyttäjätilejä ei voi yhdistää näillä käyttöoikeuksilla")

    private companion object {
        val yhdistajanRoolit = setOf(TEKNINEN_PAAKAYTTAJA, OPINTOHALLINNON_VIRKAILIJA)
        val erikoistujanRoolit = setOf(ERIKOISTUVA_LAAKARI, YEK_KOULUTETTAVA)
        val suojatutRoolit = HENKILOKUNNAN_ROOLIT - KOULUTTAJA
    }

    // perustuu oletukseen että ensimmäinen on erikoistuja (jää) ja toinen kouluttaja (poistetaan)
    private fun kasitteleKouluttajavaltuutukset(
        tilanne: ArrayList<KayttajienYhdistaminenResult>, ensimmainenKayttaja: Kayttaja, toinenKayttaja: Kayttaja
    ) {
        try {
            val valtuutukset = kouluttajavaltuutusRepository.findByValtuutettuId(toinenKayttaja.id.required())
            valtuutukset.forEach {
                val olemassaOlevaValtuutus = kouluttajavaltuutusRepository
                    .findByValtuuttajaOpintooikeusIdAndValtuutettuUserId(it.valtuuttajaOpintooikeus.required().id.required(),
                        ensimmainenKayttaja.user.required().id.required()
                    )
                if (olemassaOlevaValtuutus.isEmpty) {
                    it.valtuutettu = ensimmainenKayttaja
                    kouluttajavaltuutusRepository.save(it)
                    log.info(
                        "Siirretty kouluttajavaltuutus id {} käyttäjän nimiin id:llä {}",
                        it.id,
                        ensimmainenKayttaja.id
                    )
                } else {
                    kouluttajavaltuutusRepository.delete(it)
                    log.info(
                        "Kouluttajavaltuutus id {} käyttäjälle id:llä {} oli jo olemassa, joten poistettiin siirrettävä rivi.",
                        it.id,
                        ensimmainenKayttaja.id
                    )
                }
            }
            tilanne.add(KayttajienYhdistaminenResult("Kouluttajavaltuutukset", true))
        } catch (e: Exception) {
            log.error("Kouluttajavaltuutus käsittelyssä virhe", e)
            throw e
        }
    }

    private fun kasitteleKayttajaYliopistoErikoisalat(
        tilanne: ArrayList<KayttajienYhdistaminenResult>, ensimmainenKayttaja: Kayttaja, toinenKayttaja: Kayttaja
    ) {
        try {
            toinenKayttaja.yliopistotAndErikoisalat.forEach {
                val exists = kayttajaYliopistoErikoisalaRepository.findAllByYliopistoIdAndErikoisalaIdAndKayttajaId(
                    it.yliopisto.required().id.required(), it.erikoisala.required().id.required(), ensimmainenKayttaja.id.required()
                )
                if (exists.isEmpty()) {
                    kayttajaYliopistoErikoisalaRepository.save(
                        KayttajaYliopistoErikoisala(
                            kayttaja = ensimmainenKayttaja,
                            erikoisala = it.erikoisala,
                            yliopisto = it.yliopisto
                        )
                    )
                }
                kayttajaYliopistoErikoisalaRepository.delete(it)
                log.info(
                    "Poistettu KayttajaYliopistoErikoisalat id {} ja luotu uusi vastaava käyttäjälle id:llä {}",
                    it.id,
                    ensimmainenKayttaja.id
                )
            }
            tilanne.add(KayttajienYhdistaminenResult("KayttajaYliopistoErikoisalat", true))
        } catch (e: Exception) {
            log.error("KayttajaYliopistoErikoisalat käsittelyssä virhe", e)
            throw e
        }
    }

    private fun kasitteleKoejaksonAloituskeskustelut(
        tilanne: ArrayList<KayttajienYhdistaminenResult>,
        ensimmainenKayttaja: Kayttaja,
        toinenKayttaja: Kayttaja
    ) {
        try {
            val aloituskeskustelut = koejaksonAloituskeskusteluRepository
                .findAllByLahikouluttajaIdOrLahiesimiesId(toinenKayttaja.id.required(), toinenKayttaja.id.required())
            aloituskeskustelut.forEach {
                if (it.lahikouluttaja?.id == toinenKayttaja.id) {
                    it.lahikouluttaja = ensimmainenKayttaja
                    log.info(
                        "KoejaksonAloituskeskustelut id {} lahikouluttaja id vaihdettu käyttäjään id:llä {}",
                        it.id,
                        ensimmainenKayttaja.id
                    )
                }
                if (it.lahiesimies?.id == toinenKayttaja.id) {
                    it.lahiesimies = ensimmainenKayttaja
                    log.info(
                        "KoejaksonAloituskeskustelut id {} lahiesimies id vaihdettu käyttäjään id:llä {}",
                        it.id,
                        ensimmainenKayttaja.id
                    )
                }
                koejaksonAloituskeskusteluRepository.save(it)
            }
            tilanne.add(KayttajienYhdistaminenResult("KoejaksonAloituskeskustelut", true))
        } catch (e: Exception) {
            log.error("KoejaksonAloituskeskustelut käsittelyssä virhe", e)
            throw e
        }
    }

    private fun kasitteleKoejaksonValiarvioinnit(
        tilanne: ArrayList<KayttajienYhdistaminenResult>,
        ensimmainenKayttaja: Kayttaja,
        toinenKayttaja: Kayttaja
    ) {
        try {
            val valiarvioinnit = koejaksonValiarviointiRepository
                .findAllByLahikouluttajaIdOrLahiesimiesId(toinenKayttaja.id.required(), toinenKayttaja.id.required())
            valiarvioinnit.forEach {
                if (it.lahikouluttaja?.id == toinenKayttaja.id) {
                    it.lahikouluttaja = ensimmainenKayttaja
                    log.info(
                        "KoejaksonValiarviointi id {} lahikouluttaja id vaihdettu käyttäjään id:llä {}",
                        it.id,
                        ensimmainenKayttaja.id
                    )
                }
                if (it.lahiesimies?.id == toinenKayttaja.id) {
                    it.lahiesimies = ensimmainenKayttaja
                    log.info(
                        "KoejaksonValiarviointi id {} lahiesimies id vaihdettu käyttäjään id:llä {}",
                        it.id,
                        ensimmainenKayttaja.id
                    )
                }
                koejaksonValiarviointiRepository.save(it)
            }
            tilanne.add(KayttajienYhdistaminenResult("KoejaksonValiarviointi", true))
        } catch (e: Exception) {
            log.error("KoejaksonValiarviointi käsittelyssä virhe", e)
            throw e
        }
    }

    private fun kasitteleKoejaksonLoppukeskustelut(
        tilanne: ArrayList<KayttajienYhdistaminenResult>,
        ensimmainenKayttaja: Kayttaja,
        toinenKayttaja: Kayttaja
    ) {
        try {
            val loppukeskustelut = koejaksonLoppukeskusteluRepository
                .findAllByLahikouluttajaIdOrLahiesimiesId(toinenKayttaja.id.required(), toinenKayttaja.id.required())
            loppukeskustelut.forEach {
                if (it.lahikouluttaja?.id == toinenKayttaja.id) {
                    it.lahikouluttaja = ensimmainenKayttaja
                    log.info(
                        "KoejaksonLoppukeskustelu id {} lahikouluttaja id vaihdettu käyttäjään id:llä {}",
                        it.id,
                        ensimmainenKayttaja.id
                    )
                }
                if (it.lahiesimies?.id == toinenKayttaja.id) {
                    it.lahiesimies = ensimmainenKayttaja
                    log.info(
                        "KoejaksonLoppukeskustelu id {} lahiesimies id vaihdettu käyttäjään id:llä {}",
                        it.id,
                        ensimmainenKayttaja.id
                    )
                }
                koejaksonLoppukeskusteluRepository.save(it)
            }
            tilanne.add(KayttajienYhdistaminenResult("KoejaksonLoppukeskustelu", true))
        } catch (e: Exception) {
            log.error("KoejaksonLoppukeskustelu käsittelyssä virhe", e)
            throw e
        }
    }

    private fun kasitteleKoejaksonKehittamistoimenpiteet(
        tilanne: ArrayList<KayttajienYhdistaminenResult>,
        ensimmainenKayttaja: Kayttaja,
        toinenKayttaja: Kayttaja
    ) {
        try {
            val kehittamistoimenpiteet = koejaksonKehittamistoimenpiteetRepository
                .findAllByLahikouluttajaIdOrLahiesimiesId(toinenKayttaja.id.required(), toinenKayttaja.id.required())
            kehittamistoimenpiteet.forEach {
                if (it.lahikouluttaja?.id == toinenKayttaja.id) {
                    it.lahikouluttaja = ensimmainenKayttaja
                    log.info(
                        "KoejaksonKehittamistoimenpiteet id {} lahikouluttaja id vaihdettu käyttäjään id:llä {}",
                        it.id,
                        ensimmainenKayttaja.id
                    )
                }
                if (it.lahiesimies?.id == toinenKayttaja.id) {
                    it.lahiesimies = ensimmainenKayttaja
                    log.info(
                        "KoejaksonKehittamistoimenpiteet id {} lahiesimies id vaihdettu käyttäjään id:llä {}",
                        it.id,
                        ensimmainenKayttaja.id
                    )
                }
                koejaksonKehittamistoimenpiteetRepository.save(it)
            }
            tilanne.add(KayttajienYhdistaminenResult("KoejaksonKehittamistoimenpiteet", true))
        } catch (e: Exception) {
            log.error("KoejaksonKehittamistoimenpiteet käsittelyssä virhe", e)
            throw e
        }
    }

    private fun kasitteleKoulutussopimukset(
        tilanne: ArrayList<KayttajienYhdistaminenResult>,
        ensimmainenKayttaja: Kayttaja,
        toinenKayttaja: Kayttaja
    ) {
        try {
            val koulutussopimukset = koejaksonKoulutussopimusRepository
                .findDistinctByKouluttajatKouluttajaId(toinenKayttaja.id.required())
            koulutussopimukset.forEach {
                it.kouluttajat.required().forEach { k ->
                    if (k.kouluttaja?.id == toinenKayttaja.id) {
                        k.kouluttaja = ensimmainenKayttaja
                        log.info(
                            "Koulutussopimuket id {} kouluttajat rivi id {} kouluttaja id tieto vaihdettu käyttäjään id:llä {}",
                            it.id,
                            k.id,
                            ensimmainenKayttaja.id
                        )
                    }
                }
                koejaksonKoulutussopimusRepository.save(it)
            }
            tilanne.add(KayttajienYhdistaminenResult("Koulutussopimuket", true))
        } catch (e: Exception) {
            log.error("Koulutussopimuket käsittelyssä virhe", e)
            throw e
        }
    }

    private fun kasitteleSuoritusarvioinnit(
        tilanne: ArrayList<KayttajienYhdistaminenResult>, ensimmainenKayttaja: Kayttaja, toinenKayttaja: Kayttaja
    ) {
        try {
            val suoritusarvioinnit =
                suoritusarviointiRepository.findAllByArvioinninAntajaUserId(toinenKayttaja.user.required().id.required())
            suoritusarvioinnit.forEach {
                if (it.arvioinninAntaja.required().id.required().equals(toinenKayttaja.id)) {
                    it.arvioinninAntaja = ensimmainenKayttaja
                    log.info(
                        "SuoritusArvioinnnit id {} arvioinninAntaja id tieto vaihdettu käyttäjään id:llä {}",
                        it.id,
                        ensimmainenKayttaja.id
                    )
                }
                suoritusarviointiRepository.save(it)
            }
            tilanne.add(KayttajienYhdistaminenResult("SuoritusArvioinnnit", true))
        } catch (e: Exception) {
            log.error("SuoritusArvioinnnit käsittelyssä virhe", e)
            throw e
        }
    }

    private fun kasitteleArvioinninKommentit(
        tilanne: ArrayList<KayttajienYhdistaminenResult>, ensimmainenKayttaja: Kayttaja, toinenKayttaja: Kayttaja
    ) {
        try {
            suoritusarvioinninKommenttiRepository.findAllByKommentoijaId(toinenKayttaja.id.required()).forEach {
                it.kommentoija = ensimmainenKayttaja
                suoritusarvioinninKommenttiRepository.save(it)
                log.info(
                    "SuoritusarvioinninKommentti id {} kommentoija id vaihdettu käyttäjään id:llä {}",
                    it.id,
                    ensimmainenKayttaja.id
                )
            }
            tilanne.add(KayttajienYhdistaminenResult("SuoritusarvioinninKommentit", true))
        } catch (e: Exception) {
            log.error("SuoritusarvioinninKommentit käsittelyssä virhe", e)
            throw e
        }
    }

    private fun kasitteleArviointityokalut(
        tilanne: ArrayList<KayttajienYhdistaminenResult>, ensimmainenKayttaja: Kayttaja, toinenKayttaja: Kayttaja
    ) {
        try {
            arviointityokaluRepository.findAllByKayttajaId(toinenKayttaja.id.required()).forEach {
                it.kayttaja = ensimmainenKayttaja
                arviointityokaluRepository.save(it)
                log.info(
                    "Arviointityokalu id {} kayttaja id vaihdettu käyttäjään id:llä {}",
                    it.id,
                    ensimmainenKayttaja.id
                )
            }
            tilanne.add(KayttajienYhdistaminenResult("Arviointityokalut", true))
        } catch (e: Exception) {
            log.error("Arviointityokalut käsittelyssä virhe", e)
            throw e
        }
    }

    private fun poistaVerificationToken(tilanne: ArrayList<KayttajienYhdistaminenResult>, toinenKayttaja: Kayttaja) {
        try {
            val token = verificationTokenRepository.findOneByUserId(toinenKayttaja.user.required().id.required())
            if (token != null) {
                verificationTokenRepository.delete(token)
                tilanne.add(KayttajienYhdistaminenResult("VerificationToken", true))
                log.info(
                    "VerificationToken id {} poistettu käyttäjälle id:llä {}",
                    token.id,
                    toinenKayttaja.id
                )
            } else {
                log.warn(
                    "VerificationToken ei löytynyt käyttäjälle id:llä {}",
                    toinenKayttaja.id
                )
            }
        } catch (e: Exception) {
            log.error("VerificationToken poistossa virhe", e)
            throw e
        }
    }

    private fun poistaToinenKayttaja(tilanne: ArrayList<KayttajienYhdistaminenResult>, toinenKayttaja: Kayttaja) {
        try {
            kayttajaRepository.delete(toinenKayttaja)
            toinenKayttaja.user?.let { userRepository.delete(it) }
            entityManager.flush()

            log.info(
                "poistaToinenKayttaja poistettu käyttäjä id:llä {}",
                toinenKayttaja.id
            )
            tilanne.add(KayttajienYhdistaminenResult("poistaToinenKayttaja", true))
        } catch (e: Exception) {
            log.error("poistaToinenKayttaja poistossa virhe", e)
            throw e
        }
    }

    private fun lisaaKayttajalleRooli(
        tilanne: ArrayList<KayttajienYhdistaminenResult>,
        user: User,
        authority: Authority
    ) {
        if (!user.authorities.contains(authority)) {
            user.authorities.add(authority)
            userRepository.save(user)
            log.info(
                "lisaaKayttajalleRooli lisätty rooli {} käyttäjälle jhi_user id:llä {}",
                authority.name,
                user.id
            )
            tilanne.add(KayttajienYhdistaminenResult("lisaaKayttajalleRooli", true))
        }
    }

    private fun kasitteleSeurantajaksot(
        tilanne: ArrayList<KayttajienYhdistaminenResult>,
        ensimmainenKayttaja: Kayttaja,
        toinenKayttaja: Kayttaja
    ) {
        try {
            val seurantajaksot = seurantajaksoRepository
                .findAllByKouluttajaUserId(toinenKayttaja.user.required().id.required())
            seurantajaksot.forEach {
                    if (it.kouluttaja.required().id.required().equals(toinenKayttaja.id)) {
                        it.kouluttaja = ensimmainenKayttaja
                        log.info(
                            "Seurantajakso id {} kouluttaja id tieto vaihdettu käyttäjään id:llä {}",
                            it.id,
                            ensimmainenKayttaja.id
                        )
                    }
                    seurantajaksoRepository.save(it)
                }
                tilanne.add(KayttajienYhdistaminenResult("Seurantajaksot", true))
            } catch (e: Exception) {
                log.error("Seurantajaksot käsittelyssä virhe", e)
                throw e
            }
        }

}
