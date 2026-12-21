package fi.elsapalvelu.elsa.service.mail

import fi.elsapalvelu.elsa.domain.kayttaja.User
import fi.elsapalvelu.elsa.extensions.runAfterCommit
import fi.elsapalvelu.elsa.service.kayttaja.MailProperty
import fi.elsapalvelu.elsa.service.kayttaja.MailService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

@Service
class TransactionalMailService(
    private val mailService: MailService
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun sendEmailFromTemplate(
        user: User,
        cc: List<String>? = emptyList(),
        templateName: String,
        titleKey: String,
        titleProperties: Array<String> = emptyArray(),
        properties: Map<MailProperty, String>
    ) = afterCommit {
        mailService.sendEmailFromTemplate(user, cc, templateName, titleKey, titleProperties, properties)
    }

    fun sendEmailFromTemplate(
        to: String?,
        cc: List<String>? = emptyList(),
        templateName: String,
        titleKey: String,
        titleProperties: Array<String> = emptyArray(),
        properties: Map<MailProperty, String>
    ) = afterCommit {
        mailService.sendEmailFromTemplate(to, cc, templateName, titleKey, titleProperties, properties)
    }

    fun sendFeedbackEmail(
        to: String,
        cc: List<String>? = emptyList(),
        templateName: String,
        properties: Map<MailProperty, String>
    ) = afterCommit {
        mailService.sendFeedbackEmail(to, cc, templateName, properties)
    }

    private fun afterCommit(action: () -> Unit) = runAfterCommit(
        onImmediate = { log.debug("No active transaction, sending mail immediately") },
        action = action
    )
}
