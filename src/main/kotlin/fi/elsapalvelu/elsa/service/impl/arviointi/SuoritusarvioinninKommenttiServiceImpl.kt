package fi.elsapalvelu.elsa.service.impl.arviointi

import fi.elsapalvelu.elsa.required

import fi.elsapalvelu.elsa.domain.arviointi.Suoritusarviointi
import fi.elsapalvelu.elsa.domain.kayttaja.Kayttaja
import fi.elsapalvelu.elsa.repository.kayttaja.KayttajaRepository
import fi.elsapalvelu.elsa.repository.arviointi.SuoritusarvioinninKommenttiRepository
import fi.elsapalvelu.elsa.repository.arviointi.SuoritusarviointiRepository
import fi.elsapalvelu.elsa.service.kayttaja.MailProperty
import fi.elsapalvelu.elsa.service.kayttaja.MailService
import fi.elsapalvelu.elsa.service.arviointi.SuoritusarvioinninKommenttiService
import fi.elsapalvelu.elsa.service.dto.arviointi.SuoritusarvioinninKommenttiDTO
import fi.elsapalvelu.elsa.service.mapper.kayttaja.KayttajaMapper
import fi.elsapalvelu.elsa.service.mapper.arviointi.SuoritusarvioinninKommenttiMapper
import fi.elsapalvelu.elsa.web.rest.errors.BadRequestAlertException
import org.springframework.http.HttpStatus
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException
import java.util.*

private const val ENTITY_NAME = "suoritusarvioinnin_kommentti"

@Service
@Transactional
class SuoritusarvioinninKommenttiServiceImpl(
    private val suoritusarvioinninKommenttiRepository: SuoritusarvioinninKommenttiRepository,
    private val kayttajaRepository: KayttajaRepository,
    private val suoritusarviointiRepository: SuoritusarviointiRepository,
    private val suoritusarvioinninKommenttiMapper: SuoritusarvioinninKommenttiMapper,
    private val kayttajaMapper: KayttajaMapper,
    private val mailService: MailService
) : SuoritusarvioinninKommenttiService {

    override fun save(
        suoritusarvioinninKommenttiDTO: SuoritusarvioinninKommenttiDTO,
        userId: String
    ): SuoritusarvioinninKommenttiDTO {
        if (suoritusarvioinninKommenttiDTO.id != null) {
            throw BadRequestAlertException(
                "Uusi suoritusarvioinnin kommentti ei saa sisältää id:tä",
                ENTITY_NAME,
                "idexists"
            )
        }
        val kayttaja = haeKayttaja(userId)
        val kayttajaDTO = kayttajaMapper.toDto(kayttaja)

        if (suoritusarvioinninKommenttiDTO.kommentoija != null &&
            suoritusarvioinninKommenttiDTO.kommentoija != kayttajaDTO
        ) {
            throw AccessDeniedException("Kommenttia voi lisätä vain omana itsenään.")
        }

        val suoritusarviointi = suoritusarviointiRepository
            .findOneById(suoritusarvioinninKommenttiDTO.suoritusarviointiId.required())
            .orElseThrow { ResponseStatusException(HttpStatus.NOT_FOUND, "Suoritusarviointia ei löydy.") }
        tarkistaOsallisuus(kayttaja, suoritusarviointi)

        var suoritusarvioinninKommentti =
            suoritusarvioinninKommenttiMapper.toEntity(suoritusarvioinninKommenttiDTO)
        suoritusarvioinninKommentti.kommentoija = kayttaja
        suoritusarvioinninKommentti.suoritusarviointi = suoritusarviointi

        suoritusarvioinninKommentti =
            suoritusarvioinninKommenttiRepository.save(suoritusarvioinninKommentti)
        lahetaKommenttiIlmoitus(suoritusarviointi, kayttaja)
        return suoritusarvioinninKommenttiMapper.toDto(suoritusarvioinninKommentti)
    }

    override fun update(
        suoritusarviointiId: Long,
        suoritusarvioinninKommenttiDTO: SuoritusarvioinninKommenttiDTO,
        userId: String
    ): SuoritusarvioinninKommenttiDTO {
        val kommenttiId = suoritusarvioinninKommenttiDTO.id
            ?: throw BadRequestAlertException("Virheellinen id", ENTITY_NAME, "idnull")
        val kayttaja = haeKayttaja(userId)

        val existing = suoritusarvioinninKommenttiRepository.findById(kommenttiId)
            .orElseThrow { ResponseStatusException(HttpStatus.NOT_FOUND, "Kommenttia ei löydy.") }

        val existingSuoritusarviointi = existing.suoritusarviointi.required()
        val existingSuoritusarviointiId = existingSuoritusarviointi.id.required()
        if (existing.kommentoija?.id == null || existing.kommentoija?.id != kayttaja.id) {
            throw AccessDeniedException("Kommenttia voi muokata vain kommentin tekijä.")
        }
        if (existingSuoritusarviointiId != suoritusarviointiId ||
            (suoritusarvioinninKommenttiDTO.suoritusarviointiId != null &&
                suoritusarvioinninKommenttiDTO.suoritusarviointiId != existingSuoritusarviointiId)
        ) {
            throw AccessDeniedException("Kommentin suoritusarviointia ei voi muuttaa.")
        }
        tarkistaOsallisuus(kayttaja, existingSuoritusarviointi)

        existing.teksti = suoritusarvioinninKommenttiDTO.teksti
        existing.muokkausaika = suoritusarvioinninKommenttiDTO.muokkausaika

        val saved = suoritusarvioinninKommenttiRepository.save(existing)
        lahetaKommenttiIlmoitus(existingSuoritusarviointi, kayttaja)
        return suoritusarvioinninKommenttiMapper.toDto(saved)
    }

    private fun haeKayttaja(userId: String): Kayttaja =
        kayttajaRepository.findOneByUserId(userId)
            .orElseThrow { AccessDeniedException("Ei oikeutta käsitellä kommenttia.") }

    private fun tarkistaOsallisuus(kayttaja: Kayttaja, suoritusarviointi: Suoritusarviointi) {
        if (kayttaja != suoritusarviointi.arvioinninAntaja &&
            kayttaja != suoritusarviointi.tyoskentelyjakso?.opintooikeus?.erikoistuvaLaakari?.kayttaja
        ) {
            throw AccessDeniedException(
                "Kommentin lisääjän täytyy olla joko arviointipyynnön tehnyt tai arvioinnin antaja."
            )
        }
    }

    private fun lahetaKommenttiIlmoitus(suoritusarviointi: Suoritusarviointi, kayttaja: Kayttaja) {
        val user =
            if (kayttaja == suoritusarviointi.arvioinninAntaja) kayttajaRepository.findById(
                suoritusarviointi.tyoskentelyjakso?.opintooikeus?.erikoistuvaLaakari?.kayttaja?.id.required()
            ).get().user.required()
            else kayttajaRepository.findById(suoritusarviointi.arvioinninAntaja?.id.required())
                .get().user.required()
        mailService.sendEmailFromTemplate(
            user,
            templateName = "suoritusarvioinninKommenttiEmail.html",
            titleKey = "email.suoritusarvioinninkommentti.title",
            properties = mapOf(Pair(MailProperty.ID, suoritusarviointi.id.required().toString()))
        )
    }

    @Transactional(readOnly = true)
    override fun findAll(): List<SuoritusarvioinninKommenttiDTO> {
        return suoritusarvioinninKommenttiRepository.findAll()
            .map(suoritusarvioinninKommenttiMapper::toDto)
    }

    @Transactional(readOnly = true)
    override fun findOne(id: Long): Optional<SuoritusarvioinninKommenttiDTO> {
        return suoritusarvioinninKommenttiRepository.findById(id)
            .map(suoritusarvioinninKommenttiMapper::toDto)
    }

    override fun delete(id: Long) {
        suoritusarvioinninKommenttiRepository.deleteById(id)
    }
}
