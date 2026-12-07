package fi.elsapalvelu.elsa.web.rest.helpers

import fi.elsapalvelu.elsa.domain.kayttaja.Kayttaja
import fi.elsapalvelu.elsa.domain.kayttaja.User
import fi.elsapalvelu.elsa.domain.kayttaja.KayttajatilinTila
import fi.elsapalvelu.elsa.web.rest.common.KayttajaResourceWithMockUserIT
import jakarta.persistence.EntityManager

object KayttajaHelper {
    const val DEFAULT_ID = "c47f46ad-21c4-47e8-9c7c-ba44f60c8bae"
    const val DEFAULT_EMAIL = "john.doe@example.com"
    const val DEFAULT_AVATAR_AS_STRING = "AA=="
    private const val UPDATED_NIMI = "BBBBBBBBBB"
    const val DEFAULT_NIMIKE = "DEFAULT_NIMIKE"

    fun valintalistanKentat(kayttaja: Kayttaja) = mapOf(
        "id" to kayttaja.id,
        "nimi" to kayttaja.getNimi(),
        "etunimi" to kayttaja.user?.firstName,
        "sukunimi" to kayttaja.user?.lastName,
        "sahkoposti" to kayttaja.user?.email,
        "nimike" to kayttaja.nimike
    )

    fun createEntity(em: EntityManager, user: User? = null): Kayttaja {
        val kayttaja = Kayttaja(
            nimike = DEFAULT_NIMIKE,
            tila = KayttajatilinTila.AKTIIVINEN
        )

        // Lisätään pakollinen tieto
        if (user == null) {
            val newUser = KayttajaResourceWithMockUserIT.createEntity()
            em.persist(newUser)
            em.flush()
            kayttaja.user = newUser
        } else {
            kayttaja.user = user
        }

        return kayttaja
    }

    fun createUpdatedEntity(
        em: EntityManager,
        nimi: String = UPDATED_NIMI
    ): Kayttaja {
        val kayttaja = Kayttaja(tila = KayttajatilinTila.AKTIIVINEN)

        // Lisätään pakollinen tieto
        val user = KayttajaResourceWithMockUserIT.createEntity(nimi)
        em.persist(user)
        em.flush()
        kayttaja.user = user

        return kayttaja
    }
}
