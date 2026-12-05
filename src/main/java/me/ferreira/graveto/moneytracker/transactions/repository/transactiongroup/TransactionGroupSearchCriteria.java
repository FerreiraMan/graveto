package me.ferreira.graveto.moneytracker.transactions.repository.transactiongroup;

import java.time.LocalDate;
import java.util.UUID;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.command.FindAllGroupsCommand;
import org.springframework.data.domain.Pageable;

public record TransactionGroupSearchCriteria(
    UUID userSid,
    LocalDate startDate,
    LocalDate endDate,
    Pageable pageable
) {

  public static TransactionGroupSearchCriteria from(final FindAllGroupsCommand command, final Pageable pageable) {
    return new TransactionGroupSearchCriteria(
        command.userSid(),
        command.startDate(),
        command.endDate(),
        pageable
    );
  }

}
