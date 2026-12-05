package me.ferreira.graveto.moneytracker.transactions.domain.projection;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import me.ferreira.graveto.common.domain.Currency;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionType;

public interface TransactionGroupAggregateProjection {

  UUID getGroupSid();

  Currency getCurrency();

  TransactionType getType();

  LocalDateTime getFirstTransactionDate();

  LocalDateTime getLastTransactionDate();

  BigDecimal getTotalAmount();

  Long getNumberOfTransactions();

}
