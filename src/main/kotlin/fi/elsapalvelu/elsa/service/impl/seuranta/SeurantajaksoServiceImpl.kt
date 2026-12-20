package fi.elsapalvelu.elsa.service.impl.seuranta

import fi.elsapalvelu.elsa.required

import java.time.LocalDate
import fi.elsapalvelu.elsa.domain.seuranta.Seurantajakso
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
import fi.elsapalvelu.elsa.service.dto.*
import fi.elsapalvelu.elsa.service.dto.koejakso.*
import fi.elsapalvelu.elsa.service.dto.tyoskentely.*
import fi.elsapalvelu.elsa.service.dto.arviointi.*
import fi.elsapalvelu.elsa.service.dto.suoritteet.*
import fi.elsapalvelu.elsa.service.dto.koulutus.*
import fi.elsapalvelu.elsa.service.dto.seuranta.*
import fi.elsapalvelu.elsa.service.dto.valmistuminen.*
import fi.elsapalvelu.elsa.service.dto.kayttaja.*
import fi.elsapalvelu.elsa.service.dto.perustiedot.*
import fi.elsapalvelu.elsa.service.dto.enumeration.SeurantajaksoTila
import fi.elsapalvelu.elsa.service.mapper.arviointi.ArviointiasteikkoMapper
import fi.elsapalvelu.elsa.service.mapper.seuranta.SeurantajaksoMapper
import fi.elsapalvelu.elsa.web.rest.errors.BadRequestAlertException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import jakarta.persistence.EntityNotFoundException


@Service
@Transactional
class SeurantajaksoServiceImpl(
    private val seurantajaksoRepository: SeurantajaksoRepository,
    private val seurantajaksoMapper: SeurantajaksoMapper,
    private val suoritusarviointiRepository: SuoritusarviointiRepository,
    private val suoritemerkintaRepository: SuoritemerkintaRepository,
    private val kayttajaRepository: KayttajaRepository,
    private val koulutusjaksoRepository: KoulutusjaksoRepository,
    private val mailService: MailService,
    private val suoritemerkintaService: SuoritemerkintaService,
    private val koulutusjaksoService: KoulutusjaksoService,
    private val teoriakoulutusService: TeoriakoulutusService,
    private val opintooikeusRepository: OpintooikeusRepository,
    private val kouluttajavaltuutusService: KouluttajavaltuutusService,
    private val arviointiasteikkoMapper: ArviointiasteikkoMapper,
    private val seurantajaksoPdfTextValidator: SeurantajaksoPdfTextValidator
) : SeurantajaksoService {

    override fun create(
        seurantajaksoDTO: SeurantajaksoDTO,
        opintooikeusId: Long
    ): SeurantajaksoDTO? {
        val arvio = validoidutErikoistujanKentat(seurantajaksoDTO)

        opintooikeusRepository.findByIdOrNull(opintooikeusId)?.let { opintooikeus ->
            var seurantajakso = seurantajaksoMapper.toEntity(seurantajaksoDTO)
            seurantajakso.omaArviointi = arvio.omaArviointi
            seurantajakso.lisahuomioita = arvio.lisahuomioita
            seurantajakso.seuraavanJaksonTavoitteet = arvio.seuraavanJaksonTavoitteet
            seurantajakso.opintooikeus = opintooikeus
            seurantajakso = seurantajaksoRepository.save(seurantajakso)

            // Lukitaan seurantajaksoon liittyvät tiedot
            val arvioinnit =
                suoritusarviointiRepository.findForSeurantajakso(
                    opintooikeusId,
                    seurantajakso.alkamispaiva.required(),
                    seurantajakso.paattymispaiva.required()
                )
            arvioinnit.forEach { it.lukittu = true }
            suoritusarviointiRepository.saveAll(arvioinnit)

            val suoritemerkinnat =
                suoritemerkintaRepository.findForSeurantajakso(
                    opintooikeusId,
                    seurantajakso.alkamispaiva.required(),
                    seurantajakso.paattymispaiva.required()
                )
            suoritemerkinnat.forEach { it.lukittu = true }
            suoritemerkintaRepository.saveAll(suoritemerkinnat)

            seurantajakso.koulutusjaksot?.filter { it.id != null }?.map { it.id.required() }?.let {
                val koulutusjaksot = koulutusjaksoRepository.findForSeurantajakso(it, opintooikeusId)
                koulutusjaksot.forEach { kj -> kj.lukittu = true }
                koulutusjaksoRepository.saveAll(koulutusjaksot)
            }

            kouluttajavaltuutusService.lisaaValtuutus(
                opintooikeus.erikoistuvaLaakari?.kayttaja?.user?.id.required(),
                seurantajakso.kouluttaja?.id.required()
            )

            mailService.sendEmailFromTemplate(
                kayttajaRepository.findById(seurantajakso.kouluttaja?.id.required()).get().user.required(),
                templateName = "uusiSeurantajakso.html",
                titleKey = "email.uusiseurantajakso.title",
                properties = mapOf(Pair(MailProperty.ID, seurantajakso.id.required().toString()))
            )

            return seurantajaksoMapper.toDto(seurantajakso)
        }

        return null
    }

    override fun update(seurantajaksoDTO: SeurantajaksoDTO, userId: String): SeurantajaksoDTO {
        var seurantajakso = seurantajaksoRepository.findById(seurantajaksoDTO.id.required()).orElseThrow { EntityNotFoundException("Seurantajaksoa ei löydy") }

        val updatedSeurantajakso = seurantajaksoMapper.toEntity(seurantajaksoDTO)

        if (seurantajakso.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.id == userId
            && (seurantajakso.seurantakeskustelunYhteisetMerkinnat == null || seurantajakso.korjausehdotus != null)) {
            val arvio = validoidutErikoistujanKentat(seurantajaksoDTO)
            seurantajakso.omaArviointi = arvio.omaArviointi
            seurantajakso.lisahuomioita = arvio.lisahuomioita
            seurantajakso.seuraavanJaksonTavoitteet = arvio.seuraavanJaksonTavoitteet
            seurantajakso.seurantakeskustelunYhteisetMerkinnat = updatedSeurantajakso.seurantakeskustelunYhteisetMerkinnat
            seurantajakso.seuraavanKeskustelunAjankohta = updatedSeurantajakso.seuraavanKeskustelunAjankohta
            seurantajakso.korjausehdotus = null
            seurantajakso = seurantajaksoRepository.save(seurantajakso)

            mailService.sendEmailFromTemplate(kayttajaRepository.findById(seurantajakso.kouluttaja?.id.required()).get().user.required(),
                templateName = "seurantajaksonYhteisetMerkinnat.html",
                titleKey = "email.seurantajaksonyhteisetmerkinnat.title", properties = mapOf(Pair(MailProperty.ID, seurantajakso.id.required().toString())))
        }

        if (seurantajakso.kouluttaja?.user?.id == userId && seurantajakso.hyvaksytty != true) {
            if (updatedSeurantajakso.korjausehdotus != null) {
                seurantajakso.korjausehdotus = updatedSeurantajakso.korjausehdotus
            } else {
                val arvio = validoidutKouluttajanKentat(seurantajaksoDTO)

                seurantajakso.edistyminenTavoitteidenMukaista = updatedSeurantajakso.edistyminenTavoitteidenMukaista
                seurantajakso.huolenaiheet = updatedSeurantajakso.huolenaiheet
                seurantajakso.kouluttajanArvio = arvio.kouluttajanArvio
                seurantajakso.erikoisalanTyoskentelyvalmiudet = arvio.erikoisalanTyoskentelyvalmiudet
                seurantajakso.jatkotoimetJaRaportointi = arvio.jatkotoimetJaRaportointi

                if (seurantajakso.seurantakeskustelunYhteisetMerkinnat != null && seurantajakso.korjausehdotus == null) {
                    seurantajakso.hyvaksytty = true
                }
                if (seurantajakso.edistyminenTavoitteidenMukaista == true) {
                    seurantajakso.huolenaiheet = null
                }
            }

            seurantajakso = seurantajaksoRepository.save(seurantajakso)

            when {
                seurantajakso.korjausehdotus != null -> {
                    mailService.sendEmailFromTemplate(kayttajaRepository.findById(seurantajakso.opintooikeus?.erikoistuvaLaakari?.kayttaja?.id.required()).get().user.required(),
                        templateName = "seurantajaksoPalautettu.html", titleKey = "email.seurantajaksopalautettu.title",
                        properties = mapOf(Pair(MailProperty.ID, seurantajakso.id.required().toString())))
                }
                seurantajakso.hyvaksytty == true -> {
                    mailService.sendEmailFromTemplate(kayttajaRepository.findById(seurantajakso.opintooikeus?.erikoistuvaLaakari?.kayttaja?.id.required()).get().user.required(),
                        templateName = "seurantajaksoHyvaksytty.html", titleKey = "email.seurantajaksohyvaksytty.title",
                        properties = mapOf(Pair(MailProperty.ID, seurantajakso.id.required().toString()))
                    )
                }
                else -> {
                    mailService.sendEmailFromTemplate(kayttajaRepository.findById(seurantajakso.opintooikeus?.erikoistuvaLaakari?.kayttaja?.id.required()).get().user.required(),
                        templateName = "seurantajaksoArvioitu.html", titleKey = "email.seurantajaksoarvioitu.title",
                        properties = mapOf(Pair(MailProperty.ID, seurantajakso.id.required().toString()))
                    )
                }
            }
        }

        return seurantajaksoMapper.toDto(seurantajakso)
    }

    private fun validoidutErikoistujanKentat(seurantajaksoDTO: SeurantajaksoDTO): SeurantajaksoDTO {
        val omaArviointi = RichTextHtmlSanitizer.sanitize(seurantajaksoDTO.omaArviointi)
            ?.takeIf(RichTextHtmlSanitizer::hasText)
            ?: throw BadRequestAlertException(
                "Oma arviointi seurantajaksolta on pakollinen.",
                "seurantajakso",
                "dataillegal.oma-arviointi-pakollinen"
            )
        val arvio = seurantajaksoDTO.copy(
            omaArviointi = omaArviointi,
            lisahuomioita = RichTextHtmlSanitizer.sanitize(seurantajaksoDTO.lisahuomioita)
                ?.takeIf(RichTextHtmlSanitizer::hasText),
            seuraavanJaksonTavoitteet = RichTextHtmlSanitizer.sanitize(seurantajaksoDTO.seuraavanJaksonTavoitteet)
                ?.takeIf(RichTextHtmlSanitizer::hasText)
        )
        seurantajaksoPdfTextValidator.validateErikoistujanKentat(arvio)
        return arvio
    }

    private fun validoidutKouluttajanKentat(seurantajaksoDTO: SeurantajaksoDTO): SeurantajaksoDTO {
        val kouluttajanArvio = RichTextHtmlSanitizer.sanitize(seurantajaksoDTO.kouluttajanArvio)
            ?.takeIf(RichTextHtmlSanitizer::hasText)
            ?: throw BadRequestAlertException(
                "Kouluttajan arviointi on pakollinen.",
                "seurantajakso",
                "dataillegal.kouluttajan-arvio-pakollinen"
            )
        val arvio = seurantajaksoDTO.copy(
            kouluttajanArvio = kouluttajanArvio,
            erikoisalanTyoskentelyvalmiudet = RichTextHtmlSanitizer.sanitize(seurantajaksoDTO.erikoisalanTyoskentelyvalmiudet)
                ?.takeIf(RichTextHtmlSanitizer::hasText),
            jatkotoimetJaRaportointi = RichTextHtmlSanitizer.sanitize(seurantajaksoDTO.jatkotoimetJaRaportointi)
                ?.takeIf(RichTextHtmlSanitizer::hasText)
        )
        seurantajaksoPdfTextValidator.validateKouluttajanKentat(arvio)
        return arvio
    }

    @Transactional(readOnly = true)
    override fun findByOpintooikeusId(opintooikeusId: Long): List<SeurantajaksoDTO> {
        val result = seurantajaksoRepository.findByOpintooikeusId(opintooikeusId)
            .map(seurantajaksoMapper::toDto)
        result.forEach { it.tila = SeurantajaksoTila.fromSeurantajakso(it) }
        return result
    }

    @Transactional(readOnly = true)
    override fun findByKouluttajaUserId(userId: String): List<SeurantajaksoDTO> {
        val result = seurantajaksoRepository.findByKouluttajaUserId(userId)
            .map(seurantajaksoMapper::toDto)
        result.forEach { it.tila = SeurantajaksoTila.fromSeurantajakso(it) }
        return result
    }

    override fun findAvoinByKouluttajaUserId(userId: String): List<EtusivuSeurantajaksoDTO> {
        val result = seurantajaksoRepository.findAvoinByKouluttajaUserId(userId)
            .map { sj ->
                EtusivuSeurantajaksoDTO(
                    id = sj.id,
                    erikoistujanNimi = sj.opintooikeus?.erikoistuvaLaakari?.kayttaja?.getNimi(),
                    tallennettu = sj.tallennettu,
                    alkamispaiva = sj.alkamispaiva,
                    paattymispaiva = sj.paattymispaiva,
                    tila = SeurantajaksoTila.fromSeurantajakso(sj)
                )
            }
        return result
    }

    @Transactional(readOnly = true)
    override fun findByIdAndKouluttajaUserId(id: Long, userId: String): SeurantajaksoDTO? {
        val result = seurantajaksoRepository
            .findByIdAndKouluttajaUserId(id, userId)?.let {
                seurantajaksoMapper.toDto(it)
            }
        if (result != null) {
            result.tila = SeurantajaksoTila.fromSeurantajakso(result)
        }
        return result
    }

    @Transactional(readOnly = true)
    override fun findOne(
        id: Long,
        opintooikeusId: Long
    ): SeurantajaksoDTO? {
        val result = seurantajaksoRepository
            .findByIdAndOpintooikeusId(id, opintooikeusId)?.let {
                seurantajaksoMapper.toDto(it)
            }
        if (result != null) {
            result.tila = SeurantajaksoTila.fromSeurantajakso(result)
        }
        return result
    }

    override fun findSeurantajaksonTiedot(
        opintooikeusId: Long,
        alkamispaiva: LocalDate,
        paattymispaiva: LocalDate,
        koulutusjaksot: List<Long>
    ): SeurantajaksonTiedotDTO {
        val arvioinnit =
            suoritusarviointiRepository.findForSeurantajakso(
                opintooikeusId,
                alkamispaiva,
                paattymispaiva
            )
        val arvioitavatKokonaisuudetMap =
            arvioinnit.flatMap { it.arvioitavatKokonaisuudet }.groupBy { it.arvioitavaKokonaisuus }
        val arvioitavatKategoriatMap = arvioitavatKokonaisuudetMap.keys.groupBy { it?.kategoria }
        val kategoriat = arvioitavatKategoriatMap.map { (kategoria, kokonaisuudet) ->
            SeurantajaksonArviointiKategoriaDTO(
                kategoria?.nimi,
                kategoria?.jarjestysnumero,
                kokonaisuudet.map {
                    SeurantajaksonArviointiKokonaisuusDTO(
                        it?.nimi,
                        arvioitavatKokonaisuudetMap[it]?.map { kokonaisuus ->
                            SeurantajaksonArviointiDTO(
                                arvioitavaTapahtuma = kokonaisuus.suoritusarviointi?.arvioitavaTapahtuma,
                                arviointiasteikonTaso = kokonaisuus.arviointiasteikonTaso,
                                tapahtumanAjankohta = kokonaisuus.suoritusarviointi?.tapahtumanAjankohta,
                                arviointiasteikko = arviointiasteikkoMapper.toDto(kokonaisuus.suoritusarviointi?.arviointiasteikko.required()),
                                suoritusarviointiId = kokonaisuus.suoritusarviointi?.id
                            )
                        }
                    )
                })
        }.sortedBy { it.jarjestysnumero }

        val suoritemerkinnat =
            suoritemerkintaService.findForSeurantajakso(
                opintooikeusId,
                alkamispaiva,
                paattymispaiva
            )
        val suoritteetMap = suoritemerkinnat.groupBy { it.suorite }
        val suoritteet = suoritteetMap.map { (tavoite, suoritemerkinnat) ->
            SeurantajaksonSuoritemerkintaDTO(tavoite?.nimi, suoritemerkinnat)
        }

        val koulutusjaksotDTO =
            koulutusjaksoService.findForSeurantajakso(koulutusjaksot, opintooikeusId)
        val teoriakoulutukset =
            teoriakoulutusService.findForSeurantajakso(opintooikeusId, alkamispaiva, paattymispaiva)
        return SeurantajaksonTiedotDTO(
            koulutusjaksot = koulutusjaksotDTO,
            arvioinnit = kategoriat,
            arviointienMaara = arvioinnit.size,
            suoritemerkinnat = suoritteet,
            suoritemerkinnatMaara = suoritemerkinnat.size,
            teoriakoulutukset = teoriakoulutukset
        )
    }

    override fun findSeurantajaksonTiedot(id: Long, userId: String): SeurantajaksonTiedotDTO {
        val seurantajakso = seurantajaksoRepository.findByIdAndKouluttajaUserId(id, userId)

        val seurantajaksoValue = requireNotNull(seurantajakso)

        return findSeurantajaksonTiedot(
            seurantajaksoValue.opintooikeus?.id.required(),
            seurantajaksoValue.alkamispaiva.required(),
            seurantajaksoValue.paattymispaiva.required(),
            seurantajaksoValue.koulutusjaksot?.map { it.id.required() }.orEmpty()
        )
    }

    override fun delete(id: Long, opintooikeusId: Long) {
        val seurantajakso =
            seurantajaksoRepository.findByIdAndOpintooikeusId(id, opintooikeusId)

        if (seurantajakso != null) {
            mailService.sendEmailFromTemplate(
                kayttajaRepository.findById(seurantajakso.kouluttaja?.id.required()).get().user.required(),
                templateName = "seurantajaksoPoistettu.html",
                titleKey = "email.seurantajaksopoistettu.title",
                properties = mapOf(
                    Pair(
                        MailProperty.NAME,
                        seurantajakso.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.getName()
                            .toString()
                    )
                )
            )

            // Poistetaan lukot jos ei päällekkäisiä seurantajaksoja
            val seurantajaksot =
                seurantajaksoRepository.findByOpintooikeusId(opintooikeusId)
                    .filter { it.id != seurantajakso.id }
            val arvioinnit =
                suoritusarviointiRepository.findForSeurantajakso(
                    opintooikeusId,
                    seurantajakso.alkamispaiva.required(),
                    seurantajakso.paattymispaiva.required()
                )
            arvioinnit.forEach { arviointi ->
                if (!onkoSeurantajaksolla(seurantajaksot, arviointi.tapahtumanAjankohta.required())) {
                    arviointi.lukittu = false
                }
            }
            suoritusarviointiRepository.saveAll(arvioinnit)

            val suoritemerkinnat = suoritemerkintaRepository.findForSeurantajakso(
                opintooikeusId, seurantajakso.alkamispaiva.required(), seurantajakso.paattymispaiva.required()
            )
            suoritemerkinnat.forEach { suoritemerkinta ->
                if (!onkoSeurantajaksolla(seurantajaksot, suoritemerkinta.suorituspaiva.required())) {
                    suoritemerkinta.lukittu = false
                }
            }
            suoritemerkintaRepository.saveAll(suoritemerkinnat)

            val koulutusjaksot = seurantajakso.koulutusjaksot
            if (koulutusjaksot != null && koulutusjaksot.size > 0) {
                koulutusjaksot.forEach { koulutusjakso ->
                    if (seurantajaksot.none { it.koulutusjaksot?.contains(koulutusjakso) == true }) {
                        koulutusjakso.lukittu = false
                    }
                }
                koulutusjaksoRepository.saveAll(koulutusjaksot)
            }

            seurantajaksoRepository.delete(seurantajakso)
        }
    }

    private fun onkoSeurantajaksolla(seurantajaksot: List<Seurantajakso>, pvm: LocalDate): Boolean {
        seurantajaksot.forEach {
            if (pvm.isAfter(it.alkamispaiva) && pvm.isBefore(
                    it.paattymispaiva
                )
            ) {
                return true
            }
        }
        return false
    }
}
