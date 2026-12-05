package me.ferreira.graveto.moneytracker.transactions.web.dto.response.transactiongroup;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.payload.GroupDetails;

public record TransactionGroupSummaryResponseDto(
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

  public static TransactionGroupSummaryResponseDto from(final GroupDetails groupDetails) {
    final List<CurrencyTotals> totals = groupDetails.totals().stream()
        .map(currencyTotals -> new CurrencyTotals(
            currencyTotals.currency(),
            currencyTotals.income(),
            currencyTotals.expense(),
            currencyTotals.transfersIn(),
            currencyTotals.transfersOut(),
            currencyTotals.netIncomeExpense()
        ))
        .toList();

    return new TransactionGroupSummaryResponseDto(
        groupDetails.sid(),
        groupDetails.name(),
        groupDetails.createdAt(),
        groupDetails.transactionCount(),
        groupDetails.firstTransactionDate(),
        groupDetails.lastTransactionDate(),
        totals
    );
  }

}
