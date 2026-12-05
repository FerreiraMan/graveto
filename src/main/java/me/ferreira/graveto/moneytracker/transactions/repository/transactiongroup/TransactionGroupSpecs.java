package me.ferreira.graveto.moneytracker.transactions.repository.transactiongroup;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.ferreira.graveto.moneytracker.accounts.domain.Account;
import me.ferreira.graveto.moneytracker.accounts.domain.AccountMembership_;
import me.ferreira.graveto.moneytracker.accounts.domain.Account_;
import me.ferreira.graveto.moneytracker.transactions.domain.Transaction;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionGroup;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionGroupAccount;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionGroupAccount_;
import me.ferreira.graveto.moneytracker.transactions.domain.Transaction_;
import org.springframework.data.jpa.domain.Specification;

public class TransactionGroupSpecs {

  public static final String MISSING_USER_SID = "User SID is strictly required to view transaction groups.";

  public static Specification<TransactionGroup> buildSpecification(
      final TransactionGroupSearchCriteria searchCriteria) {

    return isVisibleToUser(searchCriteria.userSid())
        .and(hasTransactionInDateRange(searchCriteria.userSid(), searchCriteria.startDate(),
            searchCriteria.endDate()));
  }

  private static Specification<TransactionGroup> isVisibleToUser(final UUID userSid) {

    if (userSid == null) {
      throw new IllegalArgumentException(MISSING_USER_SID);
    }

    return (root, query, builder) -> {
      final Subquery<Long> accountLinks = query.subquery(Long.class);
      final Root<TransactionGroupAccount> accountLink = accountLinks.from(TransactionGroupAccount.class);

      accountLinks.select(accountLink.get(TransactionGroupAccount_.id))
          .where(
              builder.equal(accountLink.get(TransactionGroupAccount_.transactionGroup), root),
              isMemberOf(accountLink.join(TransactionGroupAccount_.account), userSid, builder)
          );

      return builder.exists(accountLinks);
    };
  }

  private static Specification<TransactionGroup> hasTransactionInDateRange(
      final UUID userSid, final LocalDate startDate, final LocalDate endDate) {

    if (startDate == null && endDate == null) {
      return Specification.unrestricted();
    }

    return (root, query, builder) -> {
      final Subquery<Long> matchingTransactions = query.subquery(Long.class);
      final Root<Transaction> transaction = matchingTransactions.from(Transaction.class);

      final List<Predicate> conditions = new ArrayList<>();
      conditions.add(builder.equal(transaction.get(Transaction_.transactionGroup), root));
      conditions.add(isMemberOf(transaction.join(Transaction_.account), userSid, builder));

      if (startDate != null) {
        conditions.add(builder.greaterThanOrEqualTo(
            transaction.get(Transaction_.occurredAt), startDate.atStartOfDay()));
      }
      if (endDate != null) {
        conditions.add(builder.lessThan(
            transaction.get(Transaction_.occurredAt), endDate.plusDays(1).atStartOfDay()));
      }

      matchingTransactions.select(transaction.get(Transaction_.id)).where(conditions.toArray(new Predicate[0]));

      return builder.exists(matchingTransactions);
    };
  }

  private static Predicate isMemberOf(final Join<?, Account> account, final UUID userSid,
                                      final CriteriaBuilder builder) {

    return builder.equal(account.join(Account_.memberships).get(AccountMembership_.userSid), userSid);
  }

}
