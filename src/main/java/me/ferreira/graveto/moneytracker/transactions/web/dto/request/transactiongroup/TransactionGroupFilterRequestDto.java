package me.ferreira.graveto.moneytracker.transactions.web.dto.request.transactiongroup;

import jakarta.validation.constraints.AssertTrue;
import java.time.LocalDate;

public record TransactionGroupFilterRequestDto(
    LocalDate startDate,
    LocalDate endDate
) {

  @AssertTrue(message = "Start date must be on or before end date.")
  public boolean isStartDateOnOrBeforeEndDate() {
    return startDate == null || endDate == null || !startDate.isAfter(endDate);
  }

}
