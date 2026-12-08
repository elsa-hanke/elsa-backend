package fi.elsapalvelu.elsa.web.rest

import fi.elsapalvelu.elsa.cleanup.OpintooikeusCleanupOrchestrator
import org.slf4j.LoggerFactory
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("/private/api")
class CleanupResource(
    private val cleanupOrchestrator: OpintooikeusCleanupOrchestrator
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @GetMapping("/cleanup/{opintooikeusId}")
    fun cleanupByOpintooikeusId(@PathVariable opintooikeusId: Long): ResponseEntity<String> {
        // This endpoint is for testing purposes only. It should not be used in production.
        // It will clear all data from the database.
        try {
            cleanupOrchestrator.clearContent(opintooikeusId)
            return ResponseEntity.ok("Cleanup completed for opintooikeus with id: $opintooikeusId")
        } catch (exception: Exception) {
            log.error("Cleanup failed for opintooikeus with id: $opintooikeusId", exception)
            throw exception
        }
    }

    @GetMapping("/cleanup")
    fun cleanup(@RequestParam("size", defaultValue = "500") size: Int): ResponseEntity<String> {
        // This endpoint is for testing purposes only. It should not be used in production.
        // It will clear all data from the database.
        try {
            cleanupOrchestrator.clearExpiredOpintooikeusContent(size)
            return ResponseEntity.ok("Cleanup completed for expired opintooikeus content")
        } catch (exception: Exception) {
            log.error("Cleanup failed for expired opintooikeus content", exception)
            throw exception
        }
    }


}
