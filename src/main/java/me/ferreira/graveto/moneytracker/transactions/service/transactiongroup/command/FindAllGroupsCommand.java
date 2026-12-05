package me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.command;

import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

public record FindAllGroupsCommand(
    UUID userSid,
    LocalDate startDate,
    LocalDate endDate,
    Pageable pageable
) {
}
