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
        log.debug("Cleaning asiakirja content for teoriakoulutus with id: $teoriakoulutusId")
        val updatedIds = asiakirjaRepository.updateNimiByTeoriakoulutusId("", teoriakoulutusId)
        if( updatedIds.isEmpty() ) {
            return
        }
        log.debug("Cleaning asiakirja data: $updatedIds")
        asiakirjaDataRepository.updateDataByIds(byteArrayOf(), updatedIds)
    }
    override fun cleanAsiakirjaContentByTeoriakoulutus(teoriakoulutusIds: List<Long>) {
        log.debug("Cleaning asiakirja content for teoriakoulutus with id: $teoriakoulutusIds")
        val updatedIds = asiakirjaRepository.updateNimiByTeoriakoulutusIds("", teoriakoulutusIds)
        if( updatedIds.isEmpty() ) {
            return
        }
        log.debug("Cleaning asiakirja data: $updatedIds")
        asiakirjaDataRepository.updateDataByIds(byteArrayOf(), updatedIds)
    }

    override fun cleanAsiakirjaContentByTyoskentelyjakso(tyoskentelyjaksoId: Long) {
        log.debug("Cleaning asiakirja content for tyoskentelyjakso with id: $tyoskentelyjaksoId")
        val updatedIds = asiakirjaRepository.updateNimiByTyoskentelyjaksoId("", tyoskentelyjaksoId)
        if( updatedIds.isEmpty() ) {
            return
        }
        log.debug("Cleaning asiakirja data: $updatedIds")
        asiakirjaDataRepository.updateDataByIds(byteArrayOf(), updatedIds)
    }

    override fun cleanAsiakirjaContentByTyoskentelyjakso(tyoskentelyjaksoIds: List<Long>) {
        log.debug("Cleaning asiakirja content for tyoskentelyjakso with ids: ${tyoskentelyjaksoIds}")
        val updatedIds = asiakirjaRepository.updateNimiByTyoskentelyjaksoIds("", tyoskentelyjaksoIds)
        if( updatedIds.isEmpty() ) {
            return
        }
        log.debug("Cleaning asiakirja data: ${updatedIds}")
        asiakirjaDataRepository.updateDataByIds(byteArrayOf(), updatedIds)
    }
}
