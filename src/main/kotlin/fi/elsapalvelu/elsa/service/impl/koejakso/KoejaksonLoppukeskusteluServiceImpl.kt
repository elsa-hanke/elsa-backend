package fi.elsapalvelu.elsa.service.impl.koejakso

import fi.elsapalvelu.elsa.required

import java.time.Clock
import java.time.LocalDate
import fi.elsapalvelu.elsa.domain.koejakso.KoejaksonLoppukeskustelu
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
import fi.elsapalvelu.elsa.service.dto.koejakso.KoejaksonLoppukeskusteluDTO
import fi.elsapalvelu.elsa.service.mapper.koejakso.KoejaksonLoppukeskusteluMapper
import fi.elsapalvelu.elsa.web.rest.errors.BadRequestAlertException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.*
import jakarta.persistence.EntityNotFoundException

private const val ENTITY_KOEJAKSON_LOPPUKESKUSTELU = "koejakson_loppukeskustelu"

@Service
@Transactional
class KoejaksonLoppukeskusteluServiceImpl(
    private val koejaksonLoppukeskusteluRepository: KoejaksonLoppukeskusteluRepository,
    private val koejaksonLoppukeskusteluMapper: KoejaksonLoppukeskusteluMapper,
    private val mailService: MailService,
    private val kayttajaRepository: KayttajaRepository,
    private val opintooikeusRepository: OpintooikeusRepository,
    private val koejaksonAloituskeskusteluRepository: KoejaksonAloituskeskusteluRepository,
    private val koejaksonValiarviointiRepository: KoejaksonValiarviointiRepository,
    private val koejaksonKehittamistoimenpiteetRepository: KoejaksonKehittamistoimenpiteetRepository,
    private val kouluttajavaltuutusService: KouluttajavaltuutusService,
    private val opintooikeusService: OpintooikeusService,
    private val pdfTextFieldValidator: PdfTextFieldValidator,
    private val clock: Clock
) : KoejaksonLoppukeskusteluService {

    override fun create(
        koejaksonLoppukeskusteluDTO: KoejaksonLoppukeskusteluDTO,
        opintooikeusId: Long
    ): KoejaksonLoppukeskusteluDTO? {
        return opintooikeusRepository.findByIdOrNull(opintooikeusId)?.let {
            var loppukeskustelu =
                koejaksonLoppukeskusteluMapper.toEntity(koejaksonLoppukeskusteluDTO)
            validatePdfText(loppukeskustelu)
            loppukeskustelu.opintooikeus = it
            loppukeskustelu = koejaksonLoppukeskusteluRepository.save(loppukeskustelu)

            kouluttajavaltuutusService.lisaaValtuutus(
                loppukeskustelu.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.id.required(),
                loppukeskustelu.lahikouluttaja?.id.required()
            )
            kouluttajavaltuutusService.lisaaValtuutus(
                loppukeskustelu.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.id.required(),
                loppukeskustelu.lahiesimies?.id.required()
            )

            // Sähköposti kouluttajalle
            mailService.sendEmailFromTemplate(
                kayttajaRepository.findById(loppukeskustelu.lahikouluttaja?.id.required()).get().user.required(),
                templateName = "loppukeskusteluKouluttajalle.html",
                titleKey = "email.loppukeskustelukouluttajalle.title",
                properties = mapOf(Pair(MailProperty.ID, loppukeskustelu.id.required().toString()))
            )

            koejaksonLoppukeskusteluMapper.toDto(loppukeskustelu)
        }
    }

    override fun update(
        koejaksonLoppukeskusteluDTO: KoejaksonLoppukeskusteluDTO,
        userId: String
    ): KoejaksonLoppukeskusteluDTO {
        var loppukeskustelu =
            koejaksonLoppukeskusteluRepository.findById(koejaksonLoppukeskusteluDTO.id.required())
                .orElseThrow { EntityNotFoundException("Loppukeskustelua ei löydy") }

        val updatedLoppukeskustelu =
            koejaksonLoppukeskusteluMapper.toEntity(koejaksonLoppukeskusteluDTO)

        if (loppukeskustelu.lahikouluttaja?.user?.id == userId && !loppukeskustelu.lahiesimiesHyvaksynyt) {
            loppukeskustelu = handleKouluttaja(loppukeskustelu, updatedLoppukeskustelu)
        }

        if (loppukeskustelu.lahiesimies?.user?.id == userId && loppukeskustelu.lahikouluttajaHyvaksynyt) {
            loppukeskustelu = handleEsimies(loppukeskustelu, updatedLoppukeskustelu)
        }

        return koejaksonLoppukeskusteluMapper.toDto(loppukeskustelu)
    }

    private fun handleKouluttaja(
        loppukeskustelu: KoejaksonLoppukeskustelu,
        updated: KoejaksonLoppukeskustelu
    ): KoejaksonLoppukeskustelu {
        validatePdfText(updated)
        loppukeskustelu.esitetaanKoejaksonHyvaksymista = updated.esitetaanKoejaksonHyvaksymista
        loppukeskustelu.jatkotoimenpiteet = updated.jatkotoimenpiteet
        loppukeskustelu.lahikouluttajaHyvaksynyt = true
        loppukeskustelu.lahikouluttajanKuittausaika = LocalDate.now(clock)
        loppukeskustelu.korjausehdotus = null

        val result = koejaksonLoppukeskusteluRepository.save(loppukeskustelu)

        // Sähköposti esimiehelle kouluttajan hyväksymästä loppukeskustelusta
        mailService.sendEmailFromTemplate(
            kayttajaRepository.findById(loppukeskustelu.lahiesimies?.id.required()).get().user.required(),
            templateName = "loppukeskusteluKuitattava.html",
            titleKey = "email.loppukeskustelukuitattava.title",
            properties = mapOf(Pair(MailProperty.ID, loppukeskustelu.id.required().toString()))
        )

        return result
    }

    private fun handleEsimies(
        loppukeskustelu: KoejaksonLoppukeskustelu,
        updated: KoejaksonLoppukeskustelu
    ): KoejaksonLoppukeskustelu {
        // Hyväksytty
        if (updated.korjausehdotus.isNullOrBlank()) {
            loppukeskustelu.lahiesimiesHyvaksynyt = true
            loppukeskustelu.lahiesimiehenKuittausaika = LocalDate.now(clock)
        }
        // Palautettu korjattavaksi
        else {
            loppukeskustelu.korjausehdotus = updated.korjausehdotus
            loppukeskustelu.lahikouluttajaHyvaksynyt = false
            loppukeskustelu.lahikouluttajanKuittausaika = null
        }

        val result = koejaksonLoppukeskusteluRepository.save(loppukeskustelu)

        // Sähköposti erikoistuvalle esimiehen hyväksymästä loppukeskustelusta
        if (loppukeskustelu.lahikouluttajaHyvaksynyt) {
            mailService.sendEmailFromTemplate(
                kayttajaRepository.findById(loppukeskustelu.opintooikeus?.erikoistuvaLaakari?.kayttaja?.id.required())
                    .get().user.required(),
                templateName = "loppukeskusteluKuitattava.html",
                titleKey = "email.loppukeskustelukuitattava.title",
                properties = mapOf(Pair(MailProperty.ID, loppukeskustelu.id.required().toString()))
            )
        }
        // Sähköposti kouluttajalle korjattavasta loppukeskustelusta
        else {
            mailService.sendEmailFromTemplate(
                kayttajaRepository.findById(loppukeskustelu.lahikouluttaja?.id.required())
                    .get().user.required(),
                templateName = "loppukeskusteluPalautettu.html",
                titleKey = "email.loppukeskustelupalautettu.title",
                properties = mapOf(
                    Pair(
                        MailProperty.ID,
                        loppukeskustelu.id.required().toString()
                    )
                )
            )
        }

        return result
    }

    private fun validatePdfText(value: KoejaksonLoppukeskustelu) {
        pdfTextFieldValidator.validate(
            fields = listOf(
                "selvitys-jatkotoimista" to value.jatkotoimenpiteet
            ),
            pdfSource = "koejaksonloppukeskustelu",
            sourceId = value.id
        )
    }

    @Transactional(readOnly = true)
    override fun findOne(id: Long): Optional<KoejaksonLoppukeskusteluDTO> {
        return koejaksonLoppukeskusteluRepository.findById(id)
            .map(this::mapLoppukeskustelu)
    }

    @Transactional(readOnly = true)
    override fun findByOpintooikeusId(opintooikeusId: Long): Optional<KoejaksonLoppukeskusteluDTO> {
        return koejaksonLoppukeskusteluRepository.findByOpintooikeusId(opintooikeusId)
            .map(this::mapLoppukeskustelu)
    }

    @Transactional(readOnly = true)
    override fun findOneByIdAndLahikouluttajaUserId(
        id: Long,
        userId: String
    ): Optional<KoejaksonLoppukeskusteluDTO> {
        return koejaksonLoppukeskusteluRepository.findOneByIdAndLahikouluttajaUserId(id, userId)
            .map(this::mapLoppukeskustelu)
    }

    @Transactional(readOnly = true)
    override fun findOneByIdAndLahiesimiesUserId(
        id: Long,
        userId: String
    ): Optional<KoejaksonLoppukeskusteluDTO> {
        return koejaksonLoppukeskusteluRepository.findOneByIdAndLahiesimiesUserId(
            id,
            userId
        ).map(this::mapLoppukeskustelu)
    }

    @Transactional(readOnly = true)
    override fun findOneByIdHyvaksyttyAndBelongsToVastuuhenkilo(
        id: Long,
        vastuuhenkiloUserId: String
    ): Optional<KoejaksonLoppukeskusteluDTO> {
        val loppukeskustelu = koejaksonLoppukeskusteluRepository.findById(id).orElse(null)
            ?: return Optional.empty()
        val vastuuhenkilo =
            kayttajaRepository.findOneByAuthoritiesYliopistoErikoisalaAndVastuuhenkilonTehtavatyyppi(
                listOf(VASTUUHENKILO),
                loppukeskustelu.opintooikeus?.yliopisto?.id,
                loppukeskustelu.opintooikeus?.erikoisala?.id,
                VastuuhenkilonTehtavatyyppiEnum.KOEJAKSOSOPIMUSTEN_JA_KOEJAKSOJEN_HYVAKSYMINEN
            )
        if (loppukeskustelu.lahikouluttaja?.user?.id == vastuuhenkiloUserId
            || loppukeskustelu.lahiesimies?.user?.id == vastuuhenkiloUserId
            || (vastuuhenkilo?.user?.id == vastuuhenkiloUserId && loppukeskustelu.lahiesimiesHyvaksynyt)) {
            return Optional.of(loppukeskustelu).map(this::mapLoppukeskustelu)
        }
        return Optional.empty()
    }

    override fun delete(id: Long, userId: String) {
        val opintooikeusId =
            opintooikeusService.findOneIdByKaytossaAndErikoistuvaLaakariKayttajaUserId(userId)
        koejaksonLoppukeskusteluRepository.findByIdOrNull(id)?.let { koejaksonLoppukeskustelu ->
            if (koejaksonLoppukeskustelu.opintooikeus?.id == opintooikeusId) {
                koejaksonLoppukeskusteluRepository.deleteById(id)
            } else {
                throw BadRequestAlertException(
                    "Koejakson loppukeskustelun opinto-oikeus ei täsmää kutsun tehneen käyttäjän opinto-oikeutta",
                    ENTITY_KOEJAKSON_LOPPUKESKUSTELU, "",
                )
            }
        }
    }

    private fun mapLoppukeskustelu(loppukeskustelu: KoejaksonLoppukeskustelu): KoejaksonLoppukeskusteluDTO {
        val result = koejaksonLoppukeskusteluMapper.toDto(loppukeskustelu)
        val opintoOikeusId = loppukeskustelu.opintooikeus?.id.required()
        result.koejaksonOsaamistavoitteet = RichTextHtmlSanitizer.sanitize(
            koejaksonAloituskeskusteluRepository.findByOpintooikeusId(opintoOikeusId)
                .get().koejaksonOsaamistavoitteet
        )?.takeIf(RichTextHtmlSanitizer::hasText)
        koejaksonValiarviointiRepository.findByOpintooikeusId(opintoOikeusId).let {
            result.edistyminenTavoitteidenMukaista = it.get().edistyminenTavoitteidenMukaista
            result.kehittamistoimenpideKategoriat =
                it.get().kehittamistoimenpideKategoriat?.toList()
            result.muuKategoria = it.get().muuKategoria
            result.vahvuudet = RichTextHtmlSanitizer.sanitize(it.get().vahvuudet)
                ?.takeIf(RichTextHtmlSanitizer::hasText)
            result.kehittamistoimenpiteet = RichTextHtmlSanitizer.sanitize(it.get().kehittamistoimenpiteet)
                ?.takeIf(RichTextHtmlSanitizer::hasText)
        }
        if (result.edistyminenTavoitteidenMukaista == false) {
            result.kehittamistoimenpiteetRiittavat =
                koejaksonKehittamistoimenpiteetRepository.findByOpintooikeusId(opintoOikeusId)
                    .get().kehittamistoimenpiteetRiittavat
        }
        return result
    }
}
