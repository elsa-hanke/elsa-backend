package fi.elsapalvelu.elsa.service.kayttaja.kirjautuminen

import fi.elsapalvelu.elsa.config.ApplicationProperties
import fi.elsapalvelu.elsa.config.LoginException
import fi.elsapalvelu.elsa.repository.kayttaja.UserRepository
import org.springframework.context.annotation.Profile
import org.springframework.security.saml2.provider.service.registration.RelyingPartyRegistration
import org.springframework.stereotype.Service
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.IvParameterSpec

private const val SUOMIFI_TESTI_TUNNISTUSPALVELU = "https://testi.apro.tunnistus.fi/idp1"

@Service
@Profile("dev & replica & !prod")
class ReplikanSuomifiKirjautuminen(
    private val kayttajat: UserRepository,
    asetukset: ApplicationProperties
) {
    private val testikayttajat = asetukset.getSecurity().getSuomifi().replicaTestUserIds

    internal fun haeKayttajatunnus(
        rekisterointi: RelyingPartyRegistration, salain: Cipher, salausavain: SecretKey, hetu: String?
    ): String {
        if (rekisterointi.assertingPartyMetadata.entityId != SUOMIFI_TESTI_TUNNISTUSPALVELU ||
            hetu.isNullOrBlank() || testikayttajat.isEmpty()
        ) {
            throw Exception(LoginException.EI_KAYTTO_OIKEUTTA.name)
        }

        val osumat = kayttajat.findAllById(testikayttajat).filter { kayttaja ->
            val salattuHetu = kayttaja.hetu ?: return@filter false
            val alustusvektori = checkNotNull(kayttaja.initVector) { "Salatun henkilötunnuksen alustusvektori puuttuu" }
            salain.init(Cipher.DECRYPT_MODE, salausavain, IvParameterSpec(alustusvektori))
            salain.doFinal(salattuHetu).toString(Charsets.UTF_8) == hetu
        }
        return osumat.singleOrNull()?.id ?: throw Exception(LoginException.EI_KAYTTO_OIKEUTTA.name)
    }
}
