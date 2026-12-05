package me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.payload;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record GroupDetails(
    UUID sid,
    String name,
    LocalDateTime createdAt,
    Long transactionCount,
    LocalDateTime firstTransactionDate,
    LocalDateTime lastTransactionDate,
    List<CurrencyTotals> totals
) {

  public record CurrencyTotals(
      String currency,
      BigDecimal income,
      BigDecimal expense,
      BigDecimal transfersIn,
      BigDecimal transfersOut,
      BigDecimal netIncomeExpense
  ) {
  }
}
