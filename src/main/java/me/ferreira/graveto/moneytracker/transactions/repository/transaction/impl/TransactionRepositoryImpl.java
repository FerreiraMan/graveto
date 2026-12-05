package me.ferreira.graveto.moneytracker.transactions.repository.transaction.impl;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.AllArgsConstructor;
import me.ferreira.graveto.moneytracker.transactions.domain.Transaction;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionGroup;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionStatus;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionType;
import me.ferreira.graveto.moneytracker.transactions.domain.projection.CategoryAggregateProjection;
import me.ferreira.graveto.moneytracker.transactions.domain.projection.MonthlyAggregateProjection;
import me.ferreira.graveto.moneytracker.transactions.domain.projection.TransactionGroupAggregateProjection;
import me.ferreira.graveto.moneytracker.transactions.repository.transaction.TransactionJpaRepository;
import me.ferreira.graveto.moneytracker.transactions.repository.transaction.TransactionRepository;
import me.ferreira.graveto.moneytracker.transactions.repository.transaction.TransactionSearchCriteria;
import me.ferreira.graveto.moneytracker.transactions.repository.transaction.TransactionsSpecs;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.PredicateSpecification;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

@Repository
@AllArgsConstructor
public class TransactionRepositoryImpl implements TransactionRepository {

  private final TransactionJpaRepository repository;

  @Override
  public Transaction save(final Transaction transaction) {
    return repository.save(transaction);
  }

  @Override
  public List<Transaction> saveAll(final List<Transaction> transactions) {
    return repository.saveAll(transactions);
  }

  @Override
  public Page<Transaction> findAllByAccountId(final Long accountId, final Pageable pageable) {
    return repository.findAllByAccountId(accountId, pageable);
  }

  @Override
  public Optional<Transaction> findBySid(final UUID sid) {
    return repository.findBySid(sid);
  }

  @Override
  public List<Transaction> findAllBySidFromAccountAndStatus(final Set<UUID> sids, final UUID accountSid,
                                                            final TransactionStatus transactionStatus) {
    return repository.findAllBySidFromAccountAndStatus(sids, accountSid, transactionStatus);
  }

  @Override
  public Long countByTransactionGroupForUser(final TransactionGroup transactionGroup, final UUID userSid) {
    return repository.countByTransactionGroupForUser(transactionGroup, userSid);
  }

  @Override
  public List<Transaction> findAllByCorrelationId(final UUID correlationId) {
    return repository.findAllByCorrelationId(correlationId);
  }

  @Override
  public Page<Transaction> findAll(final TransactionSearchCriteria searchCriteria) {

    final PredicateSpecification<Transaction> predicateSpec = TransactionsSpecs.buildPredicate(searchCriteria);
    final Specification<Transaction> classicSpec = Specification.where(predicateSpec);

    return repository.findAll(classicSpec, searchCriteria.pageable());
  }

  @Override
  public List<MonthlyAggregateProjection> calculateMonthlyAggregates(final UUID accountSid,
                                                                     final TransactionStatus status) {
    return repository.calculateMonthlyAggregates(accountSid, status);
  }

  @Override
  public List<CategoryAggregateProjection> calculateCategoryAggregates(final int year,
                                                                       final UUID accountSid,
                                                                       final TransactionStatus status,
                                                                       final TransactionType type) {
    return repository.calculateCategoryAggregates(year, accountSid, status, type);
  }

  @Override
  public List<TransactionGroupAggregateProjection> generateTransactionGroupAggregates(
      final List<TransactionGroup> transactionGroups, final UUID userSid) {
    return repository.generateTransactionGroupAggregates(transactionGroups, userSid);
  }

}
