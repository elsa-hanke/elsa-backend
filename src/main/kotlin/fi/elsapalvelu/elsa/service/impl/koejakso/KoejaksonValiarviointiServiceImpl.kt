package fi.elsapalvelu.elsa.service.impl.koejakso

import fi.elsapalvelu.elsa.required

import java.time.Clock
import java.time.LocalDate
import fi.elsapalvelu.elsa.domain.koejakso.KoejaksonValiarviointi
import fi.elsapalvelu.elsa.domain.perustiedot.VastuuhenkilonTehtavatyyppiEnum
import fi.elsapalvelu.elsa.repository.kayttaja.KayttajaRepository
import fi.elsapalvelu.elsa.repository.koejakso.KoejaksonAloituskeskusteluRepository
import fi.elsapalvelu.elsa.repository.koejakso.KoejaksonValiarviointiRepository
import fi.elsapalvelu.elsa.repository.kayttaja.OpintooikeusRepository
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
import fi.elsapalvelu.elsa.service.dto.koejakso.KoejaksonValiarviointiDTO
import fi.elsapalvelu.elsa.service.mapper.koejakso.KoejaksonValiarviointiMapper
import fi.elsapalvelu.elsa.web.rest.errors.BadRequestAlertException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.*
import jakarta.persistence.EntityNotFoundException

private const val ENTITY_KOEJAKSON_VALIARVIOINTI = "koejakson_valiarviointi"

@Service
@Transactional
class KoejaksonValiarviointiServiceImpl(
    private val koejaksonValiarviointiRepository: KoejaksonValiarviointiRepository,
    private val koejaksonValiarviointiMapper: KoejaksonValiarviointiMapper,
    private val mailService: MailService,
    private val kayttajaRepository: KayttajaRepository,
    private val opintooikeusRepository: OpintooikeusRepository,
    private val koejaksonAloituskeskusteluRepository: KoejaksonAloituskeskusteluRepository,
    private val kouluttajavaltuutusService: KouluttajavaltuutusService,
    private val opintooikeusService: OpintooikeusService,
    private val pdfTextFieldValidator: PdfTextFieldValidator,
    private val clock: Clock
) : KoejaksonValiarviointiService {

    override fun create(
        koejaksonValiarviointiDTO: KoejaksonValiarviointiDTO,
        opintooikeusId: Long
    ): KoejaksonValiarviointiDTO? {
        return opintooikeusRepository.findByIdOrNull(opintooikeusId)?.let {
            var valiarviointi =
                koejaksonValiarviointiMapper.toEntity(koejaksonValiarviointiDTO)
            sanitizeAndValidatePdfText(valiarviointi)
            valiarviointi.opintooikeus = it
            valiarviointi = koejaksonValiarviointiRepository.save(valiarviointi)

            kouluttajavaltuutusService.lisaaValtuutus(
                valiarviointi.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.id.required(),
                valiarviointi.lahikouluttaja?.id.required()
            )
            kouluttajavaltuutusService.lisaaValtuutus(
                valiarviointi.opintooikeus?.erikoistuvaLaakari?.kayttaja?.user?.id.required(),
                valiarviointi.lahiesimies?.id.required()
            )

            // Sähköposti kouluttajalle
            mailService.sendEmailFromTemplate(
                kayttajaRepository.findById(valiarviointi.lahikouluttaja?.id.required()).get().user.required(),
                templateName = "valiarviointiKouluttajalle.html",
                titleKey = "email.valiarviointikouluttajalle.title",
                properties = mapOf(Pair(MailProperty.ID, valiarviointi.id.required().toString()))
            )

            koejaksonValiarviointiMapper.toDto(valiarviointi)
        }
    }

    override fun update(
        koejaksonValiarviointiDTO: KoejaksonValiarviointiDTO,
        userId: String
    ): KoejaksonValiarviointiDTO {
        var valiarviointi =
            koejaksonValiarviointiRepository.findById(koejaksonValiarviointiDTO.id.required())
                .orElseThrow { EntityNotFoundException("Väliarviointia ei löydy") }

        val updatedValiarviointi = koejaksonValiarviointiMapper.toEntity(koejaksonValiarviointiDTO)

        if (valiarviointi.lahikouluttaja?.user?.id == userId && !valiarviointi.lahiesimiesHyvaksynyt) {
            valiarviointi = handleKouluttaja(valiarviointi, updatedValiarviointi)
        }

        if (valiarviointi.lahiesimies?.user?.id == userId && valiarviointi.lahikouluttajaHyvaksynyt) {
            valiarviointi = handleEsimies(valiarviointi, updatedValiarviointi)
        }

        return koejaksonValiarviointiMapper.toDto(valiarviointi)
    }

    private fun handleKouluttaja(
        valiarviointi: KoejaksonValiarviointi,
        updated: KoejaksonValiarviointi
    ): KoejaksonValiarviointi {
        sanitizeAndValidatePdfText(updated)
        valiarviointi.edistyminenTavoitteidenMukaista = updated.edistyminenTavoitteidenMukaista
        valiarviointi.kehittamistoimenpideKategoriat = updated.kehittamistoimenpideKategoriat
        valiarviointi.muuKategoria = updated.muuKategoria
        valiarviointi.vahvuudet = updated.vahvuudet
        valiarviointi.kehittamistoimenpiteet = updated.kehittamistoimenpiteet
        valiarviointi.lahikouluttajaHyvaksynyt = true
        valiarviointi.lahikouluttajanKuittausaika = LocalDate.now(clock)
        valiarviointi.korjausehdotus = null

        val result = koejaksonValiarviointiRepository.save(valiarviointi)

        if (result.lahikouluttajaHyvaksynyt) {
            // Sähköposti esimiehelle kouluttajan hyväksymästä väliarvioinnista
            mailService.sendEmailFromTemplate(
                kayttajaRepository.findById(result.lahiesimies?.id.required()).get().user.required(),
                templateName = "valiarviointiKuitattava.html",
                titleKey = "email.valiarviointikuitattava.title",
                properties = mapOf(Pair(MailProperty.ID, result.id.required().toString()))
            )
        }

        return result
    }

    private fun handleEsimies(
        valiarviointi: KoejaksonValiarviointi,
        updated: KoejaksonValiarviointi
    ): KoejaksonValiarviointi {
        // Hyväksytty
        if (updated.korjausehdotus.isNullOrBlank()) {
            valiarviointi.lahiesimiesHyvaksynyt = true
            valiarviointi.lahiesimiehenKuittausaika = LocalDate.now(clock)
        }
        // Palautettu korjattavaksi
        else {
            valiarviointi.korjausehdotus = updated.korjausehdotus
            valiarviointi.lahikouluttajaHyvaksynyt = false
            valiarviointi.lahikouluttajanKuittausaika = null
        }

        val result = koejaksonValiarviointiRepository.save(valiarviointi)

        // Sähköposti erikoistuvalle esimiehen hyväksymästä väliarvioinnista
        if (result.lahikouluttajaHyvaksynyt) {
            mailService.sendEmailFromTemplate(
                kayttajaRepository.findById(result.opintooikeus?.erikoistuvaLaakari?.kayttaja?.id.required())
                    .get().user.required(),
                templateName = "valiarviointiKuitattava.html",
                titleKey = "email.valiarviointikuitattava.title",
                properties = mapOf(Pair(MailProperty.ID, result.id.required().toString()))
            )
        }
        // Sähköposti kouluttajalle korjattavasta väliarvioinnista
        else {
            mailService.sendEmailFromTemplate(
                kayttajaRepository.findById(result.lahikouluttaja?.id.required())
                    .get().user.required(),
                templateName = "valiarviointiPalautettu.html",
                titleKey = "email.valiarviointipalautettu.title",
                properties = mapOf(Pair(MailProperty.ID, result.id.required().toString()))
            )
        }

        return result
    }

    private fun sanitizeAndValidatePdfText(value: KoejaksonValiarviointi) {
        value.vahvuudet = RichTextHtmlSanitizer.sanitize(value.vahvuudet)
            ?.takeIf(RichTextHtmlSanitizer::hasText)
        value.kehittamistoimenpiteet = RichTextHtmlSanitizer.sanitize(value.kehittamistoimenpiteet)
            ?.takeIf(RichTextHtmlSanitizer::hasText)
        pdfTextFieldValidator.validate(
            fields = listOf("muu" to value.muuKategoria),
            htmlFields = listOf(
                "vahvuudet" to value.vahvuudet,
                "selvitys-kehittamistoimenpiteista" to value.kehittamistoimenpiteet
            ),
            pdfSource = "koejaksonvaliarviointi",
            sourceId = value.id
        )
    }

    @Transactional(readOnly = true)
    override fun findOne(id: Long): Optional<KoejaksonValiarviointiDTO> {
        return koejaksonValiarviointiRepository.findById(id)
            .map(this::mapValiarviointi)
    }

    @Transactional(readOnly = true)
    override fun findByOpintooikeusId(opintooikeusId: Long): Optional<KoejaksonValiarviointiDTO> {
        return koejaksonValiarviointiRepository.findByOpintooikeusId(opintooikeusId)
            .map(this::mapValiarviointi)
    }

    @Transactional(readOnly = true)
    override fun findOneByIdAndLahikouluttajaUserId(
        id: Long,
        userId: String
    ): Optional<KoejaksonValiarviointiDTO> {
        return koejaksonValiarviointiRepository.findOneByIdAndLahikouluttajaUserId(
            id,
            userId
        ).map(this::mapValiarviointi)
    }

    @Transactional(readOnly = true)
    override fun findOneByIdAndLahiesimiesUserId(
        id: Long,
        userId: String
    ): Optional<KoejaksonValiarviointiDTO> {
        return koejaksonValiarviointiRepository.findOneByIdAndLahiesimiesUserId(
            id,
            userId
        ).map(this::mapValiarviointi)
    }

    @Transactional(readOnly = true)
    override fun findOneByIdHyvaksyttyAndBelongsToVastuuhenkilo(
        id: Long,
        vastuuhenkiloUserId: String
    ): Optional<KoejaksonValiarviointiDTO> {
        val valiarviointi = koejaksonValiarviointiRepository.findById(id).orElse(null)
            ?: return Optional.empty()
        val vastuuhenkilo =
            kayttajaRepository.findOneByAuthoritiesYliopistoErikoisalaAndVastuuhenkilonTehtavatyyppi(
                listOf(VASTUUHENKILO),
                valiarviointi.opintooikeus?.yliopisto?.id,
                valiarviointi.opintooikeus?.erikoisala?.id,
                VastuuhenkilonTehtavatyyppiEnum.KOEJAKSOSOPIMUSTEN_JA_KOEJAKSOJEN_HYVAKSYMINEN
            )
        if (valiarviointi.lahikouluttaja?.user?.id == vastuuhenkiloUserId
            || valiarviointi.lahiesimies?.user?.id == vastuuhenkiloUserId
            || (vastuuhenkilo?.user?.id == vastuuhenkiloUserId && valiarviointi.lahiesimiesHyvaksynyt)) {
            return Optional.of(valiarviointi).map(this::mapValiarviointi)
        }
        return Optional.empty()
    }

    override fun delete(id: Long, userId: String) {
        val opintooikeusId =
            opintooikeusService.findOneIdByKaytossaAndErikoistuvaLaakariKayttajaUserId(userId)
        koejaksonValiarviointiRepository.findByIdOrNull(id)?.let { koejaksonValiarviointi ->
            if (koejaksonValiarviointi.opintooikeus?.id == opintooikeusId) {
                koejaksonValiarviointiRepository.deleteById(id)
            } else {
                throw BadRequestAlertException(
                    "Koejakson väliarvioinnin opinto-oikeus ei täsmää kutsun tehneen käyttäjän opinto-oikeutta",
                    ENTITY_KOEJAKSON_VALIARVIOINTI, "",
                )
            }
        }
    }

    private fun mapValiarviointi(valiarviointi: KoejaksonValiarviointi): KoejaksonValiarviointiDTO {
        val result = koejaksonValiarviointiMapper.toDto(valiarviointi)
        result.koejaksonOsaamistavoitteet = RichTextHtmlSanitizer.sanitize(
            koejaksonAloituskeskusteluRepository.findByOpintooikeusId(valiarviointi.opintooikeus?.id.required())
                .get().koejaksonOsaamistavoitteet
        )?.takeIf(RichTextHtmlSanitizer::hasText)
        return result
    }
}
