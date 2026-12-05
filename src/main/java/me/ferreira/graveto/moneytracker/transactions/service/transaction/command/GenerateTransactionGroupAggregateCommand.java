package me.ferreira.graveto.moneytracker.transactions.service.transaction.command;

import java.util.List;
import java.util.UUID;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionGroup;

public record GenerateTransactionGroupAggregateCommand(
    UUID userSid,
    List<TransactionGroup> transactionGroups
) {
}
