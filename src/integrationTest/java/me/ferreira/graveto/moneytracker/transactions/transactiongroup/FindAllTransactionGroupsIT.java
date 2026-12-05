package me.ferreira.graveto.moneytracker.transactions.transactiongroup;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;

import io.restassured.response.ValidatableResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import me.ferreira.graveto.common.domain.Currency;
import me.ferreira.graveto.moneytracker.accounts.domain.Account;
import me.ferreira.graveto.moneytracker.accounts.domain.AccountMembership;
import me.ferreira.graveto.moneytracker.accounts.domain.MembershipRole;
import me.ferreira.graveto.moneytracker.accounts.repository.AccountRepository;
import me.ferreira.graveto.moneytracker.categories.domain.Category;
import me.ferreira.graveto.moneytracker.categories.repository.CategoryRepository;
import me.ferreira.graveto.moneytracker.categories.service.command.FindAllCategoriesCommand;
import me.ferreira.graveto.moneytracker.config.MoneyTrackerBaseIntegrationTest;
import me.ferreira.graveto.moneytracker.transactions.domain.Transaction;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionGroup;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionGroupAccount;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionStatus;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionType;
import me.ferreira.graveto.moneytracker.transactions.repository.transaction.TransactionRepository;
import me.ferreira.graveto.moneytracker.transactions.repository.transactiongroup.TransactionGroupRepository;
import me.ferreira.graveto.moneytracker.transactions.repository.transactiongroupaccount.TransactionGroupAccountRepository;
import me.ferreira.graveto.moneytracker.utils.TransactionTestFactory;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.jdbc.Sql;

@Sql(scripts = {"/moneytracker/sql/delete_all.sql"}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
public class FindAllTransactionGroupsIT extends MoneyTrackerBaseIntegrationTest {

  private static final String PATH = "/transaction-groups";

  @Autowired
  private AccountRepository accountRepository;

  @Autowired
  private CategoryRepository categoryRepository;

  @Autowired
  private TransactionRepository transactionRepository;

  @Autowired
  private TransactionGroupRepository transactionGroupRepository;

  @Autowired
  private TransactionGroupAccountRepository transactionGroupAccountRepository;

  @Test
  void shouldListEachVisibleGroupOnceEvenWhenLinkedToSeveralAccountsOfTheCaller() {
    // Arrange
    final UUID userSid = UUID.randomUUID();
    final Account firstAccount = createAccount(userSid);
    final Account secondAccount = createAccount(userSid);
    final TransactionGroup algarve = createGroup("Algarve", userSid, firstAccount, secondAccount);
    createTransaction(firstAccount, algarve, TransactionType.EXPENSE, "10.00", LocalDate.of(2026, 3, 1));
    createTransaction(secondAccount, algarve, TransactionType.EXPENSE, "20.00", LocalDate.of(2026, 3, 2));

    // Act & Assert
    listGroups(userSid)
        .statusCode(200)
        .body("totalElements", is(1))
        .body("content", hasSize(1))
        .body("content[0].sid", is(algarve.getSid().toString()))
        .body("content[0].transactionCount", is(2));
  }

  @Test
  void shouldNotListGroupsLinkedOnlyToAccountsOfOtherUsers() {
    // Arrange
    final UUID userSid = UUID.randomUUID();
    final UUID otherUserSid = UUID.randomUUID();
    createGroup("Mine", userSid, createAccount(userSid));
    createGroup("Theirs", otherUserSid, createAccount(otherUserSid));

    // Act & Assert
    listGroups(userSid)
        .statusCode(200)
        .body("totalElements", is(1))
        .body("content.name", contains("Mine"));
  }

  @Test
  void shouldCountAndSumOnlyTransactionsOfTheCallersAccounts() {
    // Arrange
    final UUID userSid = UUID.randomUUID();
    final UUID otherMemberSid = UUID.randomUUID();
    final Account sharedAccount = createSharedAccount(userSid, otherMemberSid);
    final Account otherMembersPrivateAccount = createAccount(otherMemberSid);
    final TransactionGroup household = createGroup("Household", userSid, sharedAccount, otherMembersPrivateAccount);
    createTransaction(sharedAccount, household, TransactionType.EXPENSE, "10.00", LocalDate.of(2026, 3, 1));
    createTransaction(otherMembersPrivateAccount, household, TransactionType.EXPENSE, "25.00",
        LocalDate.of(2026, 3, 2));

    // Act
    final ValidatableResponse asUser = listGroups(userSid).statusCode(200);
    final ValidatableResponse asOtherMember = listGroups(otherMemberSid).statusCode(200);

    // Assert
    asUser.body("content[0].transactionCount", is(1));
    assertThat(amountAt(asUser, "content[0].totals[0].expense")).isEqualByComparingTo("10.00");

    asOtherMember.body("content[0].transactionCount", is(2));
    assertThat(amountAt(asOtherMember, "content[0].totals[0].expense")).isEqualByComparingTo("35.00");
  }

  @Test
  void shouldReturnTotalsPerCurrencyKeepTransfersApartAndExcludeTheOpeningBalance() {
    // Arrange
    final UUID userSid = UUID.randomUUID();
    final Account euroAccount = createAccount(userSid, Currency.EUR);
    final Account dollarAccount = createAccount(userSid, Currency.USD);
    final TransactionGroup trip = createGroup("Trip", userSid, euroAccount, dollarAccount);
    createTransaction(euroAccount, trip, TransactionType.OPENING_BALANCE, "999.00", LocalDate.of(2026, 1, 1));
    createTransaction(euroAccount, trip, TransactionType.INCOME, "100.00", LocalDate.of(2026, 2, 1));
    createTransaction(euroAccount, trip, TransactionType.EXPENSE, "30.00", LocalDate.of(2026, 3, 1));
    createTransaction(euroAccount, trip, TransactionType.TRANSFER_IN, "5.00", LocalDate.of(2026, 4, 1));
    createTransaction(euroAccount, trip, TransactionType.TRANSFER_OUT, "7.00", LocalDate.of(2026, 5, 1));
    createTransaction(dollarAccount, trip, TransactionType.EXPENSE, "20.00", LocalDate.of(2027, 1, 3));

    // Act
    final ValidatableResponse response = listGroups(userSid).statusCode(200);

    // Assert
    response
        .body("content[0].transactionCount", is(6))
        .body("content[0].firstTransactionDate", startsWith("2026-01-01T12:00"))
        .body("content[0].lastTransactionDate", startsWith("2027-01-03T12:00"))
        .body("content[0].totals", hasSize(2))
        .body("content[0].totals.currency", contains("EUR", "USD"));

    assertThat(amountAt(response, "content[0].totals[0].income")).isEqualByComparingTo("100.00");
    assertThat(amountAt(response, "content[0].totals[0].expense")).isEqualByComparingTo("30.00");
    assertThat(amountAt(response, "content[0].totals[0].transfersIn")).isEqualByComparingTo("5.00");
    assertThat(amountAt(response, "content[0].totals[0].transfersOut")).isEqualByComparingTo("7.00");
    assertThat(amountAt(response, "content[0].totals[0].netIncomeExpense")).isEqualByComparingTo("70.00");
    assertThat(amountAt(response, "content[0].totals[1].income")).isEqualByComparingTo("0");
    assertThat(amountAt(response, "content[0].totals[1].expense")).isEqualByComparingTo("20.00");
    assertThat(amountAt(response, "content[0].totals[1].netIncomeExpense")).isEqualByComparingTo("-20.00");
  }

  @Test
  void shouldListGroupWithoutTransactionsWithZeroCountNoDatesAndNoTotals() {
    // Arrange
    final UUID userSid = UUID.randomUUID();
    createGroup("Birthday", userSid, createAccount(userSid));

    // Act & Assert
    listGroups(userSid)
        .statusCode(200)
        .body("content[0].name", is("Birthday"))
        .body("content[0].transactionCount", is(0))
        .body("content[0].firstTransactionDate", nullValue())
        .body("content[0].lastTransactionDate", nullValue())
        .body("content[0].totals", empty());
  }

  @Test
  void shouldFilterByDateRangeOnSingleTransactionWithInclusiveBoundsAndWholeGroupTotals() {
    // Arrange
    final UUID userSid = UUID.randomUUID();
    final Account account = createAccount(userSid);

    final TransactionGroup straddles = createGroup("Straddles", userSid, account);
    createTransaction(account, straddles, TransactionType.EXPENSE, "1.00", LocalDate.of(2020, 6, 1));
    createTransaction(account, straddles, TransactionType.EXPENSE, "1.00", LocalDate.of(2030, 6, 1));

    final TransactionGroup inRange = createGroup("InRange", userSid, account);
    createTransaction(account, inRange, TransactionType.EXPENSE, "10.00", LocalDate.of(2025, 3, 1));
    createTransaction(account, inRange, TransactionType.EXPENSE, "5.00", LocalDate.of(2020, 6, 1));

    createTransactionInNewGroup("OnLowerBound", userSid, account, LocalDate.of(2024, 1, 1));
    createTransactionInNewGroup("OnUpperBound", userSid, account, LocalDate.of(2026, 12, 31));
    createTransactionInNewGroup("JustBefore", userSid, account, LocalDate.of(2023, 12, 31));
    createTransactionInNewGroup("JustAfter", userSid, account, LocalDate.of(2027, 1, 1));
    createGroup("Empty", userSid, account);

    // Act
    final ValidatableResponse response = listGroups(userSid,
        Map.of("startDate", "2024-01-01", "endDate", "2026-12-31")).statusCode(200);

    // Assert
    response
        .body("totalElements", is(3))
        .body("content.name", contains("InRange", "OnLowerBound", "OnUpperBound"))
        .body("content[0].transactionCount", is(2));
    assertThat(amountAt(response, "content[0].totals[0].expense")).isEqualByComparingTo("15.00");
  }

  @Test
  void shouldApplyOpenEndedDateBounds() {
    // Arrange
    final UUID userSid = UUID.randomUUID();
    final Account account = createAccount(userSid);
    createTransactionInNewGroup("Old", userSid, account, LocalDate.of(2020, 1, 1));
    createTransactionInNewGroup("New", userSid, account, LocalDate.of(2027, 1, 1));

    // Act & Assert
    listGroups(userSid, Map.of("startDate", "2026-01-01"))
        .statusCode(200)
        .body("content.name", contains("New"));

    listGroups(userSid, Map.of("endDate", "2025-12-31"))
        .statusCode(200)
        .body("content.name", contains("Old"));
  }

  @Test
  void shouldIgnoreTransactionsOfOtherMembersAccountsWhenFilteringByDate() {
    // Arrange
    final UUID userSid = UUID.randomUUID();
    final UUID otherMemberSid = UUID.randomUUID();
    final Account sharedAccount = createSharedAccount(userSid, otherMemberSid);
    final Account otherMembersPrivateAccount = createAccount(otherMemberSid);
    final TransactionGroup household = createGroup("Household", userSid, sharedAccount, otherMembersPrivateAccount);
    createTransaction(sharedAccount, household, TransactionType.EXPENSE, "10.00", LocalDate.of(2020, 1, 1));
    createTransaction(otherMembersPrivateAccount, household, TransactionType.EXPENSE, "25.00",
        LocalDate.of(2026, 5, 5));

    final Map<String, String> year2026 = Map.of("startDate", "2026-01-01", "endDate", "2026-12-31");

    // Act & Assert
    listGroups(userSid, year2026)
        .statusCode(200)
        .body("totalElements", is(0));

    listGroups(otherMemberSid, year2026)
        .statusCode(200)
        .body("content.name", contains("Household"));
  }

  @Disabled("Enable together with the name filter after the upgrade to PostgreSQL 18: LIKE on the nondeterministic "
      + "ignore_accents collation needs it. The filter is a plain lower(name) like lower(pattern).")
  @Test
  void shouldFilterByNameContainingTheTextIgnoringCaseAndAccents() {
    // Arrange
    final UUID userSid = UUID.randomUUID();
    final Account account = createAccount(userSid);
    createGroup("Férias de Verão", userSid, account);
    createGroup("Natal", userSid, account);
    createGroup("Algarve", userSid, account);

    // Act & Assert
    listGroups(userSid, Map.of("name", "FÉRIAS"))
        .statusCode(200)
        .body("content.name", contains("Férias de Verão"));

    listGroups(userSid, Map.of("name", "verão"))
        .statusCode(200)
        .body("content.name", contains("Férias de Verão"));

    listGroups(userSid, Map.of("name", "  natal "))
        .statusCode(200)
        .body("content.name", contains("Natal"));

    listGroups(userSid, Map.of("name", "ferias"))
        .statusCode(200)
        .body("content.name", contains("Férias de Verão"));

    listGroups(userSid, Map.of("name", "nátal"))
        .statusCode(200)
        .body("content.name", contains("Natal"));
  }

  @Disabled("Enable together with the name filter after the upgrade to PostgreSQL 18.")
  @Test
  void shouldTreatLikeWildcardsInTheNameFilterLiterally() {
    // Arrange
    final UUID userSid = UUID.randomUUID();
    final Account account = createAccount(userSid);
    createGroup("100% sure", userSid, account);
    createGroup("a_b", userSid, account);
    createGroup("Algarve", userSid, account);

    // Act & Assert
    listGroups(userSid, Map.of("name", "%"))
        .statusCode(200)
        .body("content.name", contains("100% sure"));

    listGroups(userSid, Map.of("name", "_"))
        .statusCode(200)
        .body("content.name", contains("a_b"));
  }

  @Test
  void shouldPageByNameWithIdAsTieBreakerForGroupsSharingTheSameName() {
    // Arrange
    final UUID userSid = UUID.randomUUID();
    final UUID otherMemberSid = UUID.randomUUID();
    final Account sharedAccount = createSharedAccount(userSid, otherMemberSid);
    final TransactionGroup firstAlpha = createGroup("Alpha", userSid, sharedAccount);
    final TransactionGroup secondAlpha = createGroup("Alpha", otherMemberSid, sharedAccount);
    createGroup("Charlie", userSid, sharedAccount);
    createGroup("Bravo", userSid, sharedAccount);

    // Act & Assert
    listGroups(userSid, Map.of("size", 2, "page", 0))
        .statusCode(200)
        .body("totalElements", is(4))
        .body("totalPages", is(2))
        .body("content.sid", contains(firstAlpha.getSid().toString(), secondAlpha.getSid().toString()));

    listGroups(userSid, Map.of("size", 2, "page", 1))
        .statusCode(200)
        .body("content.name", contains("Bravo", "Charlie"));

    listGroups(userSid, Map.of("sort", "name,desc"))
        .statusCode(200)
        .body("content.name", contains("Charlie", "Bravo", "Alpha", "Alpha"));
  }

  @Test
  void shouldSortByCreationDate() {
    // Arrange
    final UUID userSid = UUID.randomUUID();
    final Account account = createAccount(userSid);
    createGroup("First", userSid, account);
    createGroup("Second", userSid, account);
    createGroup("Third", userSid, account);

    // Act & Assert
    listGroups(userSid, Map.of("sort", "createdAt,desc"))
        .statusCode(200)
        .body("content.name", contains("Third", "Second", "First"));

    listGroups(userSid, Map.of("sort", "createdAt,asc"))
        .statusCode(200)
        .body("content.name", contains("First", "Second", "Third"));
  }

  private ValidatableResponse listGroups(final UUID userSid) {
    return listGroups(userSid, Map.of());
  }

  private ValidatableResponse listGroups(final UUID userSid, final Map<String, ?> queryParams) {
    return given()
        .header("Authorization", "Bearer " + userSid)
        .queryParams(queryParams)
        .when()
        .get(PATH)
        .then()
        .log().ifValidationFails();
  }

  private BigDecimal amountAt(final ValidatableResponse response, final String path) {
    final Object amount = response.extract().path(path);
    return new BigDecimal(String.valueOf(amount));
  }

  private Account createAccount(final UUID ownerSid) {
    return createAccount(ownerSid, Currency.EUR);
  }

  private Account createAccount(final UUID ownerSid, final Currency currency) {
    final Account account = Account.create(BigDecimal.TEN, currency, "Santander");
    account.addMembership(AccountMembership.create(ownerSid, MembershipRole.OWNER));
    accountRepository.save(account);
    return account;
  }

  private Account createSharedAccount(final UUID ownerSid, final UUID contributorSid) {
    final Account account = Account.create(BigDecimal.TEN, Currency.EUR, "Santander");
    account.addMembership(AccountMembership.create(ownerSid, MembershipRole.OWNER));
    account.addMembership(AccountMembership.create(contributorSid, MembershipRole.CONTRIBUTOR));
    accountRepository.save(account);
    return account;
  }

  private TransactionGroup createGroup(final String name, final UUID createdBy, final Account... linkedAccounts) {
    final TransactionGroup group = transactionGroupRepository.save(TransactionGroup.create(name, createdBy));
    for (final Account linkedAccount : linkedAccounts) {
      transactionGroupAccountRepository.save(TransactionGroupAccount.create(group, linkedAccount));
    }
    return group;
  }

  private Transaction createTransaction(final Account account, final TransactionGroup group,
                                        final TransactionType type, final String amount, final LocalDate date) {
    final Category category = categoryRepository
        .findAll(new FindAllCategoriesCommand(UUID.randomUUID(), null, null, null, null))
        .getFirst();

    final Transaction transaction = TransactionTestFactory.createTransaction(
        account, category, type, new BigDecimal(amount), TransactionStatus.ACTIVE, date);
    transaction.setCurrency(account.getBaseCurrency());
    transaction.setTransactionGroup(group);
    return transactionRepository.save(transaction);
  }

  private void createTransactionInNewGroup(final String groupName, final UUID createdBy, final Account account,
                                           final LocalDate date) {
    final TransactionGroup group = createGroup(groupName, createdBy, account);
    createTransaction(account, group, TransactionType.EXPENSE, "1.00", date);
  }

}
