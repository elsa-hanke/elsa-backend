package fi.elsapalvelu.elsa.service.impl.arviointi

import fi.elsapalvelu.elsa.required

import java.time.Clock
import java.time.LocalDate
import fi.elsapalvelu.elsa.domain.arviointi.SuoritusarvioinninArviointityokalunVastaus
import fi.elsapalvelu.elsa.domain.arviointi.Suoritusarviointi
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
import fi.elsapalvelu.elsa.service.kayttaja.MailProperty
import fi.elsapalvelu.elsa.service.kayttaja.MailService
import fi.elsapalvelu.elsa.service.PdfTextFieldValidator
import fi.elsapalvelu.elsa.service.RichTextHtmlSanitizer
import fi.elsapalvelu.elsa.service.arviointi.SuoritusarviointiService
import fi.elsapalvelu.elsa.service.dto.arviointi.ArviointityokaluDTO
import fi.elsapalvelu.elsa.service.dto.kayttaja.AsiakirjaDTO
import fi.elsapalvelu.elsa.service.dto.kayttaja.AsiakirjaDataDTO
import fi.elsapalvelu.elsa.service.dto.arviointi.SuoritusarviointiDTO
import fi.elsapalvelu.elsa.service.mapper.kayttaja.AsiakirjaMapper
import fi.elsapalvelu.elsa.service.mapper.arviointi.SuoritusarvioinninArvioitavaKokonaisuusMapper
import fi.elsapalvelu.elsa.service.mapper.arviointi.SuoritusarviointiMapper
import fi.elsapalvelu.elsa.web.rest.errors.BadRequestAlertException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.io.ByteArrayInputStream
import java.time.LocalDateTime
import java.util.*

@Service
@Transactional
class SuoritusarviointiServiceImpl(
    private val suoritusarviointiRepository: SuoritusarviointiRepository,
    private val erikoistuvaLaakariRepository: ErikoistuvaLaakariRepository,
    private val tyoskentelyjaksoRepository: TyoskentelyjaksoRepository,
    private val kayttajaRepository: KayttajaRepository,
    private val suoritusarviointiMapper: SuoritusarviointiMapper,
    private val suoritusarvioinninArvioitavaKokonaisuusMapper: SuoritusarvioinninArvioitavaKokonaisuusMapper,
    private val arviointityokaluRepository: ArviointityokaluRepository,
    private val mailService: MailService,
    private val asiakirjaRepository: AsiakirjaRepository,
    private val asiakirjaMapper: AsiakirjaMapper,
    private val arviointityokaluKysymysRepository: ArviointityokaluKysymysRepository,
    private val arviointityokaluKysymysVaihtoehtoRepository: ArviointityokaluKysymysVaihtoehtoRepository,
    private val pdfTextFieldValidator: PdfTextFieldValidator,
    private val clock: Clock
) : SuoritusarviointiService {

    override fun save(suoritusarviointiDTO: SuoritusarviointiDTO): SuoritusarviointiDTO {
        val sanallinenArviointi = sanitizeAssessmentText(suoritusarviointiDTO.sanallinenArviointi)
        val sanallinenItsearviointi = sanitizeAssessmentText(suoritusarviointiDTO.sanallinenItsearviointi)
        validatePdfText(
            suoritusarviointiDTO,
            fields = listOf("arvioitava-tapahtuma" to suoritusarviointiDTO.arvioitavaTapahtuma),
            htmlFields = listOf(
                "sanallinen-kokonaisarviointi" to sanallinenArviointi,
                "sanallinen-itsearviointi" to sanallinenItsearviointi
            )
        )
        var suoritusarviointi = suoritusarviointiMapper.toEntity(suoritusarviointiDTO).apply {
            this.sanallinenArviointi = sanallinenArviointi
            this.sanallinenItsearviointi = sanallinenItsearviointi
        }
        suoritusarviointi.arvioitavatKokonaisuudet.forEach {
            it.suoritusarviointi = suoritusarviointi
        }
        suoritusarviointi = suoritusarviointiRepository.save(suoritusarviointi)
        mailService.sendEmailFromTemplate(
            kayttajaRepository.findById(suoritusarviointi.arvioinninAntaja?.id.required()).get().user.required(),
            templateName = "arviointipyyntoKouluttajalleEmail.html",
            titleKey = "email.arviointipyyntokouluttajalle.title",
            properties = mapOf(Pair(MailProperty.ID, suoritusarviointi.id.required().toString()))
        )
        return suoritusarviointiMapper.toDto(suoritusarviointi)
    }

    override fun save(
        suoritusarviointiDTO: SuoritusarviointiDTO,
        newAsiakirjat: MutableSet<AsiakirjaDTO>,
        deletedAsiakirjaIds: MutableSet<Int>?,
        userId: String
    ): SuoritusarviointiDTO {
        var suoritusarviointi =
            suoritusarviointiRepository.findOneById(suoritusarviointiDTO.id.required()).get()

        val kirjautunutErikoistuvaLaakari =
            erikoistuvaLaakariRepository.findOneByKayttajaUserId(userId)
        if (kirjautunutErikoistuvaLaakari != null
            && kirjautunutErikoistuvaLaakari == suoritusarviointi.tyoskentelyjakso?.opintooikeus?.erikoistuvaLaakari
        ) {
            suoritusarviointi = handleErikoistuva(
                suoritusarviointiDTO,
                suoritusarviointi,
                newAsiakirjat,
                deletedAsiakirjaIds
            )
        }

        val kirjautunutKayttaja = kayttajaRepository.findOneByUserId(userId)
        if (kirjautunutKayttaja.isPresent && kirjautunutKayttaja.get() == suoritusarviointi.arvioinninAntaja) {
            suoritusarviointi =
                handleKouluttajaOrVastuuhenkilo(
                    suoritusarviointiDTO,
                    suoritusarviointi,
                    newAsiakirjat,
                    deletedAsiakirjaIds
                )
        }

        return suoritusarviointiMapper.toDto(suoritusarviointi)
    }

    private fun handleErikoistuva(
        suoritusarviointiDTO: SuoritusarviointiDTO,
        suoritusarviointi: Suoritusarviointi,
        newAsiakirjat: MutableSet<AsiakirjaDTO>,
        deletedAsiakirjaIds: MutableSet<Int>?
    ): Suoritusarviointi {
        // Itsearvioinnin tekeminen
        val submittedItsearviointi = suoritusarviointiDTO.sanallinenItsearviointi
        if (!submittedItsearviointi.isNullOrEmpty()) {
            // An empty rich-text submission must not fall through to editing the assessment request.
            val sanallinenItsearviointi = sanitizeAssessmentText(submittedItsearviointi)
                ?: throw emptyAssessmentText()
            validatePdfText(
                suoritusarviointiDTO,
                fields = newAsiakirjat.map { "liitetiedoston-nimi" to it.nimi },
                htmlFields = listOf("sanallinen-itsearviointi" to sanallinenItsearviointi)
            )
            suoritusarviointi.itsearviointiVaativuustaso =
                suoritusarviointiDTO.itsearviointiVaativuustaso
            suoritusarviointi.sanallinenItsearviointi = sanallinenItsearviointi
            suoritusarviointi.itsearviointiAika = LocalDate.now(clock)
            suoritusarviointiDTO.arvioitavatKokonaisuudet?.forEach {
                val arvioitavaKokonaisuus =
                    suoritusarviointi.arvioitavatKokonaisuudet.first { k -> k.id == it.id }
                arvioitavaKokonaisuus.itsearviointiArviointiasteikonTaso =
                    it.itsearviointiArviointiasteikonTaso
            }
            mapAsiakirjat(suoritusarviointi, newAsiakirjat, deletedAsiakirjaIds, true)
        } else {
            // Arviointipyynnön muokkaus
            validatePdfText(
                suoritusarviointiDTO,
                listOf("arvioitava-tapahtuma" to suoritusarviointiDTO.arvioitavaTapahtuma)
            )
            suoritusarviointi.arvioitavaTapahtuma = suoritusarviointiDTO.arvioitavaTapahtuma
            suoritusarviointi.lisatiedot = suoritusarviointiDTO.lisatiedot
            suoritusarviointi.tapahtumanAjankohta = suoritusarviointiDTO.tapahtumanAjankohta
            suoritusarviointi.tyoskentelyjakso = suoritusarviointiDTO.tyoskentelyjaksoId
                ?.let { tyoskentelyjaksoRepository.findByIdOrNull(it) }
            val ids =
                suoritusarviointi.arvioitavatKokonaisuudet.map { it.arvioitavaKokonaisuus?.id }
            val dtoIds =
                suoritusarviointiDTO.arvioitavatKokonaisuudet?.map { it.arvioitavaKokonaisuusId }
            val poistetut =
                suoritusarviointi.arvioitavatKokonaisuudet.filter { dtoIds?.contains(it.arvioitavaKokonaisuus?.id) == false }
            suoritusarviointi.arvioitavatKokonaisuudet.removeAll(poistetut)
            val uudet =
                suoritusarviointiDTO.arvioitavatKokonaisuudet?.filter { !ids.contains(it.arvioitavaKokonaisuusId) }
                    ?.map {
                        val result = suoritusarvioinninArvioitavaKokonaisuusMapper.toEntity(it)
                        result.suoritusarviointi = suoritusarviointi
                        result
                    }.orEmpty()
            suoritusarviointi.arvioitavatKokonaisuudet.addAll(uudet)
        }

        return suoritusarviointiRepository.save(suoritusarviointi)
    }

    private fun handleKouluttajaOrVastuuhenkilo(
        suoritusarviointiDTO: SuoritusarviointiDTO,
        suoritusarviointi: Suoritusarviointi,
        newAsiakirjat: MutableSet<AsiakirjaDTO>,
        deletedAsiakirjaIds: MutableSet<Int>?
    ): Suoritusarviointi {
        val sanallinenArviointi = sanitizeAssessmentText(suoritusarviointiDTO.sanallinenArviointi)
        if (!suoritusarviointiDTO.keskenerainen && sanallinenArviointi == null) {
            throw emptyAssessmentText()
        }
        validateKouluttajanPdfText(suoritusarviointiDTO, newAsiakirjat, sanallinenArviointi)
        suoritusarviointi.vaativuustaso = suoritusarviointiDTO.vaativuustaso
        suoritusarviointi.sanallinenArviointi = sanallinenArviointi
        suoritusarviointi.arviointityokalut = arviointityokaluRepository.findAllByIdIn(
            suoritusarviointiDTO.arviointityokalut?.map(
                ArviointityokaluDTO::id
            ).orEmpty()
        )
        suoritusarviointi.arviointiPerustuu = suoritusarviointiDTO.arviointiPerustuu
        suoritusarviointi.muuPeruste = suoritusarviointiDTO.muuPeruste
        suoritusarviointi.arvioitavatKokonaisuudet.forEach {
            it.arviointiasteikonTaso = suoritusarviointiDTO.arvioitavatKokonaisuudet?.first { k -> k.id == it.id }?.arviointiasteikonTaso
        }

        val existingVastauksetById = suoritusarviointi.arviointityokaluVastaukset.associateBy { it.id }.toMutableMap()
        val dtoVastausIds = suoritusarviointiDTO.arviointityokaluVastaukset.mapNotNull { it.id }.toSet()
        val newOrUpdatedVastaukset = suoritusarviointiDTO.arviointityokaluVastaukset.map { dto ->
            existingVastauksetById[dto.id]?.apply {
                tekstiVastaus = dto.tekstiVastaus
                valittuVaihtoehto = dto.valittuVaihtoehtoId?.let { arviointityokaluKysymysVaihtoehtoRepository.findByIdOrNull(it) }
            } ?: SuoritusarvioinninArviointityokalunVastaus(
                suoritusarviointi = suoritusarviointi,
                arviointityokalu = dto.arviointityokaluId?.let { arviointityokaluRepository.findByIdOrNull(it) },
                arviointityokaluKysymys = dto.arviointityokaluKysymysId?.let { arviointityokaluKysymysRepository.findByIdOrNull(it) },
                tekstiVastaus = dto.tekstiVastaus,
                valittuVaihtoehto = dto.valittuVaihtoehtoId?.let { arviointityokaluKysymysVaihtoehtoRepository.findByIdOrNull(it) }
            )
        }
        suoritusarviointi.arviointityokaluVastaukset.removeIf { it.id !in dtoVastausIds }
        newOrUpdatedVastaukset.forEach { newVastaus ->
            if (!suoritusarviointi.arviointityokaluVastaukset.contains(newVastaus)) {
                suoritusarviointi.arviointityokaluVastaukset.add(newVastaus)
            }
        }

        mapAsiakirjat(suoritusarviointi, newAsiakirjat, deletedAsiakirjaIds, false)

        val isNewArviointi = suoritusarviointi.arviointiAika == null
        suoritusarviointi.keskenerainen = suoritusarviointiDTO.keskenerainen
        suoritusarviointi.arviointiAika = if (!suoritusarviointiDTO.keskenerainen) LocalDate.now(clock) else null

        val result = suoritusarviointiRepository.save(suoritusarviointi)

        if (!suoritusarviointi.keskenerainen) {
            sendAssessmentNotification(suoritusarviointi, isNewArviointi)
        }
        return result
    }

    private fun sendAssessmentNotification(suoritusarviointi: Suoritusarviointi, isNewArviointi: Boolean) {
        val templateName = if (isNewArviointi) {
            "arviointiAnnettuEmail"
        } else {
            "arviointiaMuokattuEmail"
        }
        val titleKey = if (isNewArviointi) {
            "email.arviointiannettu.title"
        } else {
            "email.arviointiamuokattu.title"
        }

        mailService.sendEmailFromTemplate(
            kayttajaRepository.findById(suoritusarviointi.tyoskentelyjakso?.opintooikeus?.erikoistuvaLaakari?.kayttaja?.id.required())
                .get().user.required(),
            templateName = templateName,
            titleKey = titleKey,
            properties = mapOf(Pair(MailProperty.ID, suoritusarviointi.id.required().toString()))
        )
    }

    private fun sanitizeAssessmentText(html: String?): String? =
        RichTextHtmlSanitizer.sanitize(html)?.takeIf(RichTextHtmlSanitizer::hasText)

    private fun emptyAssessmentText() = BadRequestAlertException(
        "Sanallinen arviointi on pakollinen.",
        "suoritusarviointi",
        "dataillegal.sanallinen-arviointi-pakollinen"
    )

    private fun validatePdfText(
        suoritusarviointiDTO: SuoritusarviointiDTO,
        fields: List<Pair<String, String?>>,
        htmlFields: List<Pair<String, String?>> = emptyList()
    ) {
        pdfTextFieldValidator.validate(
            fields = fields,
            htmlFields = htmlFields,
            pdfSource = "suoritusarviointi",
            sourceId = suoritusarviointiDTO.id,
            sourceDate = suoritusarviointiDTO.tapahtumanAjankohta
        )
    }

    private fun validateKouluttajanPdfText(
        suoritusarviointiDTO: SuoritusarviointiDTO,
        newAsiakirjat: Set<AsiakirjaDTO>,
        sanallinenArviointi: String?
    ) {
        validatePdfText(
            suoritusarviointiDTO,
            fields = listOf("arviointi-perustuu-muu" to suoritusarviointiDTO.muuPeruste) +
                newAsiakirjat.map { "liitetiedoston-nimi" to it.nimi },
            htmlFields = listOf("sanallinen-kokonaisarviointi" to sanallinenArviointi)
        )
        suoritusarviointiDTO.arviointityokaluVastaukset.forEach { vastaus ->
            if (!vastaus.tekstiVastaus.isNullOrBlank()) {
                val kysymys = vastaus.arviointityokaluKysymysId?.let {
                    arviointityokaluKysymysRepository.findByIdOrNull(it)
                }
                validatePdfText(
                    suoritusarviointiDTO,
                    listOf((kysymys?.otsikko ?: "arviointityokalu") to vastaus.tekstiVastaus)
                )
            }
        }
    }

    @Transactional(readOnly = true)
    override fun findAllByTyoskentelyjaksoOpintooikeusId(
        opintooikeusId: Long
    ): List<SuoritusarviointiDTO> {
        return suoritusarviointiRepository.findAllByTyoskentelyjaksoOpintooikeusId(
            opintooikeusId
        ).map(suoritusarviointiMapper::toDto)
    }

    @Transactional(readOnly = true)
    override fun findOneByIdAndTyoskentelyjaksoOpintooikeusId(
        id: Long,
        opintooikeusId: Long
    ): Optional<SuoritusarviointiDTO> {
        return suoritusarviointiRepository.findOneByIdAndTyoskentelyjaksoOpintooikeusId(
            id,
            opintooikeusId
        ).map(suoritusarviointiMapper::toDto)
    }

    @Transactional(readOnly = true)
    override fun findAsiakirjaBySuoritusarviointiIdAndTyoskentelyjaksoOpintooikeusId(
        id: Long,
        opintooikeusId: Long,
        asiakirjaId: Long
    ): AsiakirjaDTO? {
        asiakirjaRepository.findOneByIdAndOpintooikeusIdAndArviointiId(
            asiakirjaId,
            opintooikeusId,
            id
        )?.let {
            return AsiakirjaDTO(
                id = it.id,
                nimi = it.nimi,
                tyyppi = it.tyyppi,
                asiakirjaData = AsiakirjaDataDTO(fileInputStream = ByteArrayInputStream(it.asiakirjaData?.data))
            )
        }
        return null
    }

    @Transactional(readOnly = true)
    override fun findOneByIdAndArvioinninAntajauserId(
        id: Long,
        userId: String
    ): Optional<SuoritusarviointiDTO> {
        return suoritusarviointiRepository.findOneByIdAndArvioinninAntajaUserId(id, userId)
            .map(suoritusarviointiMapper::toDto)
    }

    @Transactional(readOnly = true)
    override fun findAsiakirjaBySuoritusarviointiIdAndArvioinninAntajauserId(
        id: Long,
        userId: String,
        asiakirjaId: Long
    ): AsiakirjaDTO? {
        asiakirjaRepository.findOneByIdAndArviointiIdAndArviointiArvioinninAntajaUserId(
            asiakirjaId,
            id,
            userId
        )?.let {
            return AsiakirjaDTO(
                id = it.id,
                nimi = it.nimi,
                tyyppi = it.tyyppi,
                asiakirjaData = AsiakirjaDataDTO(fileInputStream = ByteArrayInputStream(it.asiakirjaData?.data))
            )
        }
        return null
    }

    @Transactional(readOnly = true)
    override fun findForSeurantajakso(
        opintooikeusId: Long,
        alkamispaiva: LocalDate,
        paattymispaiva: LocalDate
    ): List<SuoritusarviointiDTO> {
        return suoritusarviointiRepository.findForSeurantajakso(
            opintooikeusId,
            alkamispaiva,
            paattymispaiva
        ).map(suoritusarviointiMapper::toDto)
    }

    override fun delete(id: Long, opintooikeusId: Long) {
        suoritusarviointiRepository.findOneByIdAndTyoskentelyjaksoOpintooikeusId(id, opintooikeusId)
            .ifPresent {
                if (it.arviointiAika == null && !it.lukittu) {
                    suoritusarviointiRepository.deleteById(id)
                }
            }
    }

    override fun findAvoimetByKouluttajaOrVastuuhenkiloUserId(userId: String): List<SuoritusarviointiDTO> {
        return suoritusarviointiRepository.findAllByArvioinninAntajaUserIdAndArviointiAikaNull(
            userId
        )
            .map(suoritusarviointiMapper::toDto)
    }

    override fun existsByArvioitavaKokonaisuusId(arvioitavaKokonaisuusId: Long): Boolean {
        return suoritusarviointiRepository.existsByArvioitavatKokonaisuudetArvioitavaKokonaisuusId(
            arvioitavaKokonaisuusId
        )
    }

    private fun mapAsiakirjat(
        suoritusarviointi: Suoritusarviointi,
        newAsiakirjat: Set<AsiakirjaDTO>,
        deletedAsiakirjaIds: Set<Int>?,
        itsearviointi: Boolean
    ): Suoritusarviointi {
        newAsiakirjat.let {
            val asiakirjaEntities = it.map { asiakirjaDTO ->
                asiakirjaMapper.toEntity(asiakirjaDTO).apply {
                    this.lisattypvm = LocalDateTime.now(clock)
                    this.opintooikeus = suoritusarviointi.tyoskentelyjakso?.opintooikeus
                    if (itsearviointi) {
                        this.itsearviointi = suoritusarviointi
                    } else {
                        this.arviointi = suoritusarviointi
                    }
                    this.asiakirjaData?.data =
                        asiakirjaDTO.asiakirjaData?.fileInputStream?.readAllBytes()
                }
            }

            if (itsearviointi) {
                suoritusarviointi.itsearviointiAsiakirjat.addAll(asiakirjaEntities)
            } else {
                suoritusarviointi.arviointiAsiakirjat.addAll(asiakirjaEntities)
            }
        }

        deletedAsiakirjaIds?.map { x -> x.toLong() }?.let {
            if (itsearviointi) {
                suoritusarviointi.itsearviointiAsiakirjat.removeIf { asiakirja ->
                    asiakirja.id in it
                }
            } else {
                suoritusarviointi.arviointiAsiakirjat.removeIf { asiakirja ->
                    asiakirja.id in it
                }
            }
        }

        return suoritusarviointi
    }
}
