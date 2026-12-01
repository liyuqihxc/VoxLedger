package com.liyuqihxc.voxledger.ui.transactions

import com.liyuqihxc.voxledger.model.TransactionDraft
import com.liyuqihxc.voxledger.model.TransactionType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TransactionEditorTest {
    @Test
    fun manualDraftAllowsAnEmptyNoteButRequiresAnAmountAndDate() {
        val entry = TransactionDraft(
            TransactionType.EXPENSE, 1_500, "food", "", LocalDate.of(2026, 1, 1),
        )
        assertTrue(entry.isReadyToSave())
        assertFalse(entry.copy(amountCents = null).isReadyToSave())
        assertFalse(entry.copy(amountCents = 0).isReadyToSave())
        assertFalse(entry.copy(amountCents = -50).isReadyToSave())
        assertFalse(entry.copy(date = null).isReadyToSave())
    }
}
