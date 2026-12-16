package fi.elsapalvelu.elsa.cleanup

import fi.elsapalvelu.elsa.domain.kayttaja.Asiakirja
import fi.elsapalvelu.elsa.repository.kayttaja.AsiakirjaDataRepository
import fi.elsapalvelu.elsa.repository.kayttaja.AsiakirjaRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional


interface AsiakirjaCleanupService {
    fun cleanAsiakirjaContent(asiakirja: Asiakirja?)
    fun cleanAsiakirjaContents(asiakirjat: Set<Asiakirja>)
    fun cleanAsiakirjaContentByTeoriakoulutus(teoriakoulutusId: Long)
    fun cleanAsiakirjaContentByTyoskentelyjakso(tyoskentelyjaksoId: Long)
    fun cleanAsiakirjaContentByTyoskentelyjakso(tyoskentelyjaksoIds: List<Long>)
    fun cleanAsiakirjaContentByTeoriakoulutus(teoriakoulutusIds: List<Long>)
}

@Component
class AsiakirjaCleanupServiceImpl(private val asiakirjaRepository: AsiakirjaRepository, private val asiakirjaDataRepository: AsiakirjaDataRepository): AsiakirjaCleanupService {

    private final val log = LoggerFactory.getLogger(AsiakirjaCleanupServiceImpl::class.java)

    @Transactional(propagation = Propagation.MANDATORY)
    override fun cleanAsiakirjaContents(asiakirjat: Set<Asiakirja>) {
        if(asiakirjat.isEmpty()) {
            return
        }
        asiakirjat.forEach { cleanAsiakirjaContent(it) }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    override fun cleanAsiakirjaContent(asiakirja: Asiakirja?) {
        if (asiakirja == null) {
            return
        }
        log.debug("Cleaning asiakirja content for asiakirja with id: ${asiakirja.id}")
        asiakirjaDataRepository.updateDataById(byteArrayOf(), asiakirja.asiakirjaData?.id ?: return)
        asiakirja.nimi = ""
        asiakirjaRepository.save(asiakirja)

    }
    override fun cleanAsiakirjaContentByTeoriakoulutus(teoriakoulutusId: Long) {
        cleanAsiakirjaContentsFor("teoriakoulutus with id: $teoriakoulutusId") {
            asiakirjaRepository.updateNimiByTeoriakoulutusId("", teoriakoulutusId)
        }
    }

    override fun cleanAsiakirjaContentByTeoriakoulutus(teoriakoulutusIds: List<Long>) {
        cleanAsiakirjaContentsFor("teoriakoulutus with id: $teoriakoulutusIds") {
            asiakirjaRepository.updateNimiByTeoriakoulutusIds("", teoriakoulutusIds)
        }
    }

    override fun cleanAsiakirjaContentByTyoskentelyjakso(tyoskentelyjaksoId: Long) {
        cleanAsiakirjaContentsFor("tyoskentelyjakso with id: $tyoskentelyjaksoId") {
            asiakirjaRepository.updateNimiByTyoskentelyjaksoId("", tyoskentelyjaksoId)
        }
    }

    override fun cleanAsiakirjaContentByTyoskentelyjakso(tyoskentelyjaksoIds: List<Long>) {
        cleanAsiakirjaContentsFor("tyoskentelyjakso with ids: $tyoskentelyjaksoIds") {
            asiakirjaRepository.updateNimiByTyoskentelyjaksoIds("", tyoskentelyjaksoIds)
        }
    }

    private fun cleanAsiakirjaContentsFor(
        description: String,
        updateAsiakirjaNames: () -> List<Long>
    ) {
        log.debug("Cleaning asiakirja content for $description")
        val updatedIds = updateAsiakirjaNames()
        if (updatedIds.isEmpty()) {
            return
        }
        log.debug("Cleaning asiakirja data: $updatedIds")
        asiakirjaDataRepository.updateDataByIds(byteArrayOf(), updatedIds)
    }
}
