package fi.elsapalvelu.elsa.service.impl.kayttaja

import fi.elsapalvelu.elsa.domain.kayttaja.ErikoistuvaLaakari
import fi.elsapalvelu.elsa.domain.kayttaja.Kouluttajavaltuutus
import fi.elsapalvelu.elsa.domain.kayttaja.Opintooikeus
import fi.elsapalvelu.elsa.required

import java.time.Clock
import java.time.LocalDate
import fi.elsapalvelu.elsa.repository.kayttaja.ErikoistuvaLaakariRepository
import fi.elsapalvelu.elsa.repository.kayttaja.KayttajaRepository
import fi.elsapalvelu.elsa.repository.kayttaja.KouluttajavaltuutusRepository
import fi.elsapalvelu.elsa.security.KOULUTTAJA
import fi.elsapalvelu.elsa.security.VASTUUHENKILO
import fi.elsapalvelu.elsa.service.kayttaja.KouluttajavaltuutusService
import fi.elsapalvelu.elsa.service.kayttaja.MailProperty
import fi.elsapalvelu.elsa.service.kayttaja.MailService
import fi.elsapalvelu.elsa.service.dto.kayttaja.KayttajaDTO
import fi.elsapalvelu.elsa.service.dto.kayttaja.KouluttajavaltuutusDTO
import fi.elsapalvelu.elsa.service.mapper.kayttaja.KouluttajavaltuutusMapper
import fi.elsapalvelu.elsa.web.rest.errors.BadRequestAlertException
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.*

private const val ENTITY_NAME = "kouluttajavaltuutus"

@Service
@Transactional
class KouluttajavaltuutusServiceImpl(
    private val kouluttajavaltuutusRepository: KouluttajavaltuutusRepository,
    private val kouluttajavaltuutusMapper: KouluttajavaltuutusMapper,
    private val erikoistuvaLaakariRepository: ErikoistuvaLaakariRepository,
    private val kayttajaRepository: KayttajaRepository,
    private val mailService: MailService,
    private val clock: Clock
) : KouluttajavaltuutusService {

    override fun save(
        userId: String,
        kouluttajavaltuutusDTO: KouluttajavaltuutusDTO,
        sendMail: Boolean
    ): KouluttajavaltuutusDTO {
        var kouluttajavaltuutus = kouluttajavaltuutusMapper.toEntity(kouluttajavaltuutusDTO)
        val erikoistuvaLaakari = erikoistuvaLaakariRepository.findOneByKayttajaUserId(userId)
        val opintooikeus = erikoistuvaLaakari?.getOpintooikeusKaytossa()

        if (kouluttajavaltuutus.id == null) {
            // Vastuuhenkilö voi toimia yksittäisen erikoistujan kouluttajana ilman kouluttajan roolia.
            val valtuutettuUser = kouluttajavaltuutusDTO.valtuutettu?.id
                ?.let { kayttajaRepository.findById(it).orElse(null) }
                ?.user
                ?.takeIf { user -> user.authorities.any { it.name == KOULUTTAJA || it.name == VASTUUHENKILO } }
                ?: throw BadRequestAlertException(
                    "Valtuutettu ei ole kouluttaja",
                    ENTITY_NAME,
                    "dataillegal.valtuutettu-ei-ole-kouluttaja"
                )
            kouluttajavaltuutusRepository.findByValtuuttajaOpintooikeusIdAndValtuutettuUserId(
                opintooikeus?.id.required(),
                valtuutettuUser.id.required()
            ).ifPresentOrElse({
                kouluttajavaltuutus = it
                kouluttajavaltuutus.paattymispaiva = kouluttajavaltuutusDTO.paattymispaiva
            }, {
                kouluttajavaltuutus.valtuuttajaOpintooikeus = opintooikeus
                kouluttajavaltuutus.valtuutuksenLuontiaika = Instant.now(clock)
            })
        } else {
            // Omistajuus tarkistetaan ennen entiteetin muokkaamista, jotta JPA:n dirty checking ei kirjoita
            // luvattomia muutoksia kantaan. Vieraan ja olemattoman valtuutuksen osalta vastaus on sama (403).
            val opintooikeusId = opintooikeus?.id
                ?: throw AccessDeniedException("Kouluttajavaltuutus ei kuulu käyttäjän opintooikeuteen")
            val existing = kouluttajavaltuutusRepository.findById(kouluttajavaltuutus.id.required())
                .orElse(null)
            if (existing == null || existing.valtuuttajaOpintooikeus?.id != opintooikeusId) {
                throw AccessDeniedException("Kouluttajavaltuutus ei kuulu käyttäjän opintooikeuteen")
            }
            kouluttajavaltuutus = existing
            kouluttajavaltuutus.paattymispaiva = kouluttajavaltuutusDTO.paattymispaiva
        }

        kouluttajavaltuutus.valtuutuksenMuokkausaika = Instant.now(clock)
        kouluttajavaltuutus = kouluttajavaltuutusRepository.save(kouluttajavaltuutus)

        if (sendMail) {
            sendEmail(kouluttajavaltuutus, erikoistuvaLaakari, opintooikeus)
        }

        return kouluttajavaltuutusMapper.toDto(kouluttajavaltuutus)
    }

    private fun sendEmail(
        kouluttajavaltuutus: Kouluttajavaltuutus,
        erikoistuvaLaakari: ErikoistuvaLaakari?,
        opintooikeus: Opintooikeus?
    ) {
        mailService.sendEmailFromTemplate(
            kouluttajavaltuutus.valtuutettu?.user.required(),
            templateName = "katseluoikeudet.html",
            titleKey = "email.katseluoikeudet.title",
            properties = mapOf(
                Pair(
                    MailProperty.NAME,
                    erikoistuvaLaakari?.kayttaja.required().getNimi()
                ),
                Pair(
                    MailProperty.ERIKOISALA,
                    opintooikeus?.erikoisala?.nimi.required()
                ),
                Pair(
                    MailProperty.YLIOPISTO,
                    requireNotNull(opintooikeus).yliopisto?.nimi?.toString().required()
                ),
                Pair(
                    MailProperty.DATE, kouluttajavaltuutus.paattymispaiva.required().format(
                        DateTimeFormatter.ofPattern("dd.MM.yyyy")
                    )
                )
            )
        )
    }

    @Transactional(readOnly = true)
    override fun findAll(): List<KouluttajavaltuutusDTO> {
        return kouluttajavaltuutusRepository.findAll()
            .map(kouluttajavaltuutusMapper::toDto)
    }

    @Transactional(readOnly = true)
    override fun findAllValtuutettuByValtuuttajaKayttajaUserId(userId: String): List<KouluttajavaltuutusDTO> {
        val erikoistuvaLaakari = erikoistuvaLaakariRepository.findOneByKayttajaUserId(userId)
        return kouluttajavaltuutusRepository.findAllByValtuuttajaOpintooikeusIdAndPaattymispaivaAfter(
            erikoistuvaLaakari?.getOpintooikeusKaytossa()?.id.required(),
            LocalDate.now(clock).minusDays(1)
        ).sortedBy { it.paattymispaiva }.map(kouluttajavaltuutusMapper::toDto)
    }

    @Transactional(readOnly = true)
    override fun findValtuutettuByValtuuttajaAndValtuutettu(
        userId: String,
        valtuutettuId: String,
    ): Optional<KouluttajavaltuutusDTO> {
        val erikoistuvaLaakari = erikoistuvaLaakariRepository.findOneByKayttajaUserId(userId)
        return kouluttajavaltuutusRepository.findByValtuuttajaOpintooikeusIdAndValtuutettuUserIdAndPaattymispaivaAfter(
            erikoistuvaLaakari?.getOpintooikeusKaytossa()?.id.required(),
            valtuutettuId,
            LocalDate.now(clock).minusDays(1)
        )
            .map(kouluttajavaltuutusMapper::toDto)
    }

    @Transactional(readOnly = true)
    override fun findOne(id: Long): Optional<KouluttajavaltuutusDTO> {
        return kouluttajavaltuutusRepository.findById(id)
            .map(kouluttajavaltuutusMapper::toDto)
    }

    override fun delete(id: Long) {
        kouluttajavaltuutusRepository.deleteById(id)
    }

    override fun lisaaValtuutus(erikoistuvaUserId: String, valtuutettuKayttajaId: Long) {
        val valtuutettuKayttaja = kayttajaRepository.findById(valtuutettuKayttajaId).orElse(null)
        if (valtuutettuKayttaja?.user?.authorities?.map { it.name }?.contains(KOULUTTAJA) == true) {
            val tanaan = LocalDate.now(clock)
            save(
                erikoistuvaUserId,
                KouluttajavaltuutusDTO(
                    alkamispaiva = tanaan,
                    paattymispaiva = tanaan.plusMonths(6),
                    valtuutettu = KayttajaDTO(id = valtuutettuKayttajaId)
                )
            )
        }
    }
}
