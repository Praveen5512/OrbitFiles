package com.orbitfiles.app.domain.engine

import com.orbitfiles.app.domain.model.CustomRule
import com.orbitfiles.app.domain.model.DateOperator
import com.orbitfiles.app.domain.model.FileCategory
import com.orbitfiles.app.domain.model.FilenameOperator
import com.orbitfiles.app.domain.model.RuleCondition
import com.orbitfiles.app.domain.model.RuleLogic
import com.orbitfiles.app.domain.model.ScannedFile
import com.orbitfiles.app.domain.model.SizeOperator
import com.orbitfiles.app.domain.model.TimestampSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class RuleEvaluatorTest {

    private val zone = ZoneId.of("UTC")

    private fun sampleFile(
        name: String = "Invoice_Q3_2024.pdf",
        category: FileCategory = FileCategory.DOCUMENTS_PDF,
        ext: String = "pdf",
        sizeBytes: Long = 2_000_000L,
        createdMillis: Long = LocalDateTime.of(2026, 11, 20, 14, 30).atZone(zone).toInstant().toEpochMilli()
    ) = ScannedFile(
        uriString = "content://doc/$name",
        parentUriString = "content://tree/src",
        documentId = name,
        relativePath = name,
        name = name,
        extension = ext,
        mimeType = "application/pdf",
        category = category,
        sizeBytes = sizeBytes,
        createdTimestampMillis = createdMillis,
        timestampSource = TimestampSource.LAST_MODIFIED,
        lastModifiedMillis = createdMillis
    )

    @Test
    fun `evaluates AND and OR logic across all four signal types`() {
        val ruleAnd = CustomRule(
            id = 1L,
            name = "Work Invoices",
            logic = RuleLogic.AND,
            conditions = listOf(
                RuleCondition.FileTypeCondition(extensions = setOf("pdf")),
                RuleCondition.FilenameCondition(FilenameOperator.CONTAINS, "invoice"),
                RuleCondition.FileSizeCondition(SizeOperator.LESS_THAN, maxBytes = 5_000_000L),
                RuleCondition.CreatedDateCondition(
                    operator = DateOperator.TIME_OF_DAY_WINDOW,
                    startMinuteOfDay = 9 * 60,
                    endMinuteOfDay = 18 * 60
                )
            ),
            destinationTreeUri = "content://dest/invoices"
        )
        assertTrue(RuleEvaluator.matches(ruleAnd, sampleFile(), zone))
        assertFalse(RuleEvaluator.matches(ruleAnd, sampleFile(sizeBytes = 10_000_000L), zone))

        val ruleOr = ruleAnd.copy(logic = RuleLogic.OR)
        assertTrue(RuleEvaluator.matches(ruleOr, sampleFile(name = "photo.jpg", ext = "jpg", sizeBytes = 10_000_000L), zone))
    }

    @Test
    fun `supports midnight wrap-around time-of-day window and safe invalid regex`() {
        val nightWindow = RuleCondition.CreatedDateCondition(
            operator = DateOperator.TIME_OF_DAY_WINDOW,
            startMinuteOfDay = 22 * 60,
            endMinuteOfDay = 6 * 60
        )
        val at2330 = LocalDateTime.of(2026, 11, 20, 23, 30).atZone(zone).toInstant().toEpochMilli()
        val at0300 = LocalDateTime.of(2026, 11, 21, 3, 0).atZone(zone).toInstant().toEpochMilli()
        val at1200 = LocalDateTime.of(2026, 11, 21, 12, 0).atZone(zone).toInstant().toEpochMilli()

        assertTrue(RuleEvaluator.evaluateCondition(nightWindow, sampleFile(createdMillis = at2330), zone))
        assertTrue(RuleEvaluator.evaluateCondition(nightWindow, sampleFile(createdMillis = at0300), zone))
        assertFalse(RuleEvaluator.evaluateCondition(nightWindow, sampleFile(createdMillis = at1200), zone))

        val invalidRegex = RuleCondition.FilenameCondition(FilenameOperator.REGEX, "[unclosed(")
        assertFalse(RuleEvaluator.evaluateCondition(invalidRegex, sampleFile(), zone))
    }
}
