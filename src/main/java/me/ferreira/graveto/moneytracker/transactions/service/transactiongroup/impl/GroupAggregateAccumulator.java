package me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.impl;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import me.ferreira.graveto.common.domain.Currency;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionType;
import me.ferreira.graveto.moneytracker.transactions.domain.projection.TransactionGroupAggregateProjection;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.payload.GroupDetails.CurrencyTotals;

class GroupAggregateAccumulator {

  private GroupAggregateAccumulator() {
  }

  public record GroupAggregate(
      long transactionCount,
      LocalDateTime firstTransactionDate,
      LocalDateTime lastTransactionDate,
      List<CurrencyTotals> totals
  ) {

    public static final GroupAggregate EMPTY = new GroupAggregate(0, null, null, List.of());
  }

  public static Map<UUID, GroupAggregate> accumulate(final List<TransactionGroupAggregateProjection> projections) {

    final Map<UUID, GroupAccumulator> accumulatorsByGroupSid = new HashMap<>();

    for (final TransactionGroupAggregateProjection projection : projections) {

      accumulatorsByGroupSid
          .computeIfAbsent(projection.getGroupSid(), groupSid -> new GroupAccumulator())
          .add(projection);
    }

    return accumulatorsByGroupSid.entrySet().stream()
        .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().toAggregate()));
  }

  private static final class GroupAccumulator {

    private long transactionCount;
    private LocalDateTime firstTransactionDate;
    private LocalDateTime lastTransactionDate;
    private final Map<Currency, Map<TransactionType, BigDecimal>> amountsByTypeByCurrency =
        new TreeMap<>(Comparator.comparing(Currency::name));

    private void add(final TransactionGroupAggregateProjection projection) {

      transactionCount += projection.getNumberOfTransactions();
      firstTransactionDate = earliest(firstTransactionDate, projection.getFirstTransactionDate());
      lastTransactionDate = latest(lastTransactionDate, projection.getLastTransactionDate());

      if (projection.getType().isValidCashFlow()) {
        amountsByTypeByCurrency
            .computeIfAbsent(projection.getCurrency(), currency -> new EnumMap<>(TransactionType.class))
            .merge(projection.getType(), projection.getTotalAmount(), BigDecimal::add);
      }
    }

    private GroupAggregate toAggregate() {

      final List<CurrencyTotals> totals = amountsByTypeByCurrency.entrySet().stream()
          .map(entry -> toCurrencyTotals(entry.getKey(), entry.getValue()))
          .toList();

      return new GroupAggregate(transactionCount, firstTransactionDate, lastTransactionDate, totals);
    }

    private static CurrencyTotals toCurrencyTotals(final Currency currency,
                                             final Map<TransactionType, BigDecimal> amountsByType) {

      final BigDecimal income = amountsByType.getOrDefault(TransactionType.INCOME, BigDecimal.ZERO);
      final BigDecimal expense = amountsByType.getOrDefault(TransactionType.EXPENSE, BigDecimal.ZERO);

      return new CurrencyTotals(
          currency.name(),
          income,
          expense,
          amountsByType.getOrDefault(TransactionType.TRANSFER_IN, BigDecimal.ZERO),
          amountsByType.getOrDefault(TransactionType.TRANSFER_OUT, BigDecimal.ZERO),
          income.subtract(expense)
      );
    }

    private static LocalDateTime earliest(final LocalDateTime current, final LocalDateTime candidate) {
      return current == null || candidate.isBefore(current) ? candidate : current;
    }

    private static LocalDateTime latest(final LocalDateTime current, final LocalDateTime candidate) {
      return current == null || candidate.isAfter(current) ? candidate : current;
    }
  }

}
