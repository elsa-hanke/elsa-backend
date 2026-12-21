package fi.elsapalvelu.elsa.service.impl.koejakso

import fi.elsapalvelu.elsa.required

import java.time.Clock
import java.time.LocalDate
import fi.elsapalvelu.elsa.domain.koejakso.KoejaksonKoulutussopimus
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
import fi.elsapalvelu.elsa.domain.perustiedot.VastuuhenkilonTehtavatyyppiEnum.*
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
import fi.elsapalvelu.elsa.service.arkistointi.koejakso.KoejaksoArkistointiService
import fi.elsapalvelu.elsa.service.mail.TransactionalMailService
import fi.elsapalvelu.elsa.service.dto.koejakso.KoejaksonKoulutussopimusDTO
import fi.elsapalvelu.elsa.service.dto.arkistointi.CaseType
import fi.elsapalvelu.elsa.service.mapper.koejakso.KoejaksonKoulutussopimusMapper
import fi.elsapalvelu.elsa.web.rest.errors.BadRequestAlertException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.MediaType
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.thymeleaf.context.Context
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.*
import jakarta.persistence.EntityNotFoundException
import org.slf4j.Logger
import org.slf4j.LoggerFactory

private const val ENTITY_KOEJAKSON_SOPIMUS = "koejakson_koulutussopimus"

@Service
@Transactional
class KoejaksonKoulutussopimusServiceImpl(
    private val koejaksonKoulutussopimusMapper: KoejaksonKoulutussopimusMapper,
    private val koejaksonKoulutussopimusRepository: KoejaksonKoulutussopimusRepository,
    private val mailService: TransactionalMailService,
    private val kayttajaRepository: KayttajaRepository,
    private val opintooikeusRepository: OpintooikeusRepository,
    private val userRepository: UserRepository,
    private val asiakirjaRepository: AsiakirjaRepository,
    private val kouluttajavaltuutusService: KouluttajavaltuutusService,
    private val pdfService: PdfService,
    private val opintooikeusService: OpintooikeusService,
    private val arkistointiService: KoejaksoArkistointiService,
    private val koulutussopimusPdfTextValidator: KoulutussopimusPdfTextValidator,
    private val clock: Clock,
    private val logger: Logger = LoggerFactory.getLogger(KoejaksonKoulutussopimusServiceImpl::class.java)
) : KoejaksonKoulutussopimusService {

    override fun create(
        koejaksonKoulutussopimusDTO: KoejaksonKoulutussopimusDTO,
        opintooikeusId: Long
    ): KoejaksonKoulutussopimusDTO? {
        return opintooikeusRepository.findByIdOrNull(opintooikeusId)?.let {
            koulutussopimusPdfTextValidator.validateErikoistujanKentat(koejaksonKoulutussopimusDTO)
            var koulutussopimus =
                koejaksonKoulutussopimusMapper.toEntity(koejaksonKoulutussopimusDTO)
            koulutussopimus.opintooikeus = it
            koulutussopimus.koulutuspaikat?.forEach { paikka ->
                paikka.koulutussopimus = koulutussopimus
                if (paikka.koulutussopimusOmanYliopistonKanssa == true) {
                    paikka.yliopisto = null
                }
            }
            koulutussopimus.kouluttajat?.forEach { kouluttaja -> kouluttaja.koulutussopimus = koulutussopimus }
            if (koulutussopimus.lahetetty) koulutussopimus.erikoistuvanAllekirjoitusaika =
                LocalDate.now(clock)
            koulutussopimus.korjausehdotus = null
            koulutussopimus.vastuuhenkilonKorjausehdotus = null
            koulutussopimus.vastuuhenkilo =
                kayttajaRepository.findOneByAuthoritiesYliopistoErikoisalaAndVastuuhenkilonTehtavatyyppi(
                    listOf(VASTUUHENKILO),
                    koulutussopimus.opintooikeus?.yliopisto?.id,
                    koulutussopimus.opintooikeus?.erikoisala?.id,
                    KOEJAKSOSOPIMUSTEN_JA_KOEJAKSOJEN_HYVAKSYMINEN
                )
            koulutussopimus = koejaksonKoulutussopimusRepository.save(koulutussopimus)

            it.erikoistuvaLaakari?.kayttaja?.user?.let { user ->
                user.email = koejaksonKoulutussopimusDTO.erikoistuvanSahkoposti
                user.phoneNumber = koejaksonKoulutussopimusDTO.erikoistuvanPuhelinnumero
                userRepository.save(user)
            }

            // Sähköposti kouluttajille lähetetystä sopimuksesta
            if (koulutussopimus.lahetetty) {
                koulutussopimus.kouluttajat?.forEach { kouluttaja ->
                    kouluttajavaltuutusService.lisaaValtuutus(
                        it.erikoistuvaLaakari?.kayttaja?.user?.id.required(),
                        kouluttaja.kouluttaja?.id.required()
                    )
                    mailService.sendEmailFromTemplate(
                        kayttajaRepository.findById(kouluttaja.kouluttaja?.id.required()).get().user.required(),
                        templateName = "koulutussopimusKouluttajalle.html",
                        titleKey = "email.koulutussopimuskouluttajalle.title",
                        properties = mapOf(Pair(MailProperty.ID, koulutussopimus.id.required().toString()))
                    )
                }
            }

            koejaksonKoulutussopimusMapper.toDto(koulutussopimus)
        }
    }

    @Transactional(rollbackFor = [Exception::class])
    override fun update(
        koulutussopimusDTO: KoejaksonKoulutussopimusDTO,
        kayttajaId: String,
        rooli: KoejaksonKasittelurooli
    ): KoejaksonKoulutussopimusDTO {
        var koulutussopimus = loadForUpdate(koulutussopimusDTO.id.required())
        val onSopimuksenErikoistuja = rooli == KoejaksonKasittelurooli.ERIKOISTUVA &&
            koulutussopimus.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.id == kayttajaId
        val kouluttajat = if (rooli == KoejaksonKasittelurooli.KOULUTTAJA) {
            koulutussopimus.kouluttajat.orEmpty().filter { it.kouluttaja?.user?.id == kayttajaId }
        } else emptyList()
        val vastuuhenkilo = if (rooli == KoejaksonKasittelurooli.VASTUUHENKILO) {
            haeSopimuksenVastuuhenkilo(koulutussopimus)?.takeIf { it.user?.id == kayttajaId }
        } else null
        if (!onSopimuksenErikoistuja && kouluttajat.isEmpty() && vastuuhenkilo == null) {
            throw AccessDeniedException("Ei oikeutta muokata koulutussopimusta.")
        }

        validoiSopimuksenPaivitys(koulutussopimus, koulutussopimusDTO, onSopimuksenErikoistuja, kouluttajat, vastuuhenkilo != null, kayttajaId)
        val updatedKoulutussopimus = koejaksonKoulutussopimusMapper.toEntity(koulutussopimusDTO)

        if (onSopimuksenErikoistuja) {
            koulutussopimus = handleErikoistuva(koulutussopimus, updatedKoulutussopimus)
            koulutussopimus.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.let { user ->
                user.email = koulutussopimusDTO.erikoistuvanSahkoposti
                user.phoneNumber = koulutussopimusDTO.erikoistuvanPuhelinnumero
                userRepository.save(user)
            }
        }

        kouluttajat.forEach {
            koulutussopimus = handleKouluttaja(koulutussopimus, it, updatedKoulutussopimus)
            updateKouluttajaContact(it, koulutussopimusDTO, kayttajaId)
        }

        if (vastuuhenkilo != null) {
            koulutussopimus = handleVastuuhenkilo(
                koulutussopimus, updatedKoulutussopimus, vastuuhenkilo, koulutussopimusDTO, kayttajaId
            )
        }

        koulutussopimus = koejaksonKoulutussopimusRepository.save(koulutussopimus)
        logger.info("Kasitelty kouluttaja paivitys kantaan KoejaksonKoulutussopimus id: ${koulutussopimus.id}, userId: $kayttajaId")

        val dto = koejaksonKoulutussopimusMapper.toDto(koulutussopimus)
        if (vastuuhenkilo != null && dto.vastuuhenkilo?.sopimusHyvaksytty == true) {
            logger.info("Kasitellaan sopimus hyvaksytty KoejaksonKoulutussopimus id: ${koulutussopimus.id}, userId: $kayttajaId")
            val asiakirja = luoPdf(dto, koulutussopimus)
            logger.info("Luotu koulutussopimuksesta pdf [asiakirjaId={}]", asiakirja.id)
            arkistointiService.archive(koulutussopimus, asiakirja)
        }
        if (vastuuhenkilo != null) {
            ilmoitaVastuuhenkilonKasittelysta(koulutussopimus)
        }
        return dto
    }

    private fun validoiSopimuksenPaivitys(
        koulutussopimus: KoejaksonKoulutussopimus,
        lomake: KoejaksonKoulutussopimusDTO,
        onSopimuksenErikoistuja: Boolean,
        kouluttajat: List<KoulutussopimuksenKouluttaja>,
        onSopimuksenVastuuhenkilo: Boolean,
        kayttajaId: String
    ) {
        if (koulutussopimus.vastuuhenkiloHyvaksynyt && (!onSopimuksenVastuuhenkilo || !lomake.korjausehdotus.isNullOrBlank())) {
            throw BadRequestAlertException(
                "Hyväksyttyä sopimusta ei saa muokata.", ENTITY_KOEJAKSON_SOPIMUS,
                "dataillegal.hyvaksyttya-sopimusta-ei-saa-muokata"
            )
        }
        if (onSopimuksenErikoistuja) {
            tarkistaSopimuksenRivienTunnisteet(koulutussopimus, lomake)
            koulutussopimusPdfTextValidator.validateErikoistujanKentat(lomake)
        }
        kouluttajat.forEach {
            koulutussopimusPdfTextValidator.validateKouluttajanKentat(lomake, it.id, kayttajaId)
        }
        if (onSopimuksenVastuuhenkilo) {
            if (arkistointiService.isAsyncEnabled(koulutussopimus.opintooikeus?.yliopisto?.nimi.required(), CaseType.SOPIMUS)) {
                validatePreviousApprovals(koulutussopimus)
            }
            koulutussopimusPdfTextValidator.validateVastuuhenkilonKentat(lomake)
        }
    }

    private fun tarkistaSopimuksenRivienTunnisteet(sopimus: KoejaksonKoulutussopimus, lomake: KoejaksonKoulutussopimusDTO) {
        val kouluttajienTunnisteet = sopimus.kouluttajat.orEmpty().mapNotNull { it.id }.toSet()
        val koulutuspaikkojenTunnisteet = sopimus.koulutuspaikat.orEmpty().mapNotNull { it.id }.toSet()
        if (lomake.kouluttajat.orEmpty().mapNotNull { it.id }.any { it !in kouluttajienTunnisteet } ||
            lomake.koulutuspaikat.orEmpty().mapNotNull { it.id }.any { it !in koulutuspaikkojenTunnisteet }
        ) {
            throw AccessDeniedException("Kouluttaja tai koulutuspaikka ei kuulu koulutussopimukseen.")
        }
    }

    private fun loadForUpdate(id: Long): KoejaksonKoulutussopimus {
        val university = koejaksonKoulutussopimusRepository.findUniversityById(id)
        if (university == null || !arkistointiService.isAsyncEnabled(university, CaseType.SOPIMUS)) {
            return koejaksonKoulutussopimusRepository.findById(id)
                .orElseThrow { EntityNotFoundException("Koulutussopimusta ei löydy") }
        }
        val sopimus = koejaksonKoulutussopimusRepository.findByIdForUpdate(id)
            ?: throw EntityNotFoundException("Koulutussopimusta ei löydy")
        if (sopimus.vastuuhenkiloHyvaksynyt) {
            throw BadRequestAlertException(
                "Hyväksyttyä sopimusta ei saa muokata.", ENTITY_KOEJAKSON_SOPIMUS,
                "dataillegal.hyvaksyttya-sopimusta-ei-saa-muokata"
            )
        }
        return sopimus
    }

    private fun validatePreviousApprovals(sopimus: KoejaksonKoulutussopimus) {
        if (!sopimus.lahetetty || sopimus.kouluttajat?.any { !it.sopimusHyvaksytty } == true) {
            throw BadRequestAlertException(
                "Sopimuksen aikaisemmat hyväksynnät puuttuvat.", ENTITY_KOEJAKSON_SOPIMUS,
                "dataillegal.sopimuksen-aiemmat-hyvaksynnat-puuttuvat"
            )
        }
    }

    private fun updateKouluttajaContact(
        kouluttajaEntity: KoulutussopimuksenKouluttaja,
        koulutussopimusDTO: KoejaksonKoulutussopimusDTO,
        userId: String
    ) {
        val kayttaja = kouluttajaEntity.kouluttaja.required()
        val user = kouluttajaEntity.kouluttaja?.user.required()
        val kouluttaja = koulutussopimusDTO.kouluttajat?.first { kouluttajaDTO ->
            kouluttajaDTO.kayttajaUserId == userId
        }
        user.phoneNumber = kouluttaja?.puhelin
        user.email = kouluttaja?.sahkoposti?.lowercase()
        kayttaja.nimike = kouluttaja?.nimike
        userRepository.save(user)
        kayttajaRepository.save(kayttaja)
    }

    private fun handleErikoistuva(
        koulutussopimus: KoejaksonKoulutussopimus,
        updated: KoejaksonKoulutussopimus
    ): KoejaksonKoulutussopimus {
        koulutussopimus.apply {
            koejaksonAlkamispaiva = updated.koejaksonAlkamispaiva
            lahetetty = updated.lahetetty
        }
        koulutussopimus.kouluttajat?.clear()
        updated.kouluttajat?.let { koulutussopimus.kouluttajat?.addAll(it) }
        koulutussopimus.kouluttajat?.forEach { it.koulutussopimus = koulutussopimus }
        koulutussopimus.koulutuspaikat?.clear()
        updated.koulutuspaikat?.let { koulutussopimus.koulutuspaikat?.addAll(it) }
        koulutussopimus.koulutuspaikat?.forEach {
            it.koulutussopimus = koulutussopimus
            if (it.koulutussopimusOmanYliopistonKanssa == true) {
                it.yliopisto = null
            }
        }

        if (updated.lahetetty) {
            koulutussopimus.korjausehdotus = null
            koulutussopimus.erikoistuvanAllekirjoitusaika = LocalDate.now(clock)
        }

        val result = koejaksonKoulutussopimusRepository.save(koulutussopimus)

        // Sähköposti kouluttajille lähetetystä sopimuksesta
        if (updated.lahetetty) {
            result.kouluttajat?.forEach {
                kouluttajavaltuutusService.lisaaValtuutus(
                    koulutussopimus.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.id.required(),
                    it.kouluttaja?.id.required()
                )
                mailService.sendEmailFromTemplate(
                    kayttajaRepository.findById(it.kouluttaja?.id.required()).get().user.required(),
                    templateName = "koulutussopimusKouluttajalle.html",
                    titleKey = "email.koulutussopimuskouluttajalle.title",
                    properties = mapOf(Pair(MailProperty.ID, result.id.required().toString()))
                )
            }
        }

        return result
    }

    private fun handleKouluttaja(koulutussopimus: KoejaksonKoulutussopimus, kouluttaja: KoulutussopimuksenKouluttaja, updated: KoejaksonKoulutussopimus
    ): KoejaksonKoulutussopimus {
        val updatedKouluttaja = updated.kouluttajat?.first { k -> k.id == kouluttaja.id }
        kouluttaja.toimipaikka = updatedKouluttaja?.toimipaikka
        kouluttaja.lahiosoite = updatedKouluttaja?.lahiosoite
        kouluttaja.postitoimipaikka = updatedKouluttaja?.postitoimipaikka

        // Hyväksytty
        if (updated.korjausehdotus.isNullOrBlank()) {
            kouluttaja.sopimusHyvaksytty = true
            kouluttaja.kuittausaika = LocalDate.now(clock)

            if (koulutussopimus.kouluttajat?.all { it.sopimusHyvaksytty } == true) {
                koulutussopimus.vastuuhenkilonKorjausehdotus = null
            }
        }
        // Palautettu korjattavaksi
        else {
            koulutussopimus.korjausehdotus = updated.korjausehdotus
            koulutussopimus.lahetetty = false
            koulutussopimus.erikoistuvanAllekirjoitusaika = null

            koulutussopimus.kouluttajat?.forEach {
                it.sopimusHyvaksytty = false
                it.kuittausaika = null
            }
        }

        val result = koejaksonKoulutussopimusRepository.save(koulutussopimus)

        // Sähköposti vastuuhenkilölle hyväksytystä sopimuksesta
        if (result.kouluttajat?.all { it.sopimusHyvaksytty } == true) {
            val vastuuhenkilo = haeSopimuksenVastuuhenkilo(koulutussopimus)
            vastuuhenkilo?.user?.let {
                mailService.sendEmailFromTemplate(it, templateName = "koulutussopimusVastuuhenkilolle.html", titleKey = "email.koulutussopimusvastuuhenkilolle.title",
                    properties = mapOf(Pair(MailProperty.ID, result.id.required().toString())))
            }
        }

        // Sähköposti erikoistuvalle ja toiselle kouluttajalle palautetusta sopimuksesta
        else if (result.korjausehdotus != null) {
            val erikoistuvaLaakari = kayttajaRepository.findById(result.opintooikeus?.erikoistuvaLaakari?.kayttaja?.id.required()).get().user.required()
            mailService.sendEmailFromTemplate(
                erikoistuvaLaakari,
                templateName = "koulutussopimusPalautettu.html",
                titleKey = "email.koulutussopimuspalautettu.title",
                properties = mapOf(Pair(MailProperty.ID, result.id.required().toString()))
            )

            result.kouluttajat?.forEach {
                if (it.id != kouluttaja.id) {
                    mailService.sendEmailFromTemplate(
                        kayttajaRepository.findById(it.kouluttaja?.id.required()).get().user.required(),
                        templateName = "koulutussopimusPalautettuKouluttaja.html",
                        titleKey = "email.koulutussopimuspalautettu.title",
                        properties = mapOf(Pair(MailProperty.NAME, erikoistuvaLaakari.getName()), Pair(MailProperty.TEXT, result.korjausehdotus.required()))
                    )
                }
            }
        }

        return result
    }

    private fun handleVastuuhenkilo(
        koulutussopimus: KoejaksonKoulutussopimus,
        updated: KoejaksonKoulutussopimus,
        vastuuhenkilo: Kayttaja,
        koulutussopimusDTO: KoejaksonKoulutussopimusDTO,
        userId: String
    ): KoejaksonKoulutussopimus {
        logger.info("Kasitellaan vastuuhenkilo paivitys  KoejaksonKoulutussopimus id: ${koulutussopimus.id}, userId: $userId")
        // Hyväksytty
        if (updated.korjausehdotus.isNullOrBlank()) {
            koulutussopimus.vastuuhenkiloHyvaksynyt = true
            koulutussopimus.vastuuhenkilonKuittausaika = LocalDate.now(clock)
            koulutussopimus.vastuuhenkilo = vastuuhenkilo
        }
        // Palautettu korjattavaksi
        else {
            koulutussopimus.vastuuhenkilonKorjausehdotus = updated.korjausehdotus
            koulutussopimus.lahetetty = false
            koulutussopimus.erikoistuvanAllekirjoitusaika = null

            koulutussopimus.kouluttajat?.forEach {
                it.sopimusHyvaksytty = false
                it.kuittausaika = null
            }
        }

        val result = koejaksonKoulutussopimusRepository.save(koulutussopimus)
        logger.info("Kasitelty vastuuhenkilo paivitys KoejaksonKoulutussopimus id: ${result.id}, userId: $userId")

        result.vastuuhenkilo?.user?.let {
            it.phoneNumber = koulutussopimusDTO.vastuuhenkilo?.puhelin
            it.email = koulutussopimusDTO.vastuuhenkilo?.sahkoposti
            logger.info("Kasitellaan vastuuhenkilo paivitys  KoejaksonKoulutussopimus id: ${result.id}, userId: $userId")
            userRepository.save(it)
            logger.info("Kasitelty vastuuhenkilo paivitys KoejaksonKoulutussopimus id: ${result.id}, userId: $userId")
        }

        return result
    }

    private fun ilmoitaVastuuhenkilonKasittelysta(result: KoejaksonKoulutussopimus) {
        // Sähköposti erikoistujalle hyväksytystä sopimuksesta
        if (result.vastuuhenkiloHyvaksynyt) {
            val erikoistuvaLaakari =
                kayttajaRepository.findById(result.opintooikeus?.erikoistuvaLaakari?.kayttaja?.id.required())
                    .get().user.required()
            mailService.sendEmailFromTemplate(
                erikoistuvaLaakari,
                templateName = "koulutussopimusHyvaksytty.html",
                titleKey = "email.koulutussopimushyvaksytty.title",
                properties = mapOf(Pair(MailProperty.ID, result.id.required().toString()))
            )
        }
        // Sähköposti erikoistujalle ja kouluttajille palautetusta sopimuksesta
        else {
            val erikoistuvaLaakari =
                kayttajaRepository.findById(result.opintooikeus?.erikoistuvaLaakari?.kayttaja?.id.required())
                    .get().user.required()
            mailService.sendEmailFromTemplate(
                erikoistuvaLaakari,
                templateName = "koulutussopimusPalautettu.html",
                titleKey = "email.koulutussopimuspalautettu.title",
                properties = mapOf(Pair(MailProperty.ID, result.id.required().toString()))
            )

            result.kouluttajat?.forEach {
                mailService.sendEmailFromTemplate(
                    kayttajaRepository.findById(it.kouluttaja?.id.required()).get().user.required(),
                    templateName = "koulutussopimusPalautettuKouluttaja.html",
                    titleKey = "email.koulutussopimuspalautettu.title",
                    properties = mapOf(
                        Pair(MailProperty.NAME, erikoistuvaLaakari.getName()),
                        Pair(MailProperty.TEXT, result.vastuuhenkilonKorjausehdotus.required())
                    )
                )
            }
        }
    }

    @Transactional(readOnly = true)
    override fun findOne(id: Long): Optional<KoejaksonKoulutussopimusDTO> {
        return koejaksonKoulutussopimusRepository.findById(id)
            .map(koejaksonKoulutussopimusMapper::toDto)
    }

    @Transactional(readOnly = true)
    override fun findByOpintooikeusId(opintooikeusId: Long): Optional<KoejaksonKoulutussopimusDTO> {
        val koulutussopimus =
            koejaksonKoulutussopimusRepository.findByOpintooikeusId(opintooikeusId)
        return koulutussopimus.map(koejaksonKoulutussopimusMapper::toDto)
    }

    @Transactional(readOnly = true)
    override fun findOneByIdAndKouluttajaKayttajaUserId(
        id: Long,
        userId: String
    ): Optional<KoejaksonKoulutussopimusDTO> {
        val koulutussopimus =
            koejaksonKoulutussopimusRepository.findOneByIdAndKouluttajatKouluttajaUserId(
                id,
                userId
            )

        if (koulutussopimus.isEmpty) return Optional.empty()
        val koulutussopimusDTO = koulutussopimus.map(koejaksonKoulutussopimusMapper::toDto)
        val currentKayttaja = kayttajaRepository.findOneByUserId(userId).get()
        val currentKoulutussopimuksenKouluttaja = if (koulutussopimusDTO.isPresent)
            koulutussopimusDTO.get().kouluttajat?.find {
                it.kayttajaId == currentKayttaja.id
            } else null
        if (currentKoulutussopimuksenKouluttaja?.sahkoposti.isNullOrEmpty()) {
            currentKoulutussopimuksenKouluttaja?.sahkoposti = currentKayttaja.user?.email
        }
        return koulutussopimusDTO
    }

    @Transactional(readOnly = true)
    override fun findOneByIdAndVastuuhenkiloKayttajaUserId(
        id: Long,
        userId: String
    ): Optional<KoejaksonKoulutussopimusDTO> {
        val koulutussopimus = koejaksonKoulutussopimusRepository.findById(id).orElse(null)
            ?: return Optional.empty()
        if (haeSopimuksenVastuuhenkilo(koulutussopimus)?.user?.id == userId) {
            return Optional.of(koulutussopimus).map(koejaksonKoulutussopimusMapper::toDto)
        }
        return Optional.empty()
    }

    private fun haeSopimuksenVastuuhenkilo(koulutussopimus: KoejaksonKoulutussopimus): Kayttaja? =
        kayttajaRepository.findOneByAuthoritiesYliopistoErikoisalaAndVastuuhenkilonTehtavatyyppi(
            listOf(VASTUUHENKILO),
            koulutussopimus.opintooikeus?.yliopisto?.id,
            koulutussopimus.opintooikeus?.erikoisala?.id,
            KOEJAKSOSOPIMUSTEN_JA_KOEJAKSOJEN_HYVAKSYMINEN
        )

    override fun delete(id: Long, userId: String) {
        val opintooikeusId =
            opintooikeusService.findOneIdByKaytossaAndErikoistuvaLaakariKayttajaUserId(userId)
        koejaksonKoulutussopimusRepository.findByIdOrNull(id)?.let { koejaksonKoulutussopimus ->
            if (koejaksonKoulutussopimus.opintooikeus?.id == opintooikeusId) {

                koejaksonKoulutussopimusRepository.deleteById(id)

            } else {
                throw BadRequestAlertException(
                    "Koejakson koulutussopimuksen opinto-oikeus ei täsmää kutsun tehneen käyttäjän opinto-oikeutta",
                    ENTITY_KOEJAKSON_SOPIMUS, "",
                )
            }
        }
    }

    private fun luoPdf(
        koulutussopimusDTO: KoejaksonKoulutussopimusDTO,
        koulutussopimus: KoejaksonKoulutussopimus
    ): Asiakirja {
        val locale = Locale.forLanguageTag("fi")
        val context = Context(locale).apply {
            setVariable("sopimus", koulutussopimusDTO)
        }
        val outputStream = ByteArrayOutputStream()
        pdfService.luoPdf("pdf/koulutussopimus.html", context, outputStream)
        val paivamaaratunniste = LocalDate.now(clock).format(DateTimeFormatter.ofPattern("yyyyMMdd"))

        return asiakirjaRepository.save(
            Asiakirja(
                opintooikeus = koulutussopimus.opintooikeus,
                nimi = "koejakson_koulutussopimus_${paivamaaratunniste}.pdf",
                tyyppi = MediaType.APPLICATION_PDF_VALUE,
                lisattypvm = LocalDateTime.now(clock),
                asiakirjaData = AsiakirjaData(data = outputStream.toByteArray())
            )
        )
    }

}
