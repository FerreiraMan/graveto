package me.ferreira.graveto.moneytracker.transactions.service.transactiongroup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import me.ferreira.graveto.common.domain.Currency;
import me.ferreira.graveto.common.web.exception.ApplicationException;
import me.ferreira.graveto.common.web.exception.common.InvalidRequestException;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionGroup;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionType;
import me.ferreira.graveto.moneytracker.transactions.repository.transactiongroup.TransactionGroupRepository;
import me.ferreira.graveto.moneytracker.transactions.repository.transactiongroup.TransactionGroupSearchCriteria;
import me.ferreira.graveto.moneytracker.transactions.service.TransactionService;
import me.ferreira.graveto.moneytracker.transactions.service.transaction.command.GenerateTransactionGroupAggregateCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.command.FindAllGroupsCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.impl.TransactionGroupServiceImpl;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.payload.GroupDetails;
import me.ferreira.graveto.moneytracker.utils.TransactionGroupUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
public class FindAllGroupsServiceImplTest {

  private static final LocalDateTime FIRST_TRANSACTION_DATE = LocalDateTime.of(2026, 12, 2, 9, 0);
  private static final LocalDateTime LAST_TRANSACTION_DATE = LocalDateTime.of(2027, 1, 3, 18, 30);
  private static final Pageable DEFAULT_PAGEABLE = PageRequest.of(0, 20, Sort.by("name"));

  @InjectMocks
  private TransactionGroupServiceImpl service;

  @Mock
  private TransactionService transactionService;

  @Mock
  private TransactionGroupRepository transactionGroupRepository;

  private UUID userSid;

  @BeforeEach
  void setUp() {
    userSid = UUID.randomUUID();
  }

  @Test
  void shouldMapGroupsToDetailsAndKeepThePageMetadata() {
    // Arrange
    final TransactionGroup christmas = TransactionGroupUtils.createGroup("Christmas 2026");
    final LocalDateTime createdAt = LocalDateTime.of(2026, 11, 18, 10, 0);
    christmas.setCreatedAt(createdAt);
    final TransactionGroup emptyGroup = TransactionGroupUtils.createGroup("Birthday");
    final Pageable pageable = PageRequest.of(1, 2, Sort.by("name"));

    when(transactionGroupRepository.findAll(any(TransactionGroupSearchCriteria.class)))
        .thenReturn(new PageImpl<>(List.of(christmas, emptyGroup), pageable, 5));
    when(transactionService.generateTransactionGroupAggregates(any())).thenReturn(List.of(
        TransactionGroupUtils.createAggregate(christmas, Currency.EUR, TransactionType.EXPENSE, "40.00", 3,
            FIRST_TRANSACTION_DATE, LAST_TRANSACTION_DATE),
        TransactionGroupUtils.createAggregate(christmas, Currency.EUR, TransactionType.INCOME, "100.00", 1,
            FIRST_TRANSACTION_DATE, FIRST_TRANSACTION_DATE)
    ));

    // Act
    final Page<GroupDetails> result = service.findAll(command(null, null, pageable));

    // Assert
    assertThat(result.getTotalElements()).isEqualTo(5);
    assertThat(result.getNumber()).isEqualTo(1);
    assertThat(result.getSize()).isEqualTo(2);
    assertThat(result.getContent()).extracting(GroupDetails::sid)
        .containsExactly(christmas.getSid(), emptyGroup.getSid());

    final GroupDetails christmasDetails = result.getContent().get(0);
    assertThat(christmasDetails.name()).isEqualTo("Christmas 2026");
    assertThat(christmasDetails.createdAt()).isEqualTo(createdAt);
    assertThat(christmasDetails.transactionCount()).isEqualTo(4);
    assertThat(christmasDetails.firstTransactionDate()).isEqualTo(FIRST_TRANSACTION_DATE);
    assertThat(christmasDetails.lastTransactionDate()).isEqualTo(LAST_TRANSACTION_DATE);
    assertThat(christmasDetails.totals()).hasSize(1);
    assertThat(christmasDetails.totals().getFirst().netIncomeExpense()).isEqualByComparingTo("60.00");
  }

  @Test
  void shouldReturnEmptyGroupsWithZeroCountNoDatesAndNoTotals() {
    // Arrange
    final TransactionGroup emptyGroup = TransactionGroupUtils.createGroup("Birthday");

    when(transactionGroupRepository.findAll(any(TransactionGroupSearchCriteria.class)))
        .thenReturn(new PageImpl<>(List.of(emptyGroup), DEFAULT_PAGEABLE, 1));
    when(transactionService.generateTransactionGroupAggregates(any())).thenReturn(List.of());

    // Act
    final GroupDetails details = service.findAll(command(null, null, DEFAULT_PAGEABLE)).getContent().getFirst();

    // Assert
    assertThat(details.sid()).isEqualTo(emptyGroup.getSid());
    assertThat(details.transactionCount()).isZero();
    assertThat(details.firstTransactionDate()).isNull();
    assertThat(details.lastTransactionDate()).isNull();
    assertThat(details.totals()).isEmpty();
  }

  @Test
  void shouldAskTheAggregateQueryForTheGroupsOfThePageAndTheCaller() {
    // Arrange
    final TransactionGroup first = TransactionGroupUtils.createGroup("Algarve");
    final TransactionGroup second = TransactionGroupUtils.createGroup("Birthday");

    when(transactionGroupRepository.findAll(any(TransactionGroupSearchCriteria.class)))
        .thenReturn(new PageImpl<>(List.of(first, second), DEFAULT_PAGEABLE, 2));
    when(transactionService.generateTransactionGroupAggregates(any())).thenReturn(List.of());

    // Act
    service.findAll(command(null, null, DEFAULT_PAGEABLE));

    // Assert
    final ArgumentCaptor<GenerateTransactionGroupAggregateCommand> commandCaptor =
        ArgumentCaptor.forClass(GenerateTransactionGroupAggregateCommand.class);
    verify(transactionService).generateTransactionGroupAggregates(commandCaptor.capture());
    assertThat(commandCaptor.getValue().userSid()).isEqualTo(userSid);
    assertThat(commandCaptor.getValue().transactionGroups()).containsExactly(first, second);
  }

  @Test
  void shouldSkipTheAggregateQueryWhenThePageIsEmpty() {
    // Arrange
    when(transactionGroupRepository.findAll(any(TransactionGroupSearchCriteria.class)))
        .thenReturn(new PageImpl<>(List.of(), DEFAULT_PAGEABLE, 0));

    // Act
    final Page<GroupDetails> result = service.findAll(command(null, null, DEFAULT_PAGEABLE));

    // Assert
    assertThat(result.getContent()).isEmpty();
    verifyNoInteractions(transactionService);
  }

  @Test
  void shouldPassTheFiltersToTheRepositoryAndAddTheIdAsSortTieBreaker() {
    // Arrange
    final LocalDate startDate = LocalDate.of(2026, 1, 1);
    final LocalDate endDate = LocalDate.of(2026, 12, 31);
    final Pageable pageable = PageRequest.of(2, 10, Sort.by(Sort.Direction.DESC, "name"));

    when(transactionGroupRepository.findAll(any(TransactionGroupSearchCriteria.class)))
        .thenReturn(new PageImpl<>(List.of(), pageable, 0));

    // Act
    service.findAll(command(startDate, endDate, pageable));

    // Assert
    final ArgumentCaptor<TransactionGroupSearchCriteria> criteriaCaptor =
        ArgumentCaptor.forClass(TransactionGroupSearchCriteria.class);
    verify(transactionGroupRepository).findAll(criteriaCaptor.capture());

    final TransactionGroupSearchCriteria criteria = criteriaCaptor.getValue();
    assertThat(criteria.userSid()).isEqualTo(userSid);
    assertThat(criteria.startDate()).isEqualTo(startDate);
    assertThat(criteria.endDate()).isEqualTo(endDate);
    assertThat(criteria.pageable().getPageNumber()).isEqualTo(2);
    assertThat(criteria.pageable().getPageSize()).isEqualTo(10);
    assertThat(criteria.pageable().getSort().stream().map(Sort.Order::getProperty))
        .containsExactly("name", "id");
    assertThat(criteria.pageable().getSort().getOrderFor("name").getDirection()).isEqualTo(Sort.Direction.DESC);
  }

  @ParameterizedTest
  @ValueSource(strings = {"name", "createdAt"})
  void shouldAcceptTheSupportedSortProperties(final String property) {
    // Arrange
    final Pageable pageable = PageRequest.of(0, 20, Sort.by(property));

    when(transactionGroupRepository.findAll(any(TransactionGroupSearchCriteria.class)))
        .thenReturn(new PageImpl<>(List.of(), pageable, 0));

    // Act
    final Page<GroupDetails> result = service.findAll(command(null, null, pageable));

    // Assert
    assertThat(result.getContent()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"amount", "transactions", "createdBy", "id"})
  void shouldRejectUnsupportedSortProperties(final String property) {
    // Arrange
    final FindAllGroupsCommand command = command(null, null, PageRequest.of(0, 20, Sort.by(property)));

    // Act & Assert
    assertThatThrownBy(() -> service.findAll(command))
        .isInstanceOf(InvalidRequestException.class)
        .satisfies(ex -> {
          final ApplicationException applicationException = (ApplicationException) ex;
          assertThat(applicationException.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
          assertThat(applicationException.getSafeMessage())
              .isEqualTo("Groups can only be sorted by name or createdAt.");
        });

    verifyNoInteractions(transactionGroupRepository, transactionService);
  }

  private FindAllGroupsCommand command(final LocalDate startDate, final LocalDate endDate,
                                       final Pageable pageable) {
    return new FindAllGroupsCommand(userSid, startDate, endDate, pageable);
  }

}
