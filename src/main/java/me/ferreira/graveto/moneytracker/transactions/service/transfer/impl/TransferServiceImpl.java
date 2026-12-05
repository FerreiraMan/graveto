package me.ferreira.graveto.moneytracker.transactions.service.transfer.impl;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.ferreira.graveto.common.web.exception.common.InvalidRequestException;
import me.ferreira.graveto.common.web.exception.moneytracker.TransferWithInvalidTransactionsException;
import me.ferreira.graveto.moneytracker.accounts.domain.Account;
import me.ferreira.graveto.moneytracker.accounts.domain.MembershipRole;
import me.ferreira.graveto.moneytracker.accounts.service.AccountService;
import me.ferreira.graveto.moneytracker.categories.domain.Category;
import me.ferreira.graveto.moneytracker.categories.domain.SystemCategory;
import me.ferreira.graveto.moneytracker.categories.service.CategoryService;
import me.ferreira.graveto.moneytracker.transactions.domain.Transaction;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionType;
import me.ferreira.graveto.moneytracker.transactions.repository.transaction.TransactionRepository;
import me.ferreira.graveto.moneytracker.transactions.service.TransferService;
import me.ferreira.graveto.moneytracker.transactions.service.transfer.command.CreateTransferCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transfer.command.DeleteTransferCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transfer.command.FetchTransferCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transfer.command.UpdateTransferCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transfer.payload.TransferResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@AllArgsConstructor
public class TransferServiceImpl implements TransferService {

  private static final String TR_CREATE_ACTION = "create transfer transactions";
  private static final String TR_DELETE_ACTION = "delete transfer transactions";
  private static final String TR_UPDATE_ACTION = "update transfer transactions";

  private final AccountService accountService;
  private final CategoryService categoryService;
  private final TransactionRepository transactionRepository;

  @Override
  @Transactional(readOnly = true)
  public TransferResult fetchTransfer(final FetchTransferCommand command) {

    final List<Transaction> transferTransactions =
        transactionRepository.findAllByCorrelationId(command.correlationId());

    validateTransferIntegrity(command.correlationId(), transferTransactions);

    final Transaction out =
        transferTransactions.get(0).getType() == TransactionType.TRANSFER_OUT ? transferTransactions.get(0) :
            transferTransactions.get(1);
    final Transaction in =
        transferTransactions.get(0).getType() == TransactionType.TRANSFER_IN ? transferTransactions.get(0) :
            transferTransactions.get(1);

    out.getAccount()
        .validateUserPermission(command.userSid(), MembershipRole::canReadTransaction, "read transfer transactions");

    return new TransferResult(out, in);
  }

  @Override
  @Transactional
  public TransferResult createTransfer(final CreateTransferCommand command) {

    if (command.sourceAccountSid().equals(command.destinationAccountSid())) {
      throw new InvalidRequestException(
          "User [%s] failed to create transfer with same destination account.".formatted(command.userSid()),
          "Source and destination accounts cannot be the same. Please choose another destination account.");
    }

    final UUID userSid = command.userSid();
    final BigDecimal amount = command.amount();

    final Account sourceAccount = accountService.fetchAccountEntity(command.sourceAccountSid());
    final Account destinationAccount = accountService.fetchAccountEntity(command.destinationAccountSid());

    sourceAccount.validateIsActive(TR_CREATE_ACTION);
    destinationAccount.validateIsActive(TR_CREATE_ACTION);

    sourceAccount.validateUserPermission(userSid, MembershipRole::canCreateTransaction, TR_CREATE_ACTION);

    sourceAccount.updateBalance(amount, TransactionType.TRANSFER_OUT);
    destinationAccount.updateBalance(amount, TransactionType.TRANSFER_IN);

    final UUID correlationId = UUID.randomUUID();
    final Category transferOutCategory = categoryService.fetchInternalCategory(SystemCategory.TRANSFER_OUT.getSid());
    final Category transferInCategory = categoryService.fetchInternalCategory(SystemCategory.TRANSFER_IN.getSid());

    final Transaction out = Transaction.createTransferTransaction(
        sourceAccount,
        amount,
        command.description(),
        correlationId,
        transferOutCategory,
        TransactionType.TRANSFER_OUT,
        command.occurredAt()
    );

    final Transaction in = Transaction.createTransferTransaction(
        destinationAccount,
        amount,
        command.description(),
        correlationId,
        transferInCategory,
        TransactionType.TRANSFER_IN,
        command.occurredAt()
    );

    transactionRepository.saveAll(List.of(out, in));

    log.info("Transfer created successfully. CorrelationId: {}", correlationId);

    return new TransferResult(out, in);
  }

  @Override
  @Transactional
  public TransferResult deleteTransfer(final DeleteTransferCommand command) {

    final List<Transaction> transferTransactions =
        transactionRepository.findAllByCorrelationId(command.correlationId());

    validateTransferIntegrity(command.correlationId(), transferTransactions);

    final Transaction out =
        transferTransactions.get(0).getType() == TransactionType.TRANSFER_OUT ? transferTransactions.get(0) :
            transferTransactions.get(1);
    final Transaction in =
        transferTransactions.get(0).getType() == TransactionType.TRANSFER_IN ? transferTransactions.get(0) :
            transferTransactions.get(1);

    out.getAccount().validateIsActive(TR_DELETE_ACTION);
    in.getAccount().validateIsActive(TR_DELETE_ACTION);

    out.getAccount().validateUserPermission(command.userSid(), MembershipRole::canDeleteTransaction, TR_DELETE_ACTION);
    in.getAccount().validateUserPermission(command.userSid(), MembershipRole::canDeleteTransaction, TR_DELETE_ACTION);

    out.markAsDeleted();
    out.getAccount().reverseBalanceImpact(out.getAmount(), out.getType());

    in.markAsDeleted();
    in.getAccount().reverseBalanceImpact(in.getAmount(), in.getType());

    log.info("Transfer deleted successfully. CorrelationId: {}", command.correlationId());

    return new TransferResult(out, in);
  }

  @Override
  @Transactional
  public TransferResult updateTransfer(final UpdateTransferCommand command) {

    final List<Transaction> transferTransactions =
        transactionRepository.findAllByCorrelationId(command.correlationId());

    validateTransferIntegrity(command.correlationId(), transferTransactions);

    final Transaction out =
        transferTransactions.get(0).getType() == TransactionType.TRANSFER_OUT ? transferTransactions.get(0) :
            transferTransactions.get(1);
    final Transaction in =
        transferTransactions.get(0).getType() == TransactionType.TRANSFER_IN ? transferTransactions.get(0) :
            transferTransactions.get(1);

    out.getAccount().validateIsActive(TR_UPDATE_ACTION);
    in.getAccount().validateIsActive(TR_UPDATE_ACTION);

    out.getAccount().validateUserPermission(command.userSid(), MembershipRole::canUpdateTransaction, TR_UPDATE_ACTION);
    in.getAccount().validateUserPermission(command.userSid(), MembershipRole::canUpdateTransaction, TR_UPDATE_ACTION);

    final BigDecimal effectiveAmount = command.amount() != null ? command.amount() : out.getAmount();
    final String effectiveDescription = command.description() != null ? command.description() : out.getDescription();
    final LocalDateTime effectiveOccurredAt = command.occurredAt() != null ? command.occurredAt() : out.getOccurredAt();

    final boolean requiresBalanceCalculation = out.getAmount().compareTo(effectiveAmount) != 0;

    if (requiresBalanceCalculation) {
      out.getAccount().reverseBalanceImpact(out.getAmount(), out.getType());
      in.getAccount().reverseBalanceImpact(in.getAmount(), in.getType());
    }

    out.updateDetails(effectiveAmount, out.getCategory(), effectiveDescription, out.getType(), effectiveOccurredAt);
    in.updateDetails(effectiveAmount, in.getCategory(), effectiveDescription, in.getType(), effectiveOccurredAt);

    if (requiresBalanceCalculation) {
      out.getAccount().updateBalance(out.getAmount(), out.getType());
      in.getAccount().updateBalance(in.getAmount(), in.getType());
    }

    log.info("Transfer updated successfully. CorrelationId: {}", command.correlationId());

    return new TransferResult(out, in);
  }

  private void validateTransferIntegrity(final UUID correlationId, final List<Transaction> transactions) {

    if (transactions.size() != 2) {
      throw new TransferWithInvalidTransactionsException(
          "Transfer with correlation ID [%s] has an unprocessable amount [%d] of related transactions."
              .formatted(correlationId, transactions.size()));
    }

    final Transaction first = transactions.get(0);
    final Transaction second = transactions.get(1);

    final boolean hasCorrectTypes =
        (first.getType() == TransactionType.TRANSFER_OUT && second.getType() == TransactionType.TRANSFER_IN)
            || (first.getType() == TransactionType.TRANSFER_IN && second.getType() == TransactionType.TRANSFER_OUT);

    if (!hasCorrectTypes) {
      throw new TransferWithInvalidTransactionsException(
          "Transfer with correlation ID [%s] has transactions with incorrect types - [%s] and [%s]."
              .formatted(correlationId, first.getType().name(), second.getType().name()));
    }
  }

}