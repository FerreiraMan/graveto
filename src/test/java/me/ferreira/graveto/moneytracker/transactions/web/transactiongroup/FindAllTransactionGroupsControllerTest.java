package me.ferreira.graveto.moneytracker.transactions.web.transactiongroup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import me.ferreira.graveto.config.AuthUtils;
import me.ferreira.graveto.config.TestSecurityConfig;
import me.ferreira.graveto.moneytracker.transactions.service.TransactionGroupService;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.command.FindAllGroupsCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.payload.GroupDetails;
import me.ferreira.graveto.moneytracker.transactions.web.TransactionGroupController;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@WebMvcTest(
    controllers = TransactionGroupController.class,
    excludeFilters = @ComponentScan.Filter(
        type = FilterType.REGEX,
        pattern = "me.ferreira.graveto.identity.*"
    ))
@Import(TestSecurityConfig.class)
public class FindAllTransactionGroupsControllerTest {

  private static final String URI = "/transaction-groups";

  @Autowired
  private MockMvcTester mvc;

  @MockitoBean
  private TransactionGroupService service;

  @Test
  void shouldPassTheFiltersAndPagingToTheServiceAndMapTheResponse() {
    // Arrange
    final UUID userSid = UUID.randomUUID();
    final GroupDetails christmas = new GroupDetails(
        UUID.randomUUID(),
        "Christmas 2026",
        LocalDateTime.of(2026, 11, 18, 10, 0),
        12L,
        LocalDateTime.of(2026, 12, 2, 9, 0),
        LocalDateTime.of(2027, 1, 3, 18, 30),
        List.of(new GroupDetails.CurrencyTotals(
            "EUR",
            new BigDecimal("50.00"),
            new BigDecimal("840.50"),
            new BigDecimal("0.00"),
            new BigDecimal("12.00"),
            new BigDecimal("-790.50")))
    );
    final ArgumentCaptor<FindAllGroupsCommand> commandCaptor = ArgumentCaptor.forClass(FindAllGroupsCommand.class);
    when(service.findAll(commandCaptor.capture()))
        .thenReturn(new PageImpl<>(List.of(christmas), PageRequest.of(1, 10), 11));

    // Act
    final MvcTestResult testResult = mvc.get()
        .uri(URI)
        .param("startDate", "2026-01-01")
        .param("endDate", "2026-12-31")
        .param("page", "1")
        .param("size", "10")
        .param("sort", "name,desc")
        .with(authentication(AuthUtils.mockAuth(userSid)))
        .accept(MediaType.APPLICATION_JSON)
        .exchange();

    // Assert
    assertThat(testResult).hasStatus(HttpStatus.OK);

    final FindAllGroupsCommand capturedCommand = commandCaptor.getValue();
    assertThat(capturedCommand.userSid()).isEqualTo(userSid);
    assertThat(capturedCommand.startDate()).isEqualTo(LocalDate.of(2026, 1, 1));
    assertThat(capturedCommand.endDate()).isEqualTo(LocalDate.of(2026, 12, 31));
    assertThat(capturedCommand.pageable().getPageNumber()).isEqualTo(1);
    assertThat(capturedCommand.pageable().getPageSize()).isEqualTo(10);
    assertThat(capturedCommand.pageable().getSort().getOrderFor("name").getDirection())
        .isEqualTo(Sort.Direction.DESC);

    assertThat(testResult).bodyJson().extractingPath("$.content[0].sid").asString()
        .isEqualTo(christmas.sid().toString());
    assertThat(testResult).bodyJson().extractingPath("$.content[0].name").asString().isEqualTo("Christmas 2026");
    assertThat(testResult).bodyJson().extractingPath("$.content[0].transactionCount").asNumber().isEqualTo(12);
    assertThat(testResult).bodyJson().hasPath("$.content[0].createdAt");
    assertThat(testResult).bodyJson().hasPath("$.content[0].firstTransactionDate");
    assertThat(testResult).bodyJson().hasPath("$.content[0].lastTransactionDate");
    assertThat(testResult).bodyJson().extractingPath("$.content[0].totals[0].currency").asString().isEqualTo("EUR");
    assertAmount(testResult, "$.content[0].totals[0].income", "50.00");
    assertAmount(testResult, "$.content[0].totals[0].expense", "840.50");
    assertAmount(testResult, "$.content[0].totals[0].transfersIn", "0.00");
    assertAmount(testResult, "$.content[0].totals[0].transfersOut", "12.00");
    assertAmount(testResult, "$.content[0].totals[0].netIncomeExpense", "-790.50");
  }

  @Test
  void shouldApplyTheDefaultPagingAndSortWhenNothingIsProvided() {
    // Arrange
    final UUID userSid = UUID.randomUUID();
    final ArgumentCaptor<FindAllGroupsCommand> commandCaptor = ArgumentCaptor.forClass(FindAllGroupsCommand.class);
    when(service.findAll(commandCaptor.capture())).thenReturn(new PageImpl<>(List.of()));

    // Act
    final MvcTestResult testResult = mvc.get()
        .uri(URI)
        .with(authentication(AuthUtils.mockAuth(userSid)))
        .accept(MediaType.APPLICATION_JSON)
        .exchange();

    // Assert
    assertThat(testResult).hasStatus(HttpStatus.OK);

    final FindAllGroupsCommand capturedCommand = commandCaptor.getValue();
    assertThat(capturedCommand.startDate()).isNull();
    assertThat(capturedCommand.endDate()).isNull();
    assertThat(capturedCommand.pageable().getPageNumber()).isZero();
    assertThat(capturedCommand.pageable().getPageSize()).isEqualTo(20);
    assertThat(capturedCommand.pageable().getSort().getOrderFor("name").getDirection())
        .isEqualTo(Sort.Direction.ASC);
  }

  @Test
  void shouldReturnEmptyTotalsAndNoDatesForGroupWithoutTransactions() {
    // Arrange
    final GroupDetails emptyGroup = new GroupDetails(
        UUID.randomUUID(), "Birthday", LocalDateTime.of(2026, 11, 18, 10, 0), 0L, null, null, List.of());
    when(service.findAll(any(FindAllGroupsCommand.class)))
        .thenReturn(new PageImpl<>(List.of(emptyGroup)));

    // Act
    final MvcTestResult testResult = mvc.get()
        .uri(URI)
        .with(authentication(AuthUtils.mockAuth(UUID.randomUUID())))
        .accept(MediaType.APPLICATION_JSON)
        .exchange();

    // Assert
    assertThat(testResult).hasStatus(HttpStatus.OK);
    assertThat(testResult).bodyJson().extractingPath("$.content[0].transactionCount").asNumber().isEqualTo(0);
    assertThat(testResult).bodyJson().extractingPath("$.content[0].firstTransactionDate").isNull();
    assertThat(testResult).bodyJson().extractingPath("$.content[0].lastTransactionDate").isNull();
    assertThat(testResult).bodyJson().extractingPath("$.content[0].totals").asArray().isEmpty();
  }

  @Test
  void shouldAcceptTheSameStartAndEndDate() {
    // Arrange
    when(service.findAll(any(FindAllGroupsCommand.class)))
        .thenReturn(new PageImpl<>(List.of()));

    // Act
    final MvcTestResult testResult = mvc.get()
        .uri(URI)
        .param("startDate", "2026-06-15")
        .param("endDate", "2026-06-15")
        .with(authentication(AuthUtils.mockAuth(UUID.randomUUID())))
        .accept(MediaType.APPLICATION_JSON)
        .exchange();

    // Assert
    assertThat(testResult).hasStatus(HttpStatus.OK);
  }

  @Test
  void shouldReturnBadRequestWhenTheStartDateIsAfterTheEndDate() {
    // Act
    final MvcTestResult testResult = mvc.get()
        .uri(URI)
        .param("startDate", "2026-12-31")
        .param("endDate", "2026-01-01")
        .with(authentication(AuthUtils.mockAuth(UUID.randomUUID())))
        .accept(MediaType.APPLICATION_JSON)
        .exchange();

    // Assert
    assertThat(testResult)
        .hasStatus(HttpStatus.BAD_REQUEST)
        .bodyJson()
        .hasPath("$.invalid_params.startDateOnOrBeforeEndDate");
    verifyNoInteractions(service);
  }

  private void assertAmount(final MvcTestResult testResult, final String path, final String expectedAmount) {
    assertThat(testResult).bodyJson().extractingPath(path).asNumber()
        .satisfies(amount -> assertThat(new BigDecimal(amount.toString())).isEqualByComparingTo(expectedAmount));
  }

}
