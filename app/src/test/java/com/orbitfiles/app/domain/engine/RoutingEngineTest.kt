package com.orbitfiles.app.domain.engine

import com.orbitfiles.app.domain.model.AutoGroupMapping
import com.orbitfiles.app.domain.model.AutoGroupType
import com.orbitfiles.app.domain.model.CustomRule
import com.orbitfiles.app.domain.model.FileCategory
import com.orbitfiles.app.domain.model.FilenameOperator
import com.orbitfiles.app.domain.model.RouteTier
import com.orbitfiles.app.domain.model.RuleCondition
import com.orbitfiles.app.domain.model.RuleLogic
import com.orbitfiles.app.domain.model.ScannedFile
import com.orbitfiles.app.domain.model.TimestampSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutingEngineTest {

    private val engine = RoutingEngine()

    private fun docFile(name: String, sizeBytes: Long = 1024L, activeWrite: Boolean = false) = ScannedFile(
        uriString = "content://src/$name",
        parentUriString = "content://src",
        documentId = name,
        relativePath = name,
        name = name,
        extension = FileClassifier.extractExtension(name),
        mimeType = "application/pdf",
        category = FileClassifier.classifyCategory(name),
        sizeBytes = sizeBytes,
        createdTimestampMillis = 1000L,
        timestampSource = TimestampSource.LAST_MODIFIED,
        lastModifiedMillis = 1000L,
        isProbablyBeingWritten = activeWrite
    )

    @Test
    fun `custom rule overrides auto-group automatically when prompt toggle is off`() {
        val customRule = CustomRule(
            id = 1L,
            name = "Tax Invoices",
            logic = RuleLogic.AND,
            conditions = listOf(RuleCondition.FilenameCondition(FilenameOperator.CONTAINS, "invoice")),
            destinationTreeUri = "content://dest/tax",
            destinationDisplayName = "/Documents/Tax"
        )
        val mappings = mapOf(
            AutoGroupType.PDFS_DOCUMENTS to AutoGroupMapping(
                sourceFolderId = 1L,
                groupType = AutoGroupType.PDFS_DOCUMENTS,
                destinationTreeUri = "content://dest/pdfs",
                destinationDisplayName = "/Documents/PDFs"
            )
        )

        val plan = engine.buildPlan(
            sourceFolderId = 1L,
            scannedFiles = listOf(docFile("invoice_2026.pdf")),
            customRules = listOf(customRule),
            autoGroupMappings = mappings,
            enabledAutoGroups = AutoGroupType.entries.toSet(),
            selectedAutoGroups = setOf(AutoGroupType.PDFS_DOCUMENTS),
            selectedCustomRuleIds = setOf(1L),
            promptOnCustomVsAutoConflict = false
        )

        assertTrue(plan.collisions.isEmpty())
        assertEquals(1, plan.plannedMoves.size)
        assertEquals(RouteTier.CUSTOM_RULE, plan.plannedMoves.first().winningCandidate.tier)
        assertEquals("content://dest/tax", plan.plannedMoves.first().winningCandidate.destinationTreeUri)
    }

    @Test
    fun `equal-tier custom rules pointing to different destinations trigger collision and bulk resolution`() {
        val r1 = CustomRule(
            id = 1L,
            name = "Work Docs",
            logic = RuleLogic.AND,
            conditions = listOf(RuleCondition.FilenameCondition(FilenameOperator.CONTAINS, "pitch")),
            destinationTreeUri = "content://dest/work",
            destinationDisplayName = "/Work"
        )
        val r2 = CustomRule(
            id = 2L,
            name = "Client Alpha",
            logic = RuleLogic.AND,
            conditions = listOf(RuleCondition.FileTypeCondition(extensions = setOf("pdf"))),
            destinationTreeUri = "content://dest/alpha",
            destinationDisplayName = "/ClientAlpha"
        )

        val files = listOf(docFile("pitch_v1.pdf"), docFile("pitch_v2.pdf"))
        val unresolvedPlan = engine.buildPlan(
            sourceFolderId = 1L,
            scannedFiles = files,
            customRules = listOf(r1, r2),
            autoGroupMappings = emptyMap(),
            enabledAutoGroups = AutoGroupType.entries.toSet(),
            selectedAutoGroups = emptySet(),
            selectedCustomRuleIds = setOf(1L, 2L),
            promptOnCustomVsAutoConflict = false
        )

        assertEquals(2, unresolvedPlan.collisions.size)
        assertEquals(0, unresolvedPlan.plannedMoves.size)

        val sig = unresolvedPlan.collisions.first().signatureKey
        val resolvedPlan = engine.buildPlan(
            sourceFolderId = 1L,
            scannedFiles = files,
            customRules = listOf(r1, r2),
            autoGroupMappings = emptyMap(),
            enabledAutoGroups = AutoGroupType.entries.toSet(),
            selectedAutoGroups = emptySet(),
            selectedCustomRuleIds = setOf(1L, 2L),
            promptOnCustomVsAutoConflict = false,
            resolutions = CollisionResolutions(signatureWinningRouteId = mapOf(sig to "rule:2"))
        )

        assertTrue(resolvedPlan.collisions.isEmpty())
        assertEquals(2, resolvedPlan.plannedMoves.size)
        assertTrue(resolvedPlan.plannedMoves.all { it.winningCandidate.destinationTreeUri == "content://dest/alpha" })
    }

    @Test
    fun `same destination across two rules is NOT a collision and active writes are skipped`() {
        val r1 = CustomRule(
            id = 1L,
            name = "Rule A",
            logic = RuleLogic.AND,
            conditions = listOf(RuleCondition.FilenameCondition(FilenameOperator.CONTAINS, "report")),
            destinationTreeUri = "content://dest/shared/",
            destinationDisplayName = "/Shared"
        )
        val r2 = CustomRule(
            id = 2L,
            name = "Rule B",
            logic = RuleLogic.AND,
            conditions = listOf(RuleCondition.FileTypeCondition(categories = setOf(FileCategory.DOCUMENTS_PDF))),
            destinationTreeUri = "content://dest/shared",
            destinationDisplayName = "/Shared"
        )

        val plan = engine.buildPlan(
            sourceFolderId = 1L,
            scannedFiles = listOf(
                docFile("report.pdf"),
                docFile("downloading.pdf", activeWrite = true)
            ),
            customRules = listOf(r1, r2),
            autoGroupMappings = emptyMap(),
            enabledAutoGroups = AutoGroupType.entries.toSet(),
            selectedAutoGroups = emptySet(),
            selectedCustomRuleIds = setOf(1L, 2L),
            promptOnCustomVsAutoConflict = false
        )

        assertTrue(plan.collisions.isEmpty())
        assertEquals(1, plan.plannedMoves.size)
        assertEquals(1, plan.skippedActiveWriteFiles.size)
    }
}
