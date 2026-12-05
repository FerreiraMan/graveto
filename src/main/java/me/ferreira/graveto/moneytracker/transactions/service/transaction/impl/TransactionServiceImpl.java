package me.ferreira.graveto.moneytracker.transactions.service.transaction.impl;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.ferreira.graveto.common.web.exception.common.BusinessRuleViolationException;
import me.ferreira.graveto.common.web.exception.common.InvalidRequestException;
import me.ferreira.graveto.common.web.exception.moneytracker.TransactionNotFoundException;
import me.ferreira.graveto.moneytracker.accounts.domain.Account;
import me.ferreira.graveto.moneytracker.accounts.domain.MembershipRole;
import me.ferreira.graveto.moneytracker.accounts.service.AccountService;
import me.ferreira.graveto.moneytracker.categories.domain.Category;
import me.ferreira.graveto.moneytracker.categories.service.CategoryService;
import me.ferreira.graveto.moneytracker.categories.service.command.FetchCategoryCommand;
import me.ferreira.graveto.moneytracker.transactions.domain.Transaction;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionGroup;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionStatus;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionType;
import me.ferreira.graveto.moneytracker.transactions.domain.projection.CategoryAggregateProjection;
import me.ferreira.graveto.moneytracker.transactions.domain.projection.MonthlyAggregateProjection;
import me.ferreira.graveto.moneytracker.transactions.domain.projection.TransactionGroupAggregateProjection;
import me.ferreira.graveto.moneytracker.transactions.repository.transaction.TransactionRepository;
import me.ferreira.graveto.moneytracker.transactions.repository.transaction.TransactionSearchCriteria;
import me.ferreira.graveto.moneytracker.transactions.service.TransactionService;
import me.ferreira.graveto.moneytracker.transactions.service.transaction.command.CreateTransactionCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transaction.command.DeleteTransactionCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transaction.command.FindAllTransactionsCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transaction.command.GenerateCategoryAggregateCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transaction.command.GenerateMonthlyAggregateCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transaction.command.GenerateTransactionGroupAggregateCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transaction.command.UpdateTransactionCommand;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@AllArgsConstructor
public class TransactionServiceImpl implements TransactionService {

  private static final String TX_CREATE_ACTION = "create transactions";
  private static final String TX_READ_ACTION = "read transactions";
  private static final String TX_DELETE_ACTION = "delete transactions";
  private static final String TX_UPDATE_ACTION = "update transactions";

  private final AccountService accountService;
  private final CategoryService categoryService;
  private final TransactionRepository transactionRepository;

  @Override
  @Transactional
  public Transaction createTransaction(final CreateTransactionCommand command) {

    final Category category =
        categoryService.fetchCategory(new FetchCategoryCommand(command.accountSid(), command.categorySid()));

    validateSameTypeOnCategory(category.getTransactionType(), command.transactionType());

    final Account account = accountService.fetchAccountEntity(command.accountSid());

    account.validateIsActive(TX_CREATE_ACTION);
    account.validateUserPermission(command.userSid(), MembershipRole::canCreateTransaction, TX_CREATE_ACTION);
    account.updateBalance(command.amount(), command.transactionType());

    final Transaction transaction = Transaction.create(
        account,
        command.amount(),
        command.description(),
        category,
        command.transactionType(),
        command.occurredAt()
    );

    log.info("Transaction created successfully. TransactionSid: {} with amount {} on accountSid {}",
        transaction.getSid(), transaction.getAmount(), transaction.getAccount().getSid());

    return transactionRepository.save(transaction);
  }

  @Override
  @Transactional(readOnly = true)
  public Page<Transaction> findAll(final FindAllTransactionsCommand command) {

    accountService.fetchAccountEntity(command.accountSid())
        .validateUserPermission(command.userSid(), MembershipRole::canReadTransaction, TX_READ_ACTION);

    final Set<Long> categoryAndAllDescendantsIds = command.categorySid() == null ? null :
        categoryService.fetchCategoryAndAllDescendants(command.categorySid(), command.accountSid()).stream()
            .map(Category::getId)
            .collect(Collectors.toSet());

    return transactionRepository.findAll(TransactionSearchCriteria.from(command, categoryAndAllDescendantsIds));
  }

  @Override
  @Transactional(readOnly = true)
  public List<Transaction> findAllBySidFromAccountAndStatus(final Set<UUID> sids, final UUID accountSid,
                                                            final TransactionStatus transactionStatus) {
    return transactionRepository.findAllBySidFromAccountAndStatus(sids, accountSid, transactionStatus);
  }

  @Override
  @Transactional(readOnly = true)
  public Long countByTransactionGroupForUser(final TransactionGroup transactionGroup, final UUID userSid) {
    return transactionRepository.countByTransactionGroupForUser(transactionGroup, userSid);
  }

  @Override
  @Transactional
  public Transaction deleteTransaction(final DeleteTransactionCommand command) {

    final Transaction transaction = transactionRepository.findBySid(command.transactionSid())
        .orElseThrow(() -> new TransactionNotFoundException(
            "Transaction [%s] not found for user [%s].".formatted(command.transactionSid(), command.userSid())));

    final Account account = transaction.getAccount();
    account.validateIsActive(TX_DELETE_ACTION);

    boolean isTransfer =
        transaction.getType() == TransactionType.TRANSFER_IN || transaction.getType() == TransactionType.TRANSFER_OUT;

    if (transaction.getCorrelationId() != null || isTransfer) {
      throw new BusinessRuleViolationException(
          "Not possible to delete transaction [%s] that belongs to transfer [%s].".formatted(transaction.getSid(),
              transaction.getCorrelationId()), "The specified transaction is part of a transfer.");
    }

    account.validateUserPermission(command.userSid(), MembershipRole::canDeleteTransaction, TX_DELETE_ACTION);

    transaction.markAsDeleted();
    account.reverseBalanceImpact(transaction.getAmount(), transaction.getType());

    log.info("Transaction deleted successfully. TransactionSid: {} with amount {} on accountSid {}",
        transaction.getSid(), transaction.getAmount(), transaction.getAccount().getSid());

    return transaction;
  }

  @Override
  @Transactional
  public Transaction updateTransaction(final UpdateTransactionCommand command) {

    final Transaction transaction = transactionRepository.findBySid(command.transactionSid())
        .orElseThrow(() -> new TransactionNotFoundException(
            "Transaction [%s] not found for user [%s].".formatted(command.transactionSid(), command.userSid())));

    validateTransactionTypeInvariants(transaction, command);

    final Account account = transaction.getAccount();

    account.validateIsActive(TX_UPDATE_ACTION);
    account.validateUserPermission(command.userSid(), MembershipRole::canUpdateTransaction, TX_UPDATE_ACTION);

    final BigDecimal effectiveAmount = command.amount() != null ? command.amount() : transaction.getAmount();
    final TransactionType effectiveType =
        command.transactionType() != null ? command.transactionType() : transaction.getType();
    final String effectiveDescription =
        command.description() != null ? command.description() : transaction.getDescription();
    final LocalDateTime effectiveOccurredAt =
        command.occurredAt() != null ? command.occurredAt() : transaction.getOccurredAt();
    Category effectiveCategory = transaction.getCategory();

    if (command.categorySid() != null && !command.categorySid().equals(transaction.getCategory().getSid())) {

      effectiveCategory = categoryService.fetchCategory(
          new FetchCategoryCommand(account.getSid(), command.categorySid())
      );
    }

    validateSameTypeOnCategory(effectiveCategory.getTransactionType(), effectiveType);

    final boolean requiresBalanceCalculation =
        transaction.getAmount().compareTo(effectiveAmount) != 0 || transaction.getType() != effectiveType;

    if (requiresBalanceCalculation) {
      account.reverseBalanceImpact(transaction.getAmount(), transaction.getType());
    }

    transaction.updateDetails(
        effectiveAmount,
        effectiveCategory,
        effectiveDescription,
        effectiveType,
        effectiveOccurredAt
    );

    if (requiresBalanceCalculation) {
      account.updateBalance(transaction.getAmount(), transaction.getType());
    }

    log.info(
        "Transaction updated successfully. New state: amount - {}, category - {}, description - {}, type - {}.",
        transaction.getAmount(), transaction.getCategory().getDisplayName(), transaction.getDescription(),
        transaction.getType().name());

    return transaction;
  }

  @Override
  @Transactional(readOnly = true)
  public List<MonthlyAggregateProjection> generateMonthlyAggregates(final GenerateMonthlyAggregateCommand command) {

    return transactionRepository.calculateMonthlyAggregates(command.accountSid(), TransactionStatus.ACTIVE);
  }

  @Override
  @Transactional(readOnly = true)
  public List<CategoryAggregateProjection> generateCategoryAggregates(final GenerateCategoryAggregateCommand command) {

    return transactionRepository.calculateCategoryAggregates(command.year(), command.accountSid(),
        TransactionStatus.ACTIVE, TransactionType.EXPENSE);
  }

  @Override
  @Transactional(readOnly = true)
  public List<TransactionGroupAggregateProjection> generateTransactionGroupAggregates(
      final GenerateTransactionGroupAggregateCommand command) {

    return transactionRepository.generateTransactionGroupAggregates(command.transactionGroups(),
        command.userSid());
  }

  private void validateSameTypeOnCategory(final TransactionType categoryTransactionType,
                                          final TransactionType transactionType) {

    if (categoryTransactionType != transactionType) {
      throw new InvalidRequestException(
          "Category [%s] and transaction [%s] have different types."
              .formatted(categoryTransactionType.name(), transactionType.name()),
          "Category type does not match the requested transaction type. " +
              "Please choose another category or you may create a new one.");
    }
  }

  private void validateTransactionTypeInvariants(final Transaction transaction,
                                                 final UpdateTransactionCommand command) {

    if (transaction.getCorrelationId() != null) {
      throw new BusinessRuleViolationException(
          "Not possible to update transaction [%s] that belongs to transfer [%s].".formatted(transaction.getSid(),
              transaction.getCorrelationId()), "The specified transaction is part of a transfer.");
    }

    if (command.transactionType() == TransactionType.TRANSFER_IN
        || command.transactionType() == TransactionType.TRANSFER_OUT) {
      throw new InvalidRequestException(
          "Not possible to change a standard transaction into a transfer. Please create a new Transfer instead.");
    }
  }

}
