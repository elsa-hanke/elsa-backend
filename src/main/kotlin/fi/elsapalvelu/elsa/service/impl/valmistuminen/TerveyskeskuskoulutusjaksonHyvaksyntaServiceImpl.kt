package fi.elsapalvelu.elsa.service.impl.valmistuminen

import fi.elsapalvelu.elsa.required

import java.time.Clock
import java.time.LocalDate
import fi.elsapalvelu.elsa.domain.kayttaja.Opintooikeus
import fi.elsapalvelu.elsa.config.ApplicationProperties
import fi.elsapalvelu.elsa.config.YEK_ERIKOISALA_ID
import fi.elsapalvelu.elsa.extensions.isYek
import fi.elsapalvelu.elsa.domain.kayttaja.Kayttaja
import fi.elsapalvelu.elsa.domain.valmistuminen.TerveyskeskuskoulutusjaksonHyvaksynta
import fi.elsapalvelu.elsa.domain.tyoskentely.Tyoskentelyjakso
import fi.elsapalvelu.elsa.domain.koulutus.KaytannonKoulutusTyyppi
import fi.elsapalvelu.elsa.domain.tyoskentely.TyoskentelyjaksoTyyppi
import fi.elsapalvelu.elsa.domain.perustiedot.VastuuhenkilonTehtavatyyppiEnum
import fi.elsapalvelu.elsa.repository.kayttaja.KayttajaRepository
import fi.elsapalvelu.elsa.repository.kayttaja.OpintooikeusRepository
import fi.elsapalvelu.elsa.repository.valmistuminen.TerveyskeskuskoulutusjaksonHyvaksyntaRepository
import fi.elsapalvelu.elsa.repository.tyoskentely.TyoskentelyjaksoRepository
import fi.elsapalvelu.elsa.security.VASTUUHENKILO
import fi.elsapalvelu.elsa.service.*
import fi.elsapalvelu.elsa.service.koejakso.*
import fi.elsapalvelu.elsa.service.tyoskentely.*
import fi.elsapalvelu.elsa.service.arviointi.*
import fi.elsapalvelu.elsa.service.suoritteet.*
import fi.elsapalvelu.elsa.service.koulutus.*
import fi.elsapalvelu.elsa.service.seuranta.*
import fi.elsapalvelu.elsa.service.valmistuminen.*
import fi.elsapalvelu.elsa.service.kayttaja.*
import fi.elsapalvelu.elsa.service.perustiedot.*
import fi.elsapalvelu.elsa.service.constants.VASTUUHENKILO_NOT_FOUND_ERROR
import fi.elsapalvelu.elsa.service.criteria.NimiErikoisalaAndAvoinCriteria
import fi.elsapalvelu.elsa.service.dto.tyoskentely.KeskeytysaikaDTO
import fi.elsapalvelu.elsa.service.dto.tyoskentely.TyoskentelyjaksoDTO
import fi.elsapalvelu.elsa.service.dto.valmistuminen.TerveyskeskuskoulutusjaksoSimpleDTO
import fi.elsapalvelu.elsa.service.dto.valmistuminen.TerveyskeskuskoulutusjaksonHyvaksyntaDTO
import fi.elsapalvelu.elsa.service.dto.enumeration.TerveyskeskuskoulutusjaksoTila
import fi.elsapalvelu.elsa.service.mapper.kayttaja.KayttajaMapper
import fi.elsapalvelu.elsa.service.mapper.valmistuminen.TerveyskeskuskoulutusjaksonHyvaksyntaMapper
import fi.elsapalvelu.elsa.service.mapper.tyoskentely.TyoskentelyjaksoWithKeskeytysajatMapper
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import jakarta.persistence.EntityNotFoundException
import jakarta.validation.ValidationException
import org.springframework.web.multipart.MultipartFile
import kotlin.jvm.optionals.getOrNull

private const val TERVEYSKESKUS_HYVAKSYNTA_MINIMIPITUUS = 272.25 // 9kk

@Service
@Transactional
class TerveyskeskuskoulutusjaksonHyvaksyntaServiceImpl(
    private val terveyskeskuskoulutusjaksonHyvaksyntaRepository: TerveyskeskuskoulutusjaksonHyvaksyntaRepository,
    private val opintooikeusRepository: OpintooikeusRepository,
    private val kayttajaRepository: KayttajaRepository,
    private val tyoskentelyjaksoRepository: TyoskentelyjaksoRepository,
    private val terveyskeskuskoulutusjaksonHyvaksyntaMapper: TerveyskeskuskoulutusjaksonHyvaksyntaMapper,
    private val kayttajaMapper: KayttajaMapper,
    private val tyoskentelyjaksoMapper: TyoskentelyjaksoWithKeskeytysajatMapper,
    private val tyoskentelyjaksonPituusCounterService: TyoskentelyjaksonPituusCounterService,
    private val terveyskeskuskoulutusjaksonHyvaksyntaQueryService: TerveyskeskuskoulutusjaksonHyvaksyntaQueryService,
    private val mailService: MailService,
    private val tyoskentelyjaksoService: TyoskentelyjaksoService,
    private val applicationProperties: ApplicationProperties,
    private val erikoistuvaLaakariService: ErikoistuvaLaakariService,
    private val clock: Clock
) : TerveyskeskuskoulutusjaksonHyvaksyntaService {

    override fun findByIdAndYliopistoIdVirkailija(
        id: Long,
        yliopistoIds: List<Long>
    ): TerveyskeskuskoulutusjaksonHyvaksyntaDTO? {
        terveyskeskuskoulutusjaksonHyvaksyntaRepository.findByIdAndOpintooikeusYliopistoIdIn(
            id,
            yliopistoIds
        )?.let {
            return mapTerveyskeskuskoulutusjakso(it)
        }
        return null
    }

    override fun findByIdAndVastuuhenkiloUserId(
        id: Long,
        userId: String
    ): TerveyskeskuskoulutusjaksonHyvaksyntaDTO? {
        val hyvaksynta = terveyskeskuskoulutusjaksonHyvaksyntaRepository.findById(id).getOrNull()
        val kayttaja = kayttajaRepository.findOneByUserId(userId).get()

        kayttaja.yliopistotAndErikoisalat.filter {
            hyvaksynta?.opintooikeus?.yliopisto?.id == it.yliopisto?.id &&
                if (hyvaksynta?.opintooikeus.isYek()) {
                    it.vastuuhenkilonTehtavat.map { tehtava -> tehtava.nimi }
                        .contains(VastuuhenkilonTehtavatyyppiEnum.YEK_TERVEYSKESKUSKOULUTUSJAKSO)
                } else {
                    it.vastuuhenkilonTehtavat.map { tehtava -> tehtava.nimi }
                        .contains(VastuuhenkilonTehtavatyyppiEnum.TERVEYSKESKUSKOULUTUSJAKSOJEN_HYVAKSYMINEN)
                }
        }.ifEmpty {
            return null
        }

        hyvaksynta?.let {
            val result = mapTerveyskeskuskoulutusjakso(it)
            if (it.vastuuhenkilonKorjausehdotus != null) {
                result.tila = TerveyskeskuskoulutusjaksoTila.PALAUTETTU_KORJATTAVAKSI
            }
            return result
        }
        return null
    }

    override fun findByOpintooikeusId(opintooikeusId: Long): TerveyskeskuskoulutusjaksonHyvaksyntaDTO? {
        terveyskeskuskoulutusjaksonHyvaksyntaRepository.findByOpintooikeusId(opintooikeusId)?.let {
            return mapTerveyskeskuskoulutusjakso(it)
        }
        return null
    }

    override fun findByVirkailijaUserId(
        userId: String,
        criteria: NimiErikoisalaAndAvoinCriteria,
        pageable: Pageable
    ): Page<TerveyskeskuskoulutusjaksoSimpleDTO>? {
        kayttajaRepository.findOneByUserId(userId).orElse(null)?.let { k ->
            return terveyskeskuskoulutusjaksonHyvaksyntaQueryService.findByCriteriaAndYliopistoId(
                criteria,
                pageable,
                k.yliopistot.map { it.id.required() },
                true,
                k.user?.langKey
            ).map { hyvaksynta ->
                TerveyskeskuskoulutusjaksoSimpleDTO(
                    hyvaksynta.id,
                    TerveyskeskuskoulutusjaksoTila.fromHyvaksynta(hyvaksynta),
                    hyvaksynta.opintooikeus?.erikoistuvaLaakari?.kayttaja?.getNimi(),
                    hyvaksynta.muokkauspaiva
                )
            }
        }
        return null
    }

    override fun findByVastuuhenkiloUserId(
        userId: String,
        criteria: NimiErikoisalaAndAvoinCriteria,
        pageable: Pageable
    ): Page<TerveyskeskuskoulutusjaksoSimpleDTO>? {
        kayttajaRepository.findOneByUserId(userId).orElse(null)?.let { k ->
            return terveyskeskuskoulutusjaksonHyvaksyntaQueryService.findByCriteriaAndYliopistoId(
                criteria,
                pageable,
                k.yliopistotAndErikoisalat.filter {
                    it.vastuuhenkilonTehtavat.map { tehtava -> tehtava.nimi }
                        .contains(
                            if (criteria.erikoisalaId?.equals == YEK_ERIKOISALA_ID) VastuuhenkilonTehtavatyyppiEnum.YEK_TERVEYSKESKUSKOULUTUSJAKSO
                            else VastuuhenkilonTehtavatyyppiEnum.TERVEYSKESKUSKOULUTUSJAKSOJEN_HYVAKSYMINEN
                        )
                }
                    .map { it.yliopisto?.id.required() },
                false,
                k.user?.langKey
            ).map { hyvaksynta ->
                TerveyskeskuskoulutusjaksoSimpleDTO(
                    hyvaksynta.id,
                    TerveyskeskuskoulutusjaksoTila.fromHyvaksynta(hyvaksynta, true),
                    hyvaksynta.opintooikeus?.erikoistuvaLaakari?.kayttaja?.getNimi(),
                    hyvaksynta.muokkauspaiva
                )
            }
        }
        return null
    }

    override fun findByOpintooikeusIdOrCreateNew(opintooikeusId: Long): TerveyskeskuskoulutusjaksonHyvaksyntaDTO? {
        findByOpintooikeusId(opintooikeusId)?.let {
            return it
        }

        opintooikeusRepository.findById(opintooikeusId).orElse(null)?.let {
            val tyoskentelyjaksot =
                if (it.isYek())
                    tyoskentelyjaksoRepository.findAllByOpintooikeusIdAndTyoskentelypaikkaTyyppi(opintooikeusId, TyoskentelyjaksoTyyppi.TERVEYSKESKUS)
                else tyoskentelyjaksoRepository.findAllByOpintooikeusIdAndTyoskentelypaikkaTyyppiAndKaytannonKoulutus(
                    opintooikeusId,
                    TyoskentelyjaksoTyyppi.TERVEYSKESKUS,
                    KaytannonKoulutusTyyppi.TERVEYSKESKUSTYO
                )
            val suoritettuPituus = getKokonaispituus(tyoskentelyjaksot)

            if (suoritettuPituus < TERVEYSKESKUS_HYVAKSYNTA_MINIMIPITUUS) {
                throw ValidationException()
            }

            val vastuuhenkilo = getVastuuhenkilo(it)
                    ?.let { v ->
                        kayttajaMapper.toDto(v)
                    } ?: throw EntityNotFoundException(VASTUUHENKILO_NOT_FOUND_ERROR)

            return TerveyskeskuskoulutusjaksonHyvaksyntaDTO(
                erikoistuvanAvatar = it.erikoistuvaLaakari?.kayttaja?.getAvatar(),
                erikoistuvanErikoisala = it.erikoistuvaLaakari?.getErikoisalaNimi(),
                erikoistuvanNimi = it.erikoistuvaLaakari?.kayttaja?.getNimi(),
                erikoistuvanOpiskelijatunnus = it.opiskelijatunnus,
                erikoistuvanSyntymaaika = it.erikoistuvaLaakari?.syntymaaika,
                erikoistuvanYliopisto = it.yliopisto?.nimi,
                laillistamispaiva = it.erikoistuvaLaakari?.laillistamispaiva,
                laillistamispaivanLiite = it.erikoistuvaLaakari?.laillistamistodistus?.data,
                laillistamispaivanLiitteenNimi = it.erikoistuvaLaakari?.laillistamispaivanLiitetiedostonNimi,
                laillistamispaivanLiitteenTyyppi = it.erikoistuvaLaakari?.laillistamispaivanLiitetiedostonTyyppi,
                asetus = it.asetus?.nimi,
                terveyskeskuskoulutusjaksonKesto = suoritettuPituus,
                tyoskentelyjaksot = mapAndSortTyoskentelyjaksot(tyoskentelyjaksot),
                yleislaaketieteenVastuuhenkilonNimi = vastuuhenkilo.nimi,
                yleislaaketieteenVastuuhenkilonNimike = vastuuhenkilo.nimike
            )
        }
        return null
    }

    override fun getTerveyskoulutusjaksoSuoritettu(opintooikeusId: Long): Boolean {
        val tyoskentelyjaksot =
            tyoskentelyjaksoRepository.findAllByOpintooikeusIdAndTyoskentelypaikkaTyyppiAndKaytannonKoulutus(
                opintooikeusId,
                TyoskentelyjaksoTyyppi.TERVEYSKESKUS,
                KaytannonKoulutusTyyppi.TERVEYSKESKUSTYO
            )
        val suoritettuPituus = getKokonaispituus(tyoskentelyjaksot)

        return suoritettuPituus >= TERVEYSKESKUS_HYVAKSYNTA_MINIMIPITUUS
    }

    override fun getTerveyskoulutusjaksoSuoritettuYek(opintooikeusId: Long): Boolean {
        val tyoskentelyjaksot =
            tyoskentelyjaksoRepository.findAllByOpintooikeusIdAndTyoskentelypaikkaTyyppi(
                opintooikeusId,
                TyoskentelyjaksoTyyppi.TERVEYSKESKUS
            )
        val suoritettuPituus = getKokonaispituus(tyoskentelyjaksot)

        return suoritettuPituus >= TERVEYSKESKUS_HYVAKSYNTA_MINIMIPITUUS
    }

    override fun create(opintooikeusId: Long): TerveyskeskuskoulutusjaksonHyvaksyntaDTO? {
        opintooikeusRepository.findByIdOrNull(opintooikeusId)?.let {
            val hyvaksynta = TerveyskeskuskoulutusjaksonHyvaksynta(opintooikeus = it, erikoistujaLahettanyt = true)
            terveyskeskuskoulutusjaksonHyvaksyntaRepository.save(hyvaksynta)
            return terveyskeskuskoulutusjaksonHyvaksyntaMapper.toDto(hyvaksynta)
        }

        return null
    }

    override fun update(
        userId: String,
        isVirkailija: Boolean,
        id: Long,
        korjausehdotus: String?,
        lisatiedotVirkailijalta: String?,
        laillistamispaiva: LocalDate?,
        laillistamistodistus: MultipartFile?
    ): TerveyskeskuskoulutusjaksonHyvaksyntaDTO? {
        val kayttaja = kayttajaRepository.findOneByUserId(userId)
            .orElseThrow { EntityNotFoundException("Käyttäjää ei löydy") }
        return terveyskeskuskoulutusjaksonHyvaksyntaRepository.findById(id)
            .orElse(null)?.let {
                val vastuuhenkilo = getVastuuhenkilo(it.opintooikeus)
                if (it.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.id == userId) {
                    return handleErikoistuja(it)
                } else if (isVirkailija) {
                    return handleVirkailija(
                        it,
                        kayttaja,
                        korjausehdotus,
                        lisatiedotVirkailijalta,
                        vastuuhenkilo,
                        laillistamispaiva,
                        laillistamistodistus
                    )
                } else if (vastuuhenkilo?.id == kayttaja.id) {
                    return handleVastuuhenkilo(it, kayttaja, korjausehdotus)
                }
                return null
            }
    }

    private fun handleErikoistuja(hyvaksynta: TerveyskeskuskoulutusjaksonHyvaksynta): TerveyskeskuskoulutusjaksonHyvaksyntaDTO {
        hyvaksynta.erikoistujaLahettanyt = true
        hyvaksynta.virkailija = null
        hyvaksynta.vastuuhenkilo = null
        val result = terveyskeskuskoulutusjaksonHyvaksyntaRepository.save(hyvaksynta)
        return terveyskeskuskoulutusjaksonHyvaksyntaMapper.toDto(result)
    }

    private fun handleVirkailija(
        hyvaksynta: TerveyskeskuskoulutusjaksonHyvaksynta,
        kayttaja: Kayttaja,
        korjausehdotus: String?,
        lisatiedotVirkailijalta: String?,
        vastuuhenkilo: Kayttaja?,
        laillistamispaiva: LocalDate?,
        laillistamistodistus: MultipartFile?
    ): TerveyskeskuskoulutusjaksonHyvaksyntaDTO {
        hyvaksynta.virkailija = kayttaja
        if (korjausehdotus != null) {
            hyvaksynta.virkailijanKorjausehdotus = korjausehdotus
            hyvaksynta.erikoistujaLahettanyt = false
        } else {
            hyvaksynta.virkailijaHyvaksynyt = true
            hyvaksynta.virkailijanKuittausaika = LocalDate.now(clock)
            hyvaksynta.lisatiedotVirkailijalta = lisatiedotVirkailijalta
            hyvaksynta.vastuuhenkilonKorjausehdotus = null
            hyvaksynta.virkailijanKorjausehdotus = null
        }

        if (laillistamistodistus != null || laillistamispaiva != null) {
            erikoistuvaLaakariService.updateLaillistamispaiva(
                hyvaksynta.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.id.required(),
                laillistamispaiva,
                laillistamistodistus?.bytes,
                laillistamistodistus?.originalFilename,
                laillistamistodistus?.contentType
            )
        }

        val result = terveyskeskuskoulutusjaksonHyvaksyntaRepository.save(hyvaksynta)

        if (result.virkailijaHyvaksynyt) {
            mailService.sendEmailFromTemplate(
                to = vastuuhenkilo?.user?.email,
                templateName = if (result.opintooikeus.isYek()) "yekTkkjaksonHyvaksymishakemusTarkastettavissa.html"
                else "tkkjaksonHyvaksymishakemusTarkastettavissa.html",
                titleKey = if (result.opintooikeus.isYek()) "email.yektkkjaksonhyvaksymishakemustarkastettavissa.title"
                else "email.tkkjaksonhyvaksymishakemustarkastettavissa.title",
                properties = mapOf(
                    Pair(MailProperty.ID, result.id.toString()),
                    Pair(MailProperty.URL_PATH, "terveyskeskuskoulutusjakson-hyvaksynta")
                )
            )
        } else {
            mailService.sendEmailFromTemplate(
                to = hyvaksynta.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.email,
                templateName = "tkkjaksonHyvaksymishakemusPalautettu.html",
                titleKey = "email.tkkjaksonhyvaksymishakemuspalautettu.title",
                properties = emptyMap()
            )
        }

        return terveyskeskuskoulutusjaksonHyvaksyntaMapper.toDto(result)
    }

    private fun handleVastuuhenkilo(
        hyvaksynta: TerveyskeskuskoulutusjaksonHyvaksynta,
        kayttaja: Kayttaja,
        korjausehdotus: String?
    ): TerveyskeskuskoulutusjaksonHyvaksyntaDTO {
        hyvaksynta.vastuuhenkilo = kayttaja
        if (korjausehdotus != null) {
            hyvaksynta.vastuuhenkilonKorjausehdotus = korjausehdotus
            hyvaksynta.erikoistujaLahettanyt = false
            hyvaksynta.lisatiedotVirkailijalta = null
            hyvaksynta.virkailija = null
            hyvaksynta.virkailijanKuittausaika = null
            hyvaksynta.virkailijaHyvaksynyt = false
        } else {
            hyvaksynta.vastuuhenkiloHyvaksynyt = true
            hyvaksynta.vastuuhenkilonKuittausaika = LocalDate.now(clock)

            val tyoskentelyjaksot =
                tyoskentelyjaksoRepository.findAllByOpintooikeusIdAndTyoskentelypaikkaTyyppiAndKaytannonKoulutus(
                    hyvaksynta.opintooikeus?.id.required(),
                    TyoskentelyjaksoTyyppi.TERVEYSKESKUS,
                    KaytannonKoulutusTyyppi.TERVEYSKESKUSTYO
                )
            tyoskentelyjaksot.forEach {
                it.liitettyTerveyskeskuskoulutusjaksoon = true
                tyoskentelyjaksoRepository.save(it)
            }
        }

        val result = terveyskeskuskoulutusjaksonHyvaksyntaRepository.save(hyvaksynta)

        if (result.vastuuhenkiloHyvaksynyt) {
            mailService.sendEmailFromTemplate(
                to = hyvaksynta.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.email,
                templateName = "tkkjaksonHyvaksymishakemusHyvaksytty.html",
                titleKey = "email.tkkjaksonhyvaksymishakemushyvaksytty.title",
                properties = mapOf(
                    Pair(
                        MailProperty.URL_PATH,
                        "tyoskentelyjaksot/terveyskeskuskoulutusjakson-hyvaksynta"
                    )
                )
            )
            mailService.sendEmailFromTemplate(
                to = hyvaksynta.opintooikeus?.yliopisto?.nimi?.getOpintohallintoEmailAddress(applicationProperties),
                templateName = if (result.opintooikeus.isYek()) "yekTkkjaksonHyvaksymishakemusHyvaksytty.html"
                else "tkkjaksonHyvaksymishakemusHyvaksytty.html",
                titleKey = if (result.opintooikeus.isYek()) "email.yektkkjaksonhyvaksymishakemushyvaksytty.title"
                else "email.tkkjaksonhyvaksymishakemushyvaksytty.title",
                properties = mapOf(
                    Pair(
                        MailProperty.URL_PATH,
                        "terveyskeskuskoulutusjaksot/terveyskeskuskoulutusjakson-tarkistus/${hyvaksynta.id}"
                    )
                )
            )
        } else {
            mailService.sendEmailFromTemplate(
                to = hyvaksynta.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.email,
                templateName = "tkkjaksonHyvaksymishakemusPalautettu.html",
                titleKey = "email.tkkjaksonhyvaksymishakemuspalautettu.title",
                properties = emptyMap()
            )
        }

        return terveyskeskuskoulutusjaksonHyvaksyntaMapper.toDto(result)
    }

    override fun existsByOpintooikeusId(opintooikeusId: Long): Boolean {
        return terveyskeskuskoulutusjaksonHyvaksyntaRepository.existsByOpintooikeusId(opintooikeusId)
    }

    private fun mapTerveyskeskuskoulutusjakso(hyvaksynta: TerveyskeskuskoulutusjaksonHyvaksynta): TerveyskeskuskoulutusjaksonHyvaksyntaDTO {
        val tyoskentelyjaksot =
            if (hyvaksynta.opintooikeus.isYek()) tyoskentelyjaksoRepository.findAllByOpintooikeusIdAndTyoskentelypaikkaTyyppi(
                hyvaksynta.opintooikeus?.id.required(),
                TyoskentelyjaksoTyyppi.TERVEYSKESKUS)
            else tyoskentelyjaksoRepository.findAllByOpintooikeusIdAndTyoskentelypaikkaTyyppiAndKaytannonKoulutus(
                hyvaksynta.opintooikeus?.id.required(),
                TyoskentelyjaksoTyyppi.TERVEYSKESKUS,
                KaytannonKoulutusTyyppi.TERVEYSKESKUSTYO
            )
        val suoritettuPituus = getKokonaispituus(tyoskentelyjaksot)

        val vastuuhenkilo = getVastuuhenkilo(hyvaksynta.opintooikeus)
                ?.let { v ->
                    kayttajaMapper.toDto(v)
                } ?: throw EntityNotFoundException(VASTUUHENKILO_NOT_FOUND_ERROR)

        val result = terveyskeskuskoulutusjaksonHyvaksyntaMapper.toDto(hyvaksynta)
        result.terveyskeskuskoulutusjaksonKesto = suoritettuPituus
        result.yleislaaketieteenVastuuhenkilonNimi = vastuuhenkilo.nimi
        result.yleislaaketieteenVastuuhenkilonNimike = vastuuhenkilo.nimike
        result.tyoskentelyjaksot = mapAndSortTyoskentelyjaksot(tyoskentelyjaksot)
        result.tila = TerveyskeskuskoulutusjaksoTila.fromHyvaksynta(hyvaksynta)
        result.opintooikeusId = hyvaksynta.opintooikeus?.id
        result.erikoisalaId = hyvaksynta.opintooikeus?.erikoisala?.id

        return result
    }

    private fun mapAndSortTyoskentelyjaksot(tyoskentelyjaksot: List<Tyoskentelyjakso>): List<TyoskentelyjaksoDTO> {
        val jaksoComparator = compareBy<TyoskentelyjaksoDTO, LocalDate?>(nullsLast()) { it.alkamispaiva }
            .thenBy(nullsLast()) { it.paattymispaiva }
            .thenBy(nullsLast()) { it.id }

        val poissaoloComparator = compareBy<KeskeytysaikaDTO, LocalDate?>(nullsLast()) { it.alkamispaiva }
            .thenBy(nullsLast()) { it.paattymispaiva }
            .thenBy(nullsLast()) { it.id }

        return tyoskentelyjaksot
            .map(tyoskentelyjaksoMapper::toDto)
            .map { jakso ->
                jakso.apply {
                    poissaolot = poissaolot?.sortedWith(poissaoloComparator)
                }
            }
            .sortedWith(jaksoComparator)
    }

    private fun getKokonaispituus(tyoskentelyjaksot: List<Tyoskentelyjakso>): Double {
        var suoritettuPituus = 0.0
        val vahennettavatMap = tyoskentelyjaksoService.getVahennettavatPaivat(tyoskentelyjaksot)

        tyoskentelyjaksot.forEach {
            val tyoskentelyjaksonPituus =
                tyoskentelyjaksonPituusCounterService.calculateInDays(it, vahennettavatMap[it.id])
            if (tyoskentelyjaksonPituus > 0) {
                suoritettuPituus += tyoskentelyjaksonPituus
            }
        }

        return suoritettuPituus
    }

    private fun getVastuuhenkilo(opintooikeus: Opintooikeus?): Kayttaja? {
        return kayttajaRepository.findOneByAuthoritiesYliopistoAndVastuuhenkilonTehtavatyyppi(
            listOf(VASTUUHENKILO),
            opintooikeus?.yliopisto?.id,
            if (opintooikeus.isYek()) VastuuhenkilonTehtavatyyppiEnum.YEK_TERVEYSKESKUSKOULUTUSJAKSO
            else VastuuhenkilonTehtavatyyppiEnum.TERVEYSKESKUSKOULUTUSJAKSOJEN_HYVAKSYMINEN
        )
    }
}
