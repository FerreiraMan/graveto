package me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import me.ferreira.graveto.common.domain.Currency;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionGroup;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionType;
import me.ferreira.graveto.moneytracker.transactions.domain.projection.TransactionGroupAggregateProjection;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.impl.GroupAggregateAccumulator.GroupAggregate;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.payload.GroupDetails.CurrencyTotals;
import me.ferreira.graveto.moneytracker.utils.TransactionGroupUtils;
import org.junit.jupiter.api.Test;

public class GroupAggregateAccumulatorTest {

  private static final LocalDateTime EARLY = LocalDateTime.of(2026, 1, 10, 12, 0);
  private static final LocalDateTime MIDDLE = LocalDateTime.of(2026, 6, 15, 12, 0);
  private static final LocalDateTime LATE = LocalDateTime.of(2026, 12, 20, 12, 0);

  private final TransactionGroup group = TransactionGroupUtils.createGroup("Christmas 2026");

  @Test
  void shouldReturnNothingWhenThereAreNoRows() {
    // Act
    final Map<UUID, GroupAggregate> result = GroupAggregateAccumulator.accumulate(List.of());

    // Assert
    assertThat(result).isEmpty();
  }

  @Test
  void shouldDeriveNetFromIncomeAndExpenseWhateverTheRowOrder() {
    // Arrange
    final TransactionGroupAggregateProjection expense =
        aggregateRow(Currency.EUR, TransactionType.EXPENSE, "30.00", 2, EARLY, MIDDLE);
    final TransactionGroupAggregateProjection income =
        aggregateRow(Currency.EUR, TransactionType.INCOME, "100.00", 1, MIDDLE, LATE);

    // Act
    final CurrencyTotals expenseFirst = onlyTotalOf(GroupAggregateAccumulator.accumulate(List.of(expense, income)));
    final CurrencyTotals incomeFirst = onlyTotalOf(GroupAggregateAccumulator.accumulate(List.of(income, expense)));

    // Assert
    for (final CurrencyTotals total : List.of(expenseFirst, incomeFirst)) {
      assertThat(total.currency()).isEqualTo("EUR");
      assertThat(total.income()).isEqualByComparingTo("100.00");
      assertThat(total.expense()).isEqualByComparingTo("30.00");
      assertThat(total.netIncomeExpense()).isEqualByComparingTo("70.00");
    }
  }

  @Test
  void shouldKeepEveryCurrencyAndSortThemByCode() {
    // Arrange
    final List<TransactionGroupAggregateProjection> rows = List.of(
        aggregateRow(Currency.USD, TransactionType.EXPENSE, "20.00", 1, EARLY, EARLY),
        aggregateRow(Currency.EUR, TransactionType.INCOME, "50.00", 1, EARLY, EARLY),
        aggregateRow(Currency.GBP, TransactionType.EXPENSE, "5.00", 1, EARLY, EARLY),
        aggregateRow(Currency.EUR, TransactionType.EXPENSE, "10.00", 1, EARLY, EARLY)
    );

    // Act
    final List<CurrencyTotals> totals = GroupAggregateAccumulator.accumulate(rows).get(group.getSid()).totals();

    // Assert
    assertThat(totals).extracting(CurrencyTotals::currency).containsExactly("EUR", "GBP", "USD");
    assertThat(totals.get(0).income()).isEqualByComparingTo("50.00");
    assertThat(totals.get(0).expense()).isEqualByComparingTo("10.00");
    assertThat(totals.get(0).netIncomeExpense()).isEqualByComparingTo("40.00");
    assertThat(totals.get(1).netIncomeExpense()).isEqualByComparingTo("-5.00");
    assertThat(totals.get(2).netIncomeExpense()).isEqualByComparingTo("-20.00");
  }

  @Test
  void shouldKeepTransfersApartFromTheNet() {
    // Arrange
    final List<TransactionGroupAggregateProjection> rows = List.of(
        aggregateRow(Currency.EUR, TransactionType.INCOME, "100.00", 1, EARLY, EARLY),
        aggregateRow(Currency.EUR, TransactionType.EXPENSE, "40.00", 1, EARLY, EARLY),
        aggregateRow(Currency.EUR, TransactionType.TRANSFER_IN, "7.00", 1, EARLY, EARLY),
        aggregateRow(Currency.EUR, TransactionType.TRANSFER_OUT, "9.00", 1, EARLY, EARLY)
    );

    // Act
    final CurrencyTotals total = onlyTotalOf(GroupAggregateAccumulator.accumulate(rows));

    // Assert
    assertThat(total.transfersIn()).isEqualByComparingTo("7.00");
    assertThat(total.transfersOut()).isEqualByComparingTo("9.00");
    assertThat(total.netIncomeExpense()).isEqualByComparingTo("60.00");
  }

  @Test
  void shouldDefaultMissingTypesToZero() {
    // Arrange
    final TransactionGroupAggregateProjection expense =
        aggregateRow(Currency.EUR, TransactionType.EXPENSE, "12.50", 1, EARLY, EARLY);

    // Act
    final CurrencyTotals total = onlyTotalOf(GroupAggregateAccumulator.accumulate(List.of(expense)));

    // Assert
    assertThat(total.income()).isEqualByComparingTo("0");
    assertThat(total.transfersIn()).isEqualByComparingTo("0");
    assertThat(total.transfersOut()).isEqualByComparingTo("0");
    assertThat(total.netIncomeExpense()).isEqualByComparingTo("-12.50");
  }

  @Test
  void shouldCountOpeningBalanceButLeaveItOutOfTheTotals() {
    // Arrange
    final List<TransactionGroupAggregateProjection> rows = List.of(
        aggregateRow(Currency.EUR, TransactionType.OPENING_BALANCE, "999.00", 1, EARLY, EARLY),
        aggregateRow(Currency.EUR, TransactionType.EXPENSE, "10.00", 2, MIDDLE, LATE)
    );

    // Act
    final GroupAggregate aggregate = GroupAggregateAccumulator.accumulate(rows).get(group.getSid());

    // Assert
    assertThat(aggregate.transactionCount()).isEqualTo(3);
    assertThat(aggregate.firstTransactionDate()).isEqualTo(EARLY);
    assertThat(aggregate.totals()).hasSize(1);
    assertThat(aggregate.totals().getFirst().expense()).isEqualByComparingTo("10.00");
    assertThat(aggregate.totals().getFirst().income()).isEqualByComparingTo("0");
  }

  @Test
  void shouldHaveNoTotalsWhenTheGroupOnlyHoldsAnOpeningBalance() {
    // Arrange
    final TransactionGroupAggregateProjection opening =
        aggregateRow(Currency.EUR, TransactionType.OPENING_BALANCE, "999.00", 1, EARLY, EARLY);

    // Act
    final GroupAggregate aggregate = GroupAggregateAccumulator.accumulate(List.of(opening)).get(group.getSid());

    // Assert
    assertThat(aggregate.transactionCount()).isEqualTo(1);
    assertThat(aggregate.totals()).isEmpty();
  }

  @Test
  void shouldSumCountsAndKeepTheEarliestAndLatestDatesAcrossRows() {
    // Arrange
    final List<TransactionGroupAggregateProjection> rows = List.of(
        aggregateRow(Currency.EUR, TransactionType.EXPENSE, "10.00", 3, MIDDLE, MIDDLE),
        aggregateRow(Currency.USD, TransactionType.INCOME, "5.00", 2, EARLY, MIDDLE),
        aggregateRow(Currency.EUR, TransactionType.INCOME, "1.00", 1, MIDDLE, LATE)
    );

    // Act
    final GroupAggregate aggregate = GroupAggregateAccumulator.accumulate(rows).get(group.getSid());

    // Assert
    assertThat(aggregate.transactionCount()).isEqualTo(6);
    assertThat(aggregate.firstTransactionDate()).isEqualTo(EARLY);
    assertThat(aggregate.lastTransactionDate()).isEqualTo(LATE);
  }

  @Test
  void shouldKeepGroupsApart() {
    // Arrange
    final TransactionGroup other = TransactionGroupUtils.createGroup("Algarve");
    final List<TransactionGroupAggregateProjection> rows = List.of(
        aggregateRow(Currency.EUR, TransactionType.EXPENSE, "10.00", 1, EARLY, EARLY),
        TransactionGroupUtils.createAggregate(other, Currency.EUR, TransactionType.EXPENSE, "99.00", 4, MIDDLE, LATE)
    );

    // Act
    final Map<UUID, GroupAggregate> result = GroupAggregateAccumulator.accumulate(rows);

    // Assert
    assertThat(result).hasSize(2);
    assertThat(result.get(group.getSid()).transactionCount()).isEqualTo(1);
    assertThat(result.get(group.getSid()).totals().getFirst().expense()).isEqualByComparingTo("10.00");
    assertThat(result.get(other.getSid()).transactionCount()).isEqualTo(4);
    assertThat(result.get(other.getSid()).totals().getFirst().expense()).isEqualByComparingTo("99.00");
  }

  private TransactionGroupAggregateProjection aggregateRow(final Currency currency, final TransactionType type,
                                                           final String totalAmount, final long numberOfTransactions,
                                                           final LocalDateTime firstTransactionDate,
                                                           final LocalDateTime lastTransactionDate) {
    return TransactionGroupUtils.createAggregate(group, currency, type, totalAmount, numberOfTransactions,
        firstTransactionDate, lastTransactionDate);
  }

  private CurrencyTotals onlyTotalOf(final Map<UUID, GroupAggregate> result) {
    final List<CurrencyTotals> totals = result.get(group.getSid()).totals();
    assertThat(totals).hasSize(1);
    return totals.getFirst();
  }

}
