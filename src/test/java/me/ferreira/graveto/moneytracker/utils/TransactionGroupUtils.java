package me.ferreira.graveto.moneytracker.utils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import me.ferreira.graveto.common.domain.Currency;
import me.ferreira.graveto.moneytracker.transactions.domain.Transaction;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionGroup;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionType;
import me.ferreira.graveto.moneytracker.transactions.domain.projection.TransactionGroupAggregateProjection;

public class TransactionGroupUtils {

  public static TransactionGroup createGroup(final String name) {
    return TransactionGroup.create(name, UUID.randomUUID());
  }

  public static Transaction createTransaction(final TransactionGroup group) {
    final Transaction transaction = new Transaction();
    transaction.setSid(UUID.randomUUID());
    transaction.setTransactionGroup(group);
    return transaction;
  }

  public static TransactionGroupAggregateProjection createAggregate(final TransactionGroup group,
                                                                    final Currency currency,
                                                                    final TransactionType type,
                                                                    final String totalAmount,
                                                                    final long numberOfTransactions,
                                                                    final LocalDateTime firstTransactionDate,
                                                                    final LocalDateTime lastTransactionDate) {
    return new AggregateRow(group.getSid(), currency, type, firstTransactionDate, lastTransactionDate,
        new BigDecimal(totalAmount), numberOfTransactions);
  }

  private record AggregateRow(
      UUID groupSid,
      Currency currency,
      TransactionType type,
      LocalDateTime firstTransactionDate,
      LocalDateTime lastTransactionDate,
      BigDecimal totalAmount,
      Long numberOfTransactions
  ) implements TransactionGroupAggregateProjection {

    @Override
    public UUID getGroupSid() {
      return groupSid;
    }

    @Override
    public Currency getCurrency() {
      return currency;
    }

    @Override
    public TransactionType getType() {
      return type;
    }

    @Override
    public LocalDateTime getFirstTransactionDate() {
      return firstTransactionDate;
    }

    @Override
    public LocalDateTime getLastTransactionDate() {
      return lastTransactionDate;
    }

    @Override
    public BigDecimal getTotalAmount() {
      return totalAmount;
    }

    @Override
    public Long getNumberOfTransactions() {
      return numberOfTransactions;
    }
  }

}
