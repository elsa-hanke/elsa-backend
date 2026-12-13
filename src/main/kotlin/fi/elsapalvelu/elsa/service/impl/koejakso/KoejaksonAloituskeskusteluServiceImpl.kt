package fi.elsapalvelu.elsa.service.impl.koejakso

import fi.elsapalvelu.elsa.required

import java.time.Clock
import java.time.LocalDate
import fi.elsapalvelu.elsa.domain.koejakso.KoejaksonAloituskeskustelu
import fi.elsapalvelu.elsa.domain.perustiedot.VastuuhenkilonTehtavatyyppiEnum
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
import fi.elsapalvelu.elsa.service.dto.koejakso.KoejaksonAloituskeskusteluDTO
import fi.elsapalvelu.elsa.service.mapper.koejakso.KoejaksonAloituskeskusteluMapper
import fi.elsapalvelu.elsa.web.rest.errors.BadRequestAlertException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.*
import jakarta.persistence.EntityNotFoundException

private const val ENTITY_KOEJAKSON_ALOITUSKESKUSTELU = "koejakson_aloituskeskustelu"

@Service
@Transactional
class KoejaksonAloituskeskusteluServiceImpl(
    private val koejaksonAloituskeskusteluRepository: KoejaksonAloituskeskusteluRepository,
    private val koejaksonAloituskeskusteluMapper: KoejaksonAloituskeskusteluMapper,
    private val mailService: MailService,
    private val kayttajaRepository: KayttajaRepository,
    private val opintooikeusRepository: OpintooikeusRepository,
    private val userRepository: UserRepository,
    private val kouluttajavaltuutusService: KouluttajavaltuutusService,
    private val opintooikeusService: OpintooikeusService,
    private val pdfTextFieldValidator: PdfTextFieldValidator,
    private val clock: Clock
) : KoejaksonAloituskeskusteluService {

    override fun create(
        koejaksonAloituskeskusteluDTO: KoejaksonAloituskeskusteluDTO,
        opintooikeusId: Long
    ): KoejaksonAloituskeskusteluDTO? {
        return opintooikeusRepository.findByIdOrNull(opintooikeusId)?.let {
            var aloituskeskustelu =
                koejaksonAloituskeskusteluMapper.toEntity(koejaksonAloituskeskusteluDTO)
            sanitizeAndValidateText(aloituskeskustelu)
            aloituskeskustelu.opintooikeus = it
            if (koejaksonAloituskeskusteluDTO.lahetetty == true) aloituskeskustelu.erikoistuvanKuittausaika =
                LocalDate.now(clock)
            aloituskeskustelu.korjausehdotus = null
            aloituskeskustelu = koejaksonAloituskeskusteluRepository.save(aloituskeskustelu)

            it.erikoistuvaLaakari?.kayttaja?.user?.let { user ->
                user.email = koejaksonAloituskeskusteluDTO.erikoistuvanSahkoposti
                userRepository.save(user)
            }

            if (aloituskeskustelu.lahetetty) {
                lisaaValtuutukset(aloituskeskustelu)

                // Sähköposti kouluttajalle lähetetystä aloituskeskustelusta
                mailService.sendEmailFromTemplate(
                    kayttajaRepository.findById(aloituskeskustelu.lahikouluttaja?.id.required())
                        .get().user.required(),
                    templateName = "aloituskeskusteluKouluttajalle.html",
                    titleKey = "email.aloituskeskustelukouluttajalle.title",
                    properties = mapOf(Pair(MailProperty.ID, aloituskeskustelu.id.required().toString()))
                )
            }

            koejaksonAloituskeskusteluMapper.toDto(aloituskeskustelu)
        }
    }

    override fun update(
        koejaksonAloituskeskusteluDTO: KoejaksonAloituskeskusteluDTO,
        kayttajaId: String,
        erikoistuvanMuokkaus: Boolean
    ): KoejaksonAloituskeskusteluDTO {
        var aloituskeskustelu =
            koejaksonAloituskeskusteluRepository.findById(koejaksonAloituskeskusteluDTO.id.required())
                .orElseThrow { EntityNotFoundException("Aloituskeskustelua ei löydy") }

        val onErikoistuja = erikoistuvanMuokkaus &&
            aloituskeskustelu.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.id == kayttajaId
        val onLahikouluttaja = !erikoistuvanMuokkaus && aloituskeskustelu.lahikouluttaja?.user?.id == kayttajaId
        val onLahiesimies = !erikoistuvanMuokkaus && aloituskeskustelu.lahiesimies?.user?.id == kayttajaId
        if (!onErikoistuja && !onLahikouluttaja && !onLahiesimies) {
            throw AccessDeniedException("Ei oikeutta muokata aloituskeskustelua.")
        }

        val updatedAloituskeskustelu =
            koejaksonAloituskeskusteluMapper.toEntity(koejaksonAloituskeskusteluDTO)

        if (onErikoistuja) {
            aloituskeskustelu = handleErikoistuva(aloituskeskustelu, updatedAloituskeskustelu)

            aloituskeskustelu.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.let {
                it.email = koejaksonAloituskeskusteluDTO.erikoistuvanSahkoposti
                userRepository.save(it)
            }
        }

        if (onLahikouluttaja && !aloituskeskustelu.lahiesimiesHyvaksynyt) {
            aloituskeskustelu = handleKouluttaja(aloituskeskustelu, updatedAloituskeskustelu)
        }

        if (onLahiesimies && aloituskeskustelu.lahikouluttajaHyvaksynyt) {
            aloituskeskustelu = handleEsimies(aloituskeskustelu, updatedAloituskeskustelu)
        }

        return koejaksonAloituskeskusteluMapper.toDto(aloituskeskustelu)
    }

    private fun handleErikoistuva(
        aloituskeskustelu: KoejaksonAloituskeskustelu,
        updated: KoejaksonAloituskeskustelu
    ): KoejaksonAloituskeskustelu {
        sanitizeAndValidateText(updated)
        aloituskeskustelu.koejaksonSuorituspaikka = updated.koejaksonSuorituspaikka
        aloituskeskustelu.koejaksonToinenSuorituspaikka = updated.koejaksonToinenSuorituspaikka
        aloituskeskustelu.koejaksonAlkamispaiva = updated.koejaksonAlkamispaiva
        aloituskeskustelu.koejaksonPaattymispaiva = updated.koejaksonPaattymispaiva
        aloituskeskustelu.suoritettuKokoaikatyossa = updated.suoritettuKokoaikatyossa
        aloituskeskustelu.tyotunnitViikossa = updated.tyotunnitViikossa
        aloituskeskustelu.lahikouluttaja = updated.lahikouluttaja
        aloituskeskustelu.lahiesimies = updated.lahiesimies
        aloituskeskustelu.koejaksonOsaamistavoitteet = updated.koejaksonOsaamistavoitteet
        aloituskeskustelu.lahetetty = updated.lahetetty

        if (aloituskeskustelu.lahetetty) {
            aloituskeskustelu.korjausehdotus = null
            aloituskeskustelu.erikoistuvanKuittausaika = LocalDate.now(clock)
        }

        val result = koejaksonAloituskeskusteluRepository.save(aloituskeskustelu)

        // Sähköposti kouluttajalle lähetetystä aloituskeskustelusta
        if (result.lahetetty) {
            lisaaValtuutukset(aloituskeskustelu)
            mailService.sendEmailFromTemplate(
                kayttajaRepository.findById(result.lahikouluttaja?.id.required()).get().user.required(),
                templateName = "aloituskeskusteluKouluttajalle.html",
                titleKey = "email.aloituskeskustelukouluttajalle.title",
                properties = mapOf(Pair(MailProperty.ID, result.id.required().toString()))
            )
        }

        return result
    }

    private fun handleKouluttaja(
        aloituskeskustelu: KoejaksonAloituskeskustelu,
        updated: KoejaksonAloituskeskustelu
    ): KoejaksonAloituskeskustelu {
        // Hyväksytty
        if (updated.korjausehdotus.isNullOrBlank()) {
            aloituskeskustelu.lahikouluttajaHyvaksynyt = true
            aloituskeskustelu.lahikouluttajanKuittausaika = LocalDate.now(clock)
        }
        // Palautettu korjattavaksi
        else {
            aloituskeskustelu.korjausehdotus = updated.korjausehdotus
            aloituskeskustelu.lahetetty = false
            aloituskeskustelu.erikoistuvanKuittausaika = null
        }

        val result = koejaksonAloituskeskusteluRepository.save(aloituskeskustelu)

        // Sähköposti esimiehelle kouluttajan hyväksymästä aloituskeskustelusta
        if (result.lahikouluttajaHyvaksynyt) {
            mailService.sendEmailFromTemplate(
                kayttajaRepository.findById(result.lahiesimies?.id.required()).get().user.required(),
                templateName = "aloituskeskusteluKouluttajalle.html",
                titleKey = "email.aloituskeskustelukouluttajalle.title",
                properties = mapOf(Pair(MailProperty.ID, result.id.required().toString()))
            )
        }
        // Sähköposti erikoistuvalle korjattavasta aloituskeskustelusta
        else {
            mailService.sendEmailFromTemplate(
                kayttajaRepository.findById(result.opintooikeus?.erikoistuvaLaakari?.kayttaja?.id.required())
                    .get().user.required(),
                templateName = "aloituskeskusteluPalautettu.html",
                titleKey = "email.aloituskeskustelupalautettu.title",
                properties = mapOf(Pair(MailProperty.ID, result.id.required().toString()))
            )
        }

        return result
    }

    private fun handleEsimies(
        aloituskeskustelu: KoejaksonAloituskeskustelu,
        updated: KoejaksonAloituskeskustelu
    ): KoejaksonAloituskeskustelu {
        // Hyväksytty
        if (updated.korjausehdotus.isNullOrBlank()) {
            aloituskeskustelu.lahiesimiesHyvaksynyt = true
            aloituskeskustelu.lahiesimiehenKuittausaika = LocalDate.now(clock)
        }
        // Palautettu korjattavaksi
        else {
            aloituskeskustelu.korjausehdotus = updated.korjausehdotus
            aloituskeskustelu.lahetetty = false
            aloituskeskustelu.lahikouluttajaHyvaksynyt = false
            aloituskeskustelu.lahikouluttajanKuittausaika = null
            aloituskeskustelu.erikoistuvanKuittausaika = null
        }

        val result = koejaksonAloituskeskusteluRepository.save(aloituskeskustelu)

        // Sähköposti erikoistuvalle ja kouluttajalle esimiehen hyväksymästä aloituskeskustelusta
        if (result.lahikouluttajaHyvaksynyt) {
            val erikoistuvaLaakari =
                kayttajaRepository.findById(result.opintooikeus?.erikoistuvaLaakari?.kayttaja?.id.required())
                    .get().user.required()
            mailService.sendEmailFromTemplate(
                erikoistuvaLaakari,
                templateName = "aloituskeskusteluHyvaksytty.html",
                titleKey = "email.aloituskeskusteluhyvaksytty.title",
                properties = mapOf(Pair(MailProperty.ID, result.id.required().toString()))
            )
            mailService.sendEmailFromTemplate(
                kayttajaRepository.findById(result.lahikouluttaja?.id.required())
                    .get().user.required(),
                templateName = "aloituskeskusteluHyvaksyttyKouluttaja.html",
                titleKey = "email.aloituskeskusteluhyvaksytty.title",
                properties = mapOf(
                    Pair(MailProperty.ID, result.id.required().toString()),
                    Pair(MailProperty.NAME, erikoistuvaLaakari.getName())
                )
            )
        }
        // Sähköposti erikoistuvalle ja kouluttajalle korjattavasta aloituskeskustelusta
        else {
            val erikoistuvaLaakari =
                kayttajaRepository.findById(result.opintooikeus?.erikoistuvaLaakari?.kayttaja?.id.required())
                    .get().user.required()
            mailService.sendEmailFromTemplate(
                erikoistuvaLaakari,
                templateName = "aloituskeskusteluPalautettu.html",
                titleKey = "email.aloituskeskustelupalautettu.title",
                properties = mapOf(Pair(MailProperty.ID, result.id.required().toString()))
            )
            mailService.sendEmailFromTemplate(
                kayttajaRepository.findById(result.lahikouluttaja?.id.required())
                    .get().user.required(),
                templateName = "aloituskeskusteluPalautettuKouluttaja.html",
                titleKey = "email.aloituskeskustelupalautettu.title",
                properties = mapOf(
                    Pair(MailProperty.NAME, erikoistuvaLaakari.getName()),
                    Pair(MailProperty.TEXT, result.korjausehdotus.required())
                )
            )
        }

        return result
    }

    private fun lisaaValtuutukset(aloituskeskustelu: KoejaksonAloituskeskustelu) {
        kouluttajavaltuutusService.lisaaValtuutus(
            aloituskeskustelu.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.id.required(),
            aloituskeskustelu.lahikouluttaja?.id.required()
        )
        kouluttajavaltuutusService.lisaaValtuutus(
            aloituskeskustelu.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.id.required(),
            aloituskeskustelu.lahiesimies?.id.required()
        )
    }

    private fun sanitizeAndValidateText(value: KoejaksonAloituskeskustelu) {
        value.koejaksonOsaamistavoitteet = RichTextHtmlSanitizer.sanitize(value.koejaksonOsaamistavoitteet)
            ?.takeIf(RichTextHtmlSanitizer::hasText)
        pdfTextFieldValidator.validate(
            fields = listOf(
                "koejakson-suorituspaikka" to value.koejaksonSuorituspaikka,
                "koejakson-toinen-suorituspaikka" to value.koejaksonToinenSuorituspaikka
            ),
            htmlFields = listOf(
                "koejakso-osaamistavoitteet" to value.koejaksonOsaamistavoitteet
            ),
            pdfSource = "koejaksonaloituskeskustelu",
            sourceId = value.id
        )
    }

    @Transactional(readOnly = true)
    override fun findOne(id: Long): Optional<KoejaksonAloituskeskusteluDTO> {
        return koejaksonAloituskeskusteluRepository.findById(id)
            .map(koejaksonAloituskeskusteluMapper::toDto)
    }

    @Transactional(readOnly = true)
    override fun findByOpintooikeusId(opintooikeusId: Long): Optional<KoejaksonAloituskeskusteluDTO> {
        return koejaksonAloituskeskusteluRepository.findByOpintooikeusId(opintooikeusId)
            .map(koejaksonAloituskeskusteluMapper::toDto)
    }

    @Transactional(readOnly = true)
    override fun findOneByIdAndLahikouluttajaUserId(
        id: Long,
        userId: String
    ): Optional<KoejaksonAloituskeskusteluDTO> {
        return koejaksonAloituskeskusteluRepository.findOneByIdAndLahikouluttajaUserId(
            id,
            userId
        ).map(koejaksonAloituskeskusteluMapper::toDto)
    }

    @Transactional(readOnly = true)
    override fun findOneByIdAndLahiesimiesUserId(
        id: Long,
        userId: String
    ): Optional<KoejaksonAloituskeskusteluDTO> {
        return koejaksonAloituskeskusteluRepository.findOneByIdAndLahiesimiesUserId(
            id,
            userId
        ).map(koejaksonAloituskeskusteluMapper::toDto)
    }

    @Transactional(readOnly = true)
    override fun findOneByIdHyvaksyttyAndBelongsToVastuuhenkilo(
        id: Long,
        vastuuhenkiloUserId: String
    ): Optional<KoejaksonAloituskeskusteluDTO> {
        val aloituskeskustelu = koejaksonAloituskeskusteluRepository.findById(id).orElse(null)
            ?: return Optional.empty()
        val vastuuhenkilo =
            kayttajaRepository.findOneByAuthoritiesYliopistoErikoisalaAndVastuuhenkilonTehtavatyyppi(
                listOf(VASTUUHENKILO),
                aloituskeskustelu.opintooikeus?.yliopisto?.id,
                aloituskeskustelu.opintooikeus?.erikoisala?.id,
                VastuuhenkilonTehtavatyyppiEnum.KOEJAKSOSOPIMUSTEN_JA_KOEJAKSOJEN_HYVAKSYMINEN
            )
        if (aloituskeskustelu.lahikouluttaja?.user?.id == vastuuhenkiloUserId
            || aloituskeskustelu.lahiesimies?.user?.id == vastuuhenkiloUserId
            || (vastuuhenkilo?.user?.id == vastuuhenkiloUserId && aloituskeskustelu.lahiesimiesHyvaksynyt)) {
            return Optional.of(aloituskeskustelu).map(koejaksonAloituskeskusteluMapper::toDto)
        }
        return Optional.empty()
    }

    override fun delete(id: Long, userId: String) {
        val opintooikeusId =
            opintooikeusService.findOneIdByKaytossaAndErikoistuvaLaakariKayttajaUserId(userId)
        koejaksonAloituskeskusteluRepository.findByIdOrNull(id)?.let { koejaksonAloituskeskustelu ->
            if (koejaksonAloituskeskustelu.opintooikeus?.id == opintooikeusId) {
                koejaksonAloituskeskusteluRepository.deleteById(id)
            } else {
                throw BadRequestAlertException(
                    "Koejakson aloituskeskustelun opinto-oikeus ei täsmää kutsun tehneen käyttäjän opinto-oikeutta",
                    ENTITY_KOEJAKSON_ALOITUSKESKUSTELU, "",
                )
            }

        }
    }

}
