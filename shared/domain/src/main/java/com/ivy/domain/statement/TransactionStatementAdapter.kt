package com.ivy.domain.statement

import com.ivy.data.model.Expense
import com.ivy.data.model.Income
import com.ivy.data.model.Transaction
import com.ivy.data.model.Transfer
import java.math.BigDecimal

/**
 * Adapts Ivy's existing transaction domain model to the statement engine.
 * BigDecimal.valueOf avoids introducing additional binary floating-point
 * arithmetic during aggregation; the legacy source model itself stores Double.
 */
fun Transaction.toStatementTransaction(): StatementTransaction {
    val type = when (this) {
        is Income -> StatementTransactionType.INCOME
        is Expense -> StatementTransactionType.EXPENSE
        is Transfer -> StatementTransactionType.TRANSFER
    }
    val sourceMoney = when (this) {
        is Income -> StatementMoney(value.asset.code, BigDecimal.valueOf(value.amount.value))
        is Expense -> StatementMoney(value.asset.code, BigDecimal.valueOf(value.amount.value))
        is Transfer -> StatementMoney(fromValue.asset.code, BigDecimal.valueOf(fromValue.amount.value))
    }
    return when (this) {
        is Income -> StatementTransaction(
            id = id.value,
            type = type,
            occurredAt = time,
            settled = settled,
            sourceAccountId = account.value,
            sourceAmount = sourceMoney,
            categoryId = category?.value,
            isPlannedPayment = metadata.recurringRuleId != null,
        )
        is Expense -> StatementTransaction(
            id = id.value,
            type = type,
            occurredAt = time,
            settled = settled,
            sourceAccountId = account.value,
            sourceAmount = sourceMoney,
            categoryId = category?.value,
            isPlannedPayment = metadata.recurringRuleId != null,
        )
        is Transfer -> StatementTransaction(
            id = id.value,
            type = type,
            occurredAt = time,
            settled = settled,
            sourceAccountId = fromAccount.value,
            sourceAmount = sourceMoney,
            destinationAccountId = toAccount.value,
            destinationAmount = StatementMoney(
                toValue.asset.code,
                BigDecimal.valueOf(toValue.amount.value),
            ),
            categoryId = category?.value,
            isPlannedPayment = metadata.recurringRuleId != null,
        )
    }
}


/** Planned-payment records are transaction-ledger entries linked to a recurring rule. */
fun Transaction.toStatementPlannedPayment(): StatementPlannedPayment? {
    if (metadata.recurringRuleId == null) return null
    val mappedType = when (this) {
        is Income -> StatementTransactionType.INCOME
        is Expense -> StatementTransactionType.EXPENSE
        is Transfer -> StatementTransactionType.TRANSFER
    }
    val accountId = when (this) {
        is Income -> account.value
        is Expense -> account.value
        is Transfer -> fromAccount.value
    }
    val money = when (this) {
        is Income -> StatementMoney(value.asset.code, BigDecimal.valueOf(value.amount.value))
        is Expense -> StatementMoney(value.asset.code, BigDecimal.valueOf(value.amount.value))
        is Transfer -> StatementMoney(fromValue.asset.code, BigDecimal.valueOf(fromValue.amount.value))
    }
    val dueDate = metadata.paidForDateTime ?: time
    return StatementPlannedPayment(
        transactionId = id.value,
        title = title?.value,
        type = mappedType,
        accountId = accountId,
        amount = money,
        dueDate = dueDate,
        status = StatementPlannedPaymentStatus.UPCOMING,
        completedAt = time.takeIf { settled },
    )
}
