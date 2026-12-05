package me.ferreira.graveto.moneytracker.transactions.repository.transaction;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import me.ferreira.graveto.moneytracker.transactions.domain.Transaction;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionGroup;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionStatus;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionType;
import me.ferreira.graveto.moneytracker.transactions.domain.Transaction_;
import me.ferreira.graveto.moneytracker.transactions.domain.projection.CategoryAggregateProjection;
import me.ferreira.graveto.moneytracker.transactions.domain.projection.MonthlyAggregateProjection;
import me.ferreira.graveto.moneytracker.transactions.domain.projection.TransactionGroupAggregateProjection;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface TransactionJpaRepository
    extends JpaRepository<Transaction, Long>, JpaSpecificationExecutor<Transaction> {

  @EntityGraph(attributePaths = {Transaction_.ACCOUNT})
  List<Transaction> findAllByCorrelationId(UUID correlationId);

  Page<Transaction> findAllByAccountId(final Long accountId, final Pageable pageable);

  @Override
  @NonNull
  @EntityGraph(attributePaths = {Transaction_.CATEGORY})
  Page<Transaction> findAll(@Nullable final Specification<Transaction> spec, @NonNull final Pageable pageable);

  Optional<Transaction> findBySid(final UUID sid);

  @Query(value = "SELECT t FROM Transaction t LEFT JOIN FETCH t.transactionGroup " +
      "WHERE t.sid IN ?1 AND t.account.sid = ?2 AND t.status = ?3")
  List<Transaction> findAllBySidFromAccountAndStatus(final Set<UUID> sids, final UUID accountSid,
                                                     final TransactionStatus transactionStatus);

  @Query(value = "SELECT COUNT(t) FROM Transaction t WHERE t.transactionGroup = ?1 " +
      "AND t.account.id IN (SELECT m.account.id FROM AccountMembership m WHERE m.userSid = ?2)")
  Long countByTransactionGroupForUser(final TransactionGroup transactionGroup, final UUID userSid);

  @Query(value =
      "SELECT EXTRACT(YEAR FROM t.occurredAt) AS year, EXTRACT(MONTH FROM t.occurredAt) AS month, " +
          "t.type AS type, SUM(t.amount) AS totalAmount " +
          "FROM Transaction t " +
          "WHERE t.account.sid = ?1 " +
          "AND t.status = ?2 " +
          "GROUP BY year, month, t.type")
  List<MonthlyAggregateProjection> calculateMonthlyAggregates(final UUID accountSid, final TransactionStatus status);

  @Query(value = "SELECT EXTRACT(MONTH FROM t.occurredAt) AS month, " +
      "c.sid AS categorySid, " +
      "SUM(t.amount) AS totalAmount " +
      "FROM Transaction t " +
      "JOIN t.category c " +
      "WHERE EXTRACT(YEAR FROM t.occurredAt) = ?1 " +
      "AND t.account.sid = ?2 " +
      "AND t.status = ?3 " +
      "AND t.type = ?4 " +
      "AND c.isInternal = false " +
      "GROUP BY month, c.sid")
  List<CategoryAggregateProjection> calculateCategoryAggregates(final int year, final UUID accountSid,
                                                                final TransactionStatus status,
                                                                final TransactionType type);

  @Query(value = "SELECT t.transactionGroup.sid AS groupSid, " +
      "t.currency AS currency, " +
      "t.type AS type, " +
      "MIN(t.occurredAt) AS firstTransactionDate, " +
      "MAX(t.occurredAt) AS lastTransactionDate, " +
      "SUM(t.amount) AS totalAmount, " +
      "COUNT(t) AS numberOfTransactions " +
      "FROM Transaction t " +
      "WHERE t.transactionGroup IN ?1 " +
      "AND t.account.id IN (SELECT m.account.id FROM AccountMembership m WHERE m.userSid = ?2) " +
      "GROUP BY t.transactionGroup.sid, t.currency, t.type")
  List<TransactionGroupAggregateProjection> generateTransactionGroupAggregates(
      final List<TransactionGroup> transactionGroups, final UUID userSid);

}
