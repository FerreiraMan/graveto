package me.ferreira.graveto.moneytracker.transactions.repository.transaction;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import me.ferreira.graveto.moneytracker.transactions.domain.Transaction;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionGroup;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionStatus;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionType;
import me.ferreira.graveto.moneytracker.transactions.domain.projection.CategoryAggregateProjection;
import me.ferreira.graveto.moneytracker.transactions.domain.projection.MonthlyAggregateProjection;
import me.ferreira.graveto.moneytracker.transactions.domain.projection.TransactionGroupAggregateProjection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface TransactionRepository {

  Transaction save(Transaction transaction);

  List<Transaction> saveAll(List<Transaction> transactions);

  Page<Transaction> findAllByAccountId(Long accountId, Pageable pageable);

  Optional<Transaction> findBySid(UUID sid);

  List<Transaction> findAllBySidFromAccountAndStatus(Set<UUID> sids, UUID accountSid,
                                                     TransactionStatus transactionStatus);

  Long countByTransactionGroupForUser(TransactionGroup transactionGroup, UUID userSid);

  List<Transaction> findAllByCorrelationId(UUID correlationId);

  Page<Transaction> findAll(TransactionSearchCriteria searchCriteria);

  List<MonthlyAggregateProjection> calculateMonthlyAggregates(UUID accountSid, TransactionStatus status);

  List<CategoryAggregateProjection> calculateCategoryAggregates(int year, UUID accountSid, TransactionStatus status,
                                                                TransactionType type);

  List<TransactionGroupAggregateProjection> generateTransactionGroupAggregates(
      List<TransactionGroup> transactionGroups, UUID userSid);

}
