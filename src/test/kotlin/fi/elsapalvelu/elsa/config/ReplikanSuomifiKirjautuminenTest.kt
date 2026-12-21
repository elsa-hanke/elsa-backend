package fi.elsapalvelu.elsa.config

import fi.elsapalvelu.elsa.domain.kayttaja.Authority
import fi.elsapalvelu.elsa.domain.kayttaja.Kayttaja
import fi.elsapalvelu.elsa.domain.kayttaja.KayttajatilinTila
import fi.elsapalvelu.elsa.domain.kayttaja.User
import fi.elsapalvelu.elsa.repository.kayttaja.KayttajaRepository
import fi.elsapalvelu.elsa.repository.kayttaja.OpintooikeusRepository
import fi.elsapalvelu.elsa.repository.kayttaja.UserRepository
import fi.elsapalvelu.elsa.security.VASTUUHENKILO
import fi.elsapalvelu.elsa.service.kayttaja.OpintooikeusService
import fi.elsapalvelu.elsa.service.kayttaja.UserService
import fi.elsapalvelu.elsa.service.kayttaja.kirjautuminen.KirjautumisenKayttooikeuspalvelu
import fi.elsapalvelu.elsa.service.kayttaja.kirjautuminen.KirjautumisenOpintotietopalvelu
import fi.elsapalvelu.elsa.service.kayttaja.kirjautuminen.Kirjautumiskutsupalvelu
import fi.elsapalvelu.elsa.service.kayttaja.kirjautuminen.Kirjautumispalvelu
import fi.elsapalvelu.elsa.service.kayttaja.kirjautuminen.ReplikanSuomifiKirjautuminen
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.env.YamlPropertySourceLoader
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Configuration
import org.springframework.core.io.ClassPathResource
import org.springframework.security.saml2.provider.service.registration.RelyingPartyRegistration
import java.util.Base64
import java.util.Optional
import javax.crypto.Cipher
import javax.crypto.IllegalBlockSizeException
import javax.crypto.spec.SecretKeySpec

class ReplikanSuomifiKirjautuminenTest {
    private val salausavain = ByteArray(16)
    private val salausmenetelma = "AES/CBC/PKCS5Padding"
    private val hetu = "010101-123N"
    private val testitunnistuspalvelu = "https://testi.apro.tunnistus.fi/idp1"
    private val kayttaja = User(id = "test-user")
    private val toinenKayttaja = User(id = "other-test-user")
    private val sallitutKayttajat = setOf("test-user", "other-test-user")
    private val rooli = Authority(name = VASTUUHENKILO)
    private val kayttajat = mock<UserRepository>()
    private val kayttajatilit = mock<KayttajaRepository>()
    private val opintooikeuspalvelu = mock<OpintooikeusService>()
    private val kayttajapalvelu = mock<UserService>()
    private val kutsupalvelu = mock<Kirjautumiskutsupalvelu>()
    private val opintotietopalvelu = mock<KirjautumisenOpintotietopalvelu>()
    private val context = ApplicationContextRunner()
        .withInitializer { context ->
            YamlPropertySourceLoader().load("replica", ClassPathResource("config/application-replica.yml"))
                .forEach(context.environment.propertySources::addLast)
        }
        .withUserConfiguration(
            BindingConfiguration::class.java, Kirjautumispalvelu::class.java,
            KirjautumisenKayttooikeuspalvelu::class.java, ReplikanSuomifiKirjautuminen::class.java
        )
        .withBean(UserRepository::class.java, { kayttajat })
        .withBean(KayttajaRepository::class.java, { kayttajatilit })
        .withBean(OpintooikeusService::class.java, { opintooikeuspalvelu })
        .withBean(OpintooikeusRepository::class.java, { mock() })
        .withBean(UserService::class.java, { kayttajapalvelu })
        .withBean(Kirjautumiskutsupalvelu::class.java, { kutsupalvelu })
        .withBean(KirjautumisenOpintotietopalvelu::class.java, { opintotietopalvelu })
        .withPropertyValues(
            "application.security.encoded-key=${Base64.getEncoder().encodeToString(salausavain)}",
            "application.security.secret-key-algorithm=AES",
            "application.security.cipher-algorithm=$salausmenetelma"
        )
    private val replika = context.withPropertyValues(
        "spring.profiles.active=dev,replica", "REPLICA_SUOMIFI_TEST_USER_IDS=${sallitutKayttajat.joinToString(",")}"
    )

    @Test
    fun `tarkka osuma sallituista kayttajista tarkistaa varsinaiset roolit`() {
        salaaHetu(kayttaja, hetu)
        salaaHetu(toinenKayttaja, "010101-456L")
        kayttaja.authorities.add(rooli)
        whenever(kayttajat.findAllById(sallitutKayttajat)).thenReturn(listOf(kayttaja, toinenKayttaja))
        whenever(kayttajatilit.findOneByUserIdWithAuthorities("test-user"))
            .thenReturn(Optional.of(Kayttaja(user = kayttaja, tila = KayttajatilinTila.AKTIIVINEN)))

        replika.run { context ->
            assertThat(context).hasSingleBean(ReplikanSuomifiKirjautuminen::class.java)
            val tulos = context.getBean(Kirjautumispalvelu::class.java).kirjaudu(rekisterointi(), hetu, null, "Testi", "Käyttäjä")

            assertThat(tulos.kayttaja.id).isEqualTo("test-user")
            assertThat(tulos.roolit).containsExactly(rooli)
            verify(kayttajat).findAllById(sallitutKayttajat)
            verify(opintooikeuspalvelu).checkOpintooikeusAndRoles(kayttaja)
            verifyNoInteractions(kayttajapalvelu, kutsupalvelu, opintotietopalvelu)
        }
    }

    @Test
    fun `passiivinen tili hylataan tarkasta osumasta huolimatta`() {
        salaaHetu(kayttaja, hetu)
        whenever(kayttajat.findAllById(sallitutKayttajat)).thenReturn(listOf(kayttaja))
        whenever(kayttajatilit.findOneByUserIdWithAuthorities("test-user"))
            .thenReturn(Optional.of(Kayttaja(user = kayttaja, tila = KayttajatilinTila.PASSIIVINEN)))

        replika.run { context ->
            assertThatThrownBy {
                context.getBean(Kirjautumispalvelu::class.java).kirjaudu(rekisterointi(), hetu, null, "Testi", "Käyttäjä")
            }.hasMessage(LoginException.TILI_PASSIVOITU.name)
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = ["", "010101-123n", "010101-123N "])
    fun `vain tarkka hetu kelpaa`(annettuHetu: String?) {
        salaaHetu(kayttaja, hetu)
        whenever(kayttajat.findAllById(sallitutKayttajat)).thenReturn(listOf(kayttaja))

        replika.run { context ->
            assertThatThrownBy {
                context.getBean(Kirjautumispalvelu::class.java).kirjaudu(rekisterointi(), annettuHetu, null, "Testi", "Käyttäjä")
            }.hasMessage(LoginException.EI_KAYTTO_OIKEUTTA.name)
            verifyNoInteractions(kayttajatilit, kayttajapalvelu, kutsupalvelu, opintotietopalvelu)
        }
    }

    @Test
    fun `useampi osuma estaa kirjautumisen`() {
        salaaHetu(kayttaja, hetu)
        salaaHetu(toinenKayttaja, hetu)
        whenever(kayttajat.findAllById(sallitutKayttajat)).thenReturn(listOf(kayttaja, toinenKayttaja))

        replika.run { context ->
            assertThatThrownBy {
                context.getBean(Kirjautumispalvelu::class.java).kirjaudu(rekisterointi(), hetu, null, "Testi", "Käyttäjä")
            }.hasMessage(LoginException.EI_KAYTTO_OIKEUTTA.name)
            verifyNoInteractions(kayttajatilit, kayttajapalvelu)
        }
    }

    @Test
    fun `viallinen salattu hetu estaa kirjautumisen vaikka yksi osuma loytyi`() {
        salaaHetu(kayttaja, hetu)
        salaaHetu(toinenKayttaja, hetu)
        toinenKayttaja.hetu = byteArrayOf(1)
        whenever(kayttajat.findAllById(sallitutKayttajat)).thenReturn(listOf(kayttaja, toinenKayttaja))

        replika.run { context ->
            assertThatThrownBy {
                context.getBean(Kirjautumispalvelu::class.java).kirjaudu(rekisterointi(), hetu, null, "Testi", "Käyttäjä")
            }.isInstanceOf(IllegalBlockSizeException::class.java)
            verifyNoInteractions(kayttajatilit, kayttajapalvelu)
        }
    }

    @Test
    fun `vieras tunnistuspalvelu hylataan ennen kayttajahakua`() {
        replika.run { context ->
            assertThatThrownBy {
                val muuRekisterointi = rekisterointi("https://idp.example")
                context.getBean(Kirjautumispalvelu::class.java).kirjaudu(muuRekisterointi, hetu, null, "Testi", "Käyttäjä")
            }.hasMessage(LoginException.EI_KAYTTO_OIKEUTTA.name)
            verifyNoInteractions(kayttajat, kayttajapalvelu)
        }
    }

    @Test
    fun `tyhja sallittujen kayttajien lista estaa kirjautumisen`() {
        context.withPropertyValues("spring.profiles.active=dev,replica", "REPLICA_SUOMIFI_TEST_USER_IDS=").run { context ->
            assertThatThrownBy {
                context.getBean(Kirjautumispalvelu::class.java).kirjaudu(rekisterointi(), hetu, null, "Testi", "Käyttäjä")
            }.hasMessage(LoginException.EI_KAYTTO_OIKEUTTA.name)
            verifyNoInteractions(kayttajat, kayttajapalvelu)
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["dev", "replica", "prod"])
    fun `testihakua ei oteta kayttoon yksittaisella profiililla`(profiili: String) {
        context.withPropertyValues("spring.profiles.active=$profiili", "REPLICA_SUOMIFI_TEST_USER_IDS=test-user").run {
            assertThat(it).hasSingleBean(Kirjautumispalvelu::class.java)
            assertThat(it).doesNotHaveBean(ReplikanSuomifiKirjautuminen::class.java)
        }
    }

    @Test
    fun `prod ja replica eivat saa olla aktiivisia yhdessa`() {
        context.withPropertyValues("spring.profiles.active=dev,replica,prod").run {
            assertThat(it).hasFailed()
            assertThat(it.startupFailure).hasRootCauseMessage("The replica profile cannot be used with prod")
        }
    }

    private fun salaaHetu(kayttaja: User, arvo: String) {
        val salain = Cipher.getInstance(salausmenetelma)
        salain.init(Cipher.ENCRYPT_MODE, SecretKeySpec(salausavain, "AES"))
        kayttaja.hetu = salain.doFinal(arvo.toByteArray(Charsets.UTF_8))
        kayttaja.initVector = salain.iv
    }

    private fun rekisterointi(tunnistuspalvelu: String = testitunnistuspalvelu): RelyingPartyRegistration =
        RelyingPartyRegistration.withRegistrationId(SUOMIFI_REGISTRATION_ID)
            .assertingPartyMetadata {
                it.entityId(tunnistuspalvelu).singleSignOnServiceLocation("https://idp.example/sso")
            }.build()

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(ApplicationProperties::class)
    class BindingConfiguration
}
