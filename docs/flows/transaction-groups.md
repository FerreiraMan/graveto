# Transaction groups

Status: assign, ungroup and list are implemented. Assign and ungroup are merged (`8a62681`); the list endpoint is on branch `feature/list-transaction-groups`. The list has no name filter yet: it waits for the upgrade to PostgreSQL 18 (see known limits). Controller, domain, service, exception handler and integration tests are in place for all three. There are no separate repository tests: the queries run in the integration tests. Items still marked **unverified** are listed under known limits.

Last verified: 2026-12-05 against commit `2477370` plus uncommitted changes (the list endpoint, and the caller-scoped count in assign). Run and passing: the full unit suite (718 tests, 1 skipped) and the full integration suite (181 tests, 2 skipped: the two name-filter ITs, on purpose), with 0 failures, read from the result files of a run that finished at 18:20. One file changed after that run, `GroupAggregateAccumulator` (visibility modifiers only); its test class and `FindAllGroupsServiceImplTest` were run again afterwards and pass, together with `checkstyleMain`. Checkstyle on test and integrationTest passed in my run right after the name filter was removed, which is the last change to those sources. Everything else was read from the code, not run.

## Purpose
A user labels the transactions of an event (a holiday, a party) with a **group**. A transaction belongs to at most one group. A group is visible to every user who can access one of the accounts it is linked to, so a household shares groups without setup.

Out of scope for now: a name filter on the list (waits for PostgreSQL 18), the drill-down to a group's transactions, a single-group endpoint, rename, delete.

## Data model

```mermaid
erDiagram
    ACCOUNTS ||--o{ TRANSACTIONS : has
    TRANSACTION_GROUPS ||--o{ TRANSACTIONS : "groups (group_id, nullable)"
    TRANSACTION_GROUPS ||--o{ TRANSACTION_GROUP_ACCOUNTS : "visible from"
    ACCOUNTS ||--o{ TRANSACTION_GROUP_ACCOUNTS : "links"

    TRANSACTION_GROUPS {
        bigint id PK
        uuid sid UK
        varchar name "collation ignore_accents"
        uuid created_by
    }
    TRANSACTION_GROUP_ACCOUNTS {
        bigint id PK
        bigint group_id FK "ON DELETE CASCADE"
        bigint account_id FK
    }
    TRANSACTIONS {
        bigint id PK
        bigint group_id FK "nullable, ON DELETE SET NULL"
    }
```

Constraints and indexes:
- `transaction_groups`: unique `(created_by, LOWER(name))`. A user cannot own two groups with the same name; different users may reuse a name.
- `transaction_group_accounts`: unique `(group_id, account_id)`, plus an index on `account_id`.
- `transactions.group_id`: partial index where `group_id IS NOT NULL`.

## Assign transactions to a group

`POST /api/transaction-groups`

Request: `accountSid`, `transactionSids` (1 to 500), either `groupSid` or `groupName`, and `replaceExistingGroup` (optional, `null` or omitted becomes `false`).

```mermaid
flowchart TD
    A[Request] --> B{"Caller can update<br/>transactions on account?"}
    B -- no --> X1[403]
    B -- yes --> C{"All sids are ACTIVE<br/>transactions of this account?"}
    C -- no --> X2[422 missing or deleted transactions]
    C -- yes --> D{"groupSid given?"}
    D -- yes --> E{"Group visible<br/>to caller?"}
    E -- no --> X3[404 group not found]
    E -- yes --> G
    D -- no --> F["Find oldest visible group<br/>by name, case-insensitive"]
    F --> G{"Replace flag false AND any<br/>transaction in another group?"}
    G -- yes --> X4[422 with group_conflicts]
    G -- no --> H{"Target group exists?"}
    H -- no --> I["Create group<br/>created_by = caller"]
    H -- yes --> J
    I --> J["Link group to account<br/>if not linked yet"]
    J --> K["Apply to each transaction:<br/>ADDED, MOVED or UNCHANGED"]
    K --> L["Count transactions in group<br/>on the caller's accounts"]
    L --> M[200 with counts]
```

Response: `groupSid`, `groupName`, `totalTransactions`, `added`, `moved`, `alreadyInGroup`.

## Ungroup transactions

`POST /api/transaction-groups/ungroup`

Request: `accountSid`, `transactionSids` (1 to 500).

```mermaid
flowchart TD
    A[Request] --> B{"Caller can update<br/>transactions on account?"}
    B -- no --> X1[403]
    B -- yes --> C{"All sids are ACTIVE<br/>transactions of this account?"}
    C -- no --> X2[422 missing or deleted transactions]
    C -- yes --> D["Clear group on each transaction:<br/>REMOVED or UNCHANGED"]
    D --> E[200 with counts]
```

Response: `removed`, `alreadyUngrouped`.

## List groups

`GET /api/transaction-groups`

A group is listed when it is linked to an account the caller belongs to. Counts, dates and totals use only the transactions of the caller's own accounts, so a household member never sees the amounts of another member's private account.

Query parameters, all optional:

| Parameter | Rule |
|---|---|
| `startDate`, `endDate` | ISO dates, both inclusive. A group matches when it has a transaction in the range, in one of the caller's accounts. A start date after the end date is a 400 |
| `page`, `size` | Default page 0, size 20 |
| `sort` | `name` or `createdAt`. Default `name,asc`. Any other field is a 400. The group `id` is always added as the last sort key, so groups sharing a name keep a stable page order |

```mermaid
flowchart TD
    A["Request: filters, page, sort"] --> B{"startDate on or before endDate?"}
    B -- no --> X1["400 invalid_params"]
    B -- yes --> C{"Sort is name or createdAt?"}
    C -- no --> X2["400 unsupported sort"]
    C -- yes --> D["Page of visible groups, filtered by date range, ordered by sort then id"]
    D --> E{"Page empty?"}
    E -- yes --> F["200 empty page"]
    E -- no --> G["One aggregate query for the groups of the page, caller's accounts only"]
    G --> H["Fold rows into a count, first and last date and totals per currency"]
    H --> I["200 page of group summaries"]
```

Response: the standard `Page` envelope. Each item:

```json
{
  "sid": "uuid",
  "name": "Christmas 2026",
  "createdAt": "2026-11-18T10:00:00",
  "transactionCount": 12,
  "firstTransactionDate": "2026-12-02T09:00:00",
  "lastTransactionDate": "2027-01-03T18:30:00",
  "totals": [
    { "currency": "EUR", "income": 50.00, "expense": 840.50,
      "transfersIn": 0, "transfersOut": 0, "netIncomeExpense": -790.50 }
  ]
}
```

List errors:

| Status | Cause | Body |
|---|---|---|
| 400 | `startDate` after `endDate` | `invalid_params.startDateOnOrBeforeEndDate` |
| 400 | `sort` names a field other than `name` or `createdAt` | `Groups can only be sorted by name or createdAt.` The rejected field is kept out of the response. Asserted by `FindAllGroupsServiceImplTest.shouldRejectUnsupportedSortProperties` (status and message), not by an integration test |

There is no 403 or 404: the list only ever contains what the caller can see. A missing or invalid token is rejected by the security filter like on every endpoint, which these tests do not exercise.

## Sequence: assign by name

```mermaid
sequenceDiagram
    actor U as User
    participant C as TransactionGroupController
    participant S as TransactionGroupServiceImpl
    participant A as AccountService
    participant T as TransactionService
    participant G as Group repositories

    U->>C: POST /transaction-groups
    C->>S: assignToGroup(command)
    S->>A: fetchAccountEntity + validateUserPermission
    S->>T: findAllBySidFromAccountAndStatus (fetches current group)
    S->>G: findAllVisibleToUser, findOldestByName
    S->>S: rejectIfInOtherGroups
    opt no existing group
        S->>G: save new TransactionGroup
    end
    S->>G: link group to account if missing
    S->>S: transaction.assignToGroup for each
    S->>T: countByTransactionGroupForUser
    S-->>C: AssignToGroupDetails
    C-->>U: 200 TransactionGroupResponseDto
```

## Rules and invariants
- Counts, dates and totals only cover the transactions of accounts the caller belongs to, in the list and in the assign response. Another member's private account never leaks into a shared group's numbers. Asserted by `FindAllTransactionGroupsIT.shouldCountAndSumOnlyTransactionsOfTheCallersAccounts` (the same group shows 1 transaction and 10.00 to one member and 2 and 35.00 to the other) and, for `totalTransactions` in the assign response, by `AssignToGroupIT.shouldCountOnlyTransactionsOfTheCallersAccountsInTheTotal`.
- A group is listed once however many of the caller's accounts it links to, so paging and `totalElements` stay correct. Asserted by `FindAllTransactionGroupsIT.shouldListEachVisibleGroupOnceEvenWhenLinkedToSeveralAccountsOfTheCaller`. Groups linked only to other users' accounts are not listed (`shouldNotListGroupsLinkedOnlyToAccountsOfOtherUsers`).
- Totals are per currency, because a group can span accounts of different currencies and there is no conversion. `netIncomeExpense` is income minus expense. Transfers in and out are separate fields and never enter the net. The opening balance counts in `transactionCount` and in the first and last dates but not in any total. Asserted by `GroupAggregateAccumulatorTest` (all nine tests, including `shouldDeriveNetFromIncomeAndExpenseWhateverTheRowOrder`, `shouldKeepEveryCurrencyAndSortThemByCode`, `shouldKeepTransfersApartFromTheNet` and `shouldCountOpeningBalanceButLeaveItOutOfTheTotals`) and end to end by `FindAllTransactionGroupsIT.shouldReturnTotalsPerCurrencyKeepTransfersApartAndExcludeTheOpeningBalance`.
- A group with no transactions is listed with `transactionCount` 0, no dates and no totals, and never matches a date filter. Asserted by `FindAllGroupsServiceImplTest.shouldReturnEmptyGroupsWithZeroCountNoDatesAndNoTotals` and `FindAllTransactionGroupsIT.shouldListGroupWithoutTransactionsWithZeroCountNoDatesAndNoTotals` (the date side is covered by `shouldFilterByDateRangeOnSingleTransactionWithInclusiveBoundsAndWholeGroupTotals`, where the empty group is not returned).
- The date range is checked on a single transaction of the caller's accounts, with both bounds inclusive: a group with transactions only before and only after the range does not match. Totals ignore the range and always cover the whole group. Asserted by `FindAllTransactionGroupsIT.shouldFilterByDateRangeOnSingleTransactionWithInclusiveBoundsAndWholeGroupTotals`, `shouldApplyOpenEndedDateBounds` and `shouldIgnoreTransactionsOfOtherMembersAccountsWhenFilteringByDate`. A start date after the end date is rejected by `FindAllTransactionGroupsControllerTest.shouldReturnBadRequestWhenTheStartDateIsAfterTheEndDate`, and equal dates are accepted (`shouldAcceptTheSameStartAndEndDate`).
- There is no name filter on the list yet. It needs `LIKE` on the `ignore_accents` column, which Postgres 16 rejects (SQLSTATE 0A000), and the project does not work around that with a second collation. It is planned for the upgrade to PostgreSQL 18 as a plain `lower(name) like lower(pattern)`, ignoring case and accents like the assign lookup. The tests are written and skipped with `@Disabled`: `FindAllTransactionGroupsIT.shouldFilterByNameContainingTheTextIgnoringCaseAndAccents` and `shouldTreatLikeWildcardsInTheNameFilterLiterally`. Enable them with the filter.
- Sorting is limited to `name` and `createdAt`, and the `id` is always the last key. Asserted by `FindAllGroupsServiceImplTest.shouldAcceptTheSupportedSortProperties`, `shouldRejectUnsupportedSortProperties` and `shouldPassTheFiltersToTheRepositoryAndAddTheIdAsSortTieBreaker`, and end to end by `FindAllTransactionGroupsIT.shouldPageByNameWithIdAsTieBreakerForGroupsSharingTheSameName` and `shouldSortByCreationDate`.
- The list runs one aggregate query for the groups of the page, and none when the page is empty. Asserted by `FindAllGroupsServiceImplTest.shouldAskTheAggregateQueryForTheGroupsOfThePageAndTheCaller` and `shouldSkipTheAggregateQueryWhenThePageIsEmpty`.
- A transaction that is deleted leaves its group, so group counts and ungroup never see deleted transactions. `Transaction.markAsDeleted` clears the group. It is the only delete path for transactions (`TransactionServiceImpl`) and for both transfer legs (`TransferServiceImpl`), read from the code and not run end to end. Asserted at domain level by `TransactionTest.shouldClearGroupWhenMarkedAsDeleted`, `shouldMarkAsDeletedWhenItHasNoGroup` and `shouldThrowWhenMarkingAnAlreadyDeletedTransactionAsDeleted`. The group-account link stays, so a group whose last transaction was deleted stays visible with no transactions.
- A transaction has zero or one group. Asserted by `TransactionTest.shouldAddTransactionToGroupWhenItHasNone`, `shouldMoveTransactionWhenItIsInAnotherGroup` and `shouldRemoveTransactionFromItsGroup`: assigning replaces the single group reference.
- A group sid is accepted only if the group is among the groups visible to the caller (linked to an account the caller belongs to). Unknown and invisible groups return the same 404. Asserted at service level by `AssignToGroupServiceImplTest.shouldThrowIfGroupSidIsNotVisibleToUser` and `shouldAssignToVisibleGroupBySid`. Asserted end to end by `AssignToGroupIT.shouldReturnNotFoundForGroupVisibleOnlyToAnotherHousehold`, `shouldLetAnotherMemberOfLinkedAccountAssignToTheGroup` and `shouldLinkTheGroupToSecondAccountAndNotDuplicateTheLinkOnRepeat`, which run the real visibility query.
- The group-account link is created on every assign, so every account that holds a grouped transaction is linked to its group. Visibility depends on this: keep it true if you add another way to set `group_id`. Asserted by `AssignToGroupServiceImplTest.shouldCreateGroupAndLinkItToAccountWhenNameMatchesNoVisibleGroup` (link saved for a new group) and `shouldReuseExistingGroupFoundByNameAndKeepExistingLink` (no second link when one exists).
- Moving a transaction out of another group is the user's decision, expressed through `replaceExistingGroup`. The backend never moves it silently. Asserted by `AssignToGroupServiceImplTest.shouldRejectWithGroupConflictsAndChangeNothingWhenReplaceFlagIsFalse`, `shouldReportOneConflictPerOtherGroup` and `shouldMoveTransactionsOutOfOtherGroupsWhenReplaceFlagIsTrue`.
- A transaction already in the target group is left unchanged and counted in `alreadyInGroup`. At domain level, `Transaction.assignToGroup` returns `UNCHANGED` when the target has the same `sid` as the current group, even for a different instance. Asserted by `TransactionTest.shouldLeaveTransactionUnchangedWhenItIsAlreadyInTheTargetGroup` and `shouldTreatGroupsWithTheSameSidAsTheSameGroup`, and for the count by `AssignToGroupServiceImplTest.shouldCountTransactionsAlreadyInTargetGroupWithoutReportingConflict`. Ungroup counts `removed` and `alreadyUngrouped` the same way: `UngroupServiceImplTest.shouldRemoveGroupedTransactionsAndCountAlreadyUngroupedOnes` and `shouldReportZeroRemovedWhenNoTransactionIsGrouped`.
- A name matching several visible groups resolves to the oldest (`createdAt`, then `id`). The service takes the first result of `findOldestByName` (`AssignToGroupServiceImplTest.shouldReuseExistingGroupFoundByNameAndKeepExistingLink`). The ordering lives in the query. Asserted end to end by `AssignToGroupIT.shouldPickTheOldestWhenTwoVisibleGroupsShareTheSameName`.
- The group name is trimmed before the lookup and before a group is created. Asserted by `AssignToGroupServiceImplTest.shouldTrimGroupNameBeforeLookupAndCreation`.
- Only a member whose role can update transactions may assign or ungroup. Asserted by `shouldThrowIfUserCannotUpdateTransactionsDuringAssignToGroup` and `shouldThrowIfUserCannotUpdateTransactionsDuringUngroup`, which use a non-member. Both current roles (`OWNER`, `CONTRIBUTOR`) can update, so a non-member is the only 403 case today.
- The whole request is atomic: any rejection leaves every transaction unchanged. At service level, the conflict case saves no group and no link and leaves every transaction as it was (`shouldRejectWithGroupConflictsAndChangeNothingWhenReplaceFlagIsFalse`), and a missing transaction stops the request before any repository call (`shouldThrowIfSomeTransactionsAreMissingDuringAssignToGroup`). The database rollback comes from `@Transactional` and is **unverified** until the integration tests.
- Identity comes from the authentication principal, never from the request body. Asserted by `AssignToGroupControllerTest.shouldAssignToGroupByNameSuccessfully` and `UngroupControllerTest.shouldUngroupSuccessfully`, which check that the command carries the principal's `userSid`.
- An omitted `replaceExistingGroup` is treated as `false`. Asserted by `AssignToGroupControllerTest.shouldDefaultReplaceExistingGroupToFalseWhenOmitted`.
- The request limits in the errors table are asserted by `shouldReturnBadRequestForInvalidPayloads` in both controller tests.

Tests by layer:

| Layer | Status |
|---|---|
| Controller (`web`) | Done: `AssignToGroupControllerTest` (10), `UngroupControllerTest` (5), `FindAllTransactionGroupsControllerTest` (5), helper `TransactionGroupDtoAssertions` |
| Domain | Done: `TransactionTest` (10 group tests), `TransactionGroupTest` (2), `TransactionGroupAccountTest` (1). Covers `Transaction.assignToGroup` (ADDED, MOVED, UNCHANGED), `removeFromGroup` (REMOVED, UNCHANGED), `markAsDeleted` clearing the group, and the two factories |
| Service | Done: `AssignToGroupServiceImplTest` (12), `UngroupServiceImplTest` (5), `FindAllGroupsServiceImplTest` (11), `GroupAggregateAccumulatorTest` (9, plain unit test of the aggregation, no Spring), helper `TransactionGroupUtils`. Repositories and `TransactionService` are mocked, so queries are not exercised |
| Exception handler (`group_conflicts`, 409) | Done: `GlobalExceptionHandlerTest` (6 new tests, 29 in the class). Covers extra properties in the error body, no extras for plain exceptions, and the 409 body, no constraint leak and WARN log. Writing these found and fixed a bug: the extras replaced the whole body map and dropped `timestamp` |
| Integration | Done: `AssignToGroupIT` (16), `UngroupIT` (6), `FindAllTransactionGroupsIT` (12, of which 2 name-filter tests are `@Disabled` until PostgreSQL 18). Real Postgres via Testcontainers. Kept to what needs a database: the queries, the collation and unique index, the `EXISTS` visibility and date subqueries, paging with a stable order, scoping to the caller's accounts, conflicts, the deleted-status filter, and rejection leaving no change. The 403, the by-sid assign, the ungroup counts and mixed groups are covered by the service and controller tests only. A rollback after a partial write and a real concurrent create are not covered |

Rules without a test name above are not asserted yet. Add the test name next to each rule as the layers land.

## Errors

| Status | Cause | Body |
|---|---|---|
| 400 | Validation: no `accountSid`, empty or oversized list, name over 255 characters, neither `groupSid` nor `groupName` | `invalid_params` by field |
| 403 | Caller lacks update permission on the account | generic detail |
| 404 | `groupSid` unknown or not visible to the caller | generic detail |
| 409 | `DataIntegrityViolationException`, for example a concurrent create of the same name | `Please retry the operation and if needed contact support.` The constraint name is never sent to the client. The cause is logged at WARN. Asserted by `GlobalExceptionHandlerTest.shouldReturnConflictWithRetryMessageOnDataIntegrityViolation`, `shouldNotLeakTheConstraintDetailOnDataIntegrityViolation` and `shouldLogTheCauseAtWarnOnDataIntegrityViolation` |
| 422 | A sid is missing, from another account, or deleted | generic detail |
| 422 | Transactions are in other groups and `replaceExistingGroup` is false | generic detail plus `group_conflicts` |

`group_conflicts` shape:

```json
{
  "group_conflicts": [
    { "groupSid": "uuid", "groupName": "Birthday", "transactionSids": ["uuid", "uuid"] }
  ]
}
```

The user resolves a conflict by resending with `replaceExistingGroup: true`, or without the listed transactions.

`group_conflicts` is a top-level field of the error body, next to the usual `detail`, `title`, `type`, `instance` and `timestamp`. The handler adds every entry of the exception's extra properties to the body and keeps the rest of the envelope. Asserted by `GlobalExceptionHandlerTest.shouldExposeExtraPropertiesAsTopLevelFieldsAlongsideTheEnvelope`. An exception without extra properties adds no extra field (`shouldNotAddAnyExtraFieldWhenTheExceptionHasNoExtraProperties`). The content of the conflicts (one entry per other group, with its transaction sids) is built by the service and asserted by `AssignToGroupServiceImplTest.shouldReportOneConflictPerOtherGroup`.

## Where the code lives
All paths under `src/main/java/me/ferreira/graveto/moneytracker/transactions/`.

| Concern | Class |
|---|---|
| Endpoints | `web/TransactionGroupController` |
| Request and response DTOs | `web/dto/request/transactiongroup/*`, `web/dto/response/transactiongroup/TransactionGroupResponseDto` (assign and ungroup), `TransactionGroupSummaryResponseDto` (list) |
| Orchestration | `service/transactiongroup/impl/TransactionGroupServiceImpl` |
| Commands and results | `service/transactiongroup/command/*`, `service/transactiongroup/payload/AssignToGroupDetails`, `UngroupDetails`, `GroupConflict`, `GroupDetails` (list, with `CurrencyTotals`), `service/transaction/command/GenerateTransactionGroupAggregateCommand` |
| Aggregation | `service/transactiongroup/impl/GroupAggregateAccumulator` (folds the aggregate rows into one result per group) |
| Domain | `domain/TransactionGroup`, `TransactionGroupAccount`, `GroupAssignmentOutcome`, `Transaction.assignToGroup`, `removeFromGroup` and `markAsDeleted`, `domain/projection/TransactionGroupAggregateProjection` |
| Queries | `repository/transactiongroup/*` (`TransactionGroupSpecs` builds the list filters with `EXISTS` subqueries), `repository/transactiongroupaccount/*`, `repository/transaction/TransactionJpaRepository.generateTransactionGroupAggregates` and `countByTransactionGroupForUser` |
| Migrations | `src/main/resources/db/migration/moneytracker/V202610191800__create_transaction_groups.sql`, `V202611141800__add_transaction_group_accounts_index_and_cascade.sql` |
| Error extension | `common/web/exception/ApplicationException.extraProperties`, `GlobalExceptionHandler` |

## Known limits and unverified points
- **Duplicate names across a household:** uniqueness is per creator. Two users creating the same new name at the same moment can end up with two groups. The lookup resolves such a tie to the oldest.
- `findOldestByName` with an empty visible-groups list (first-ever assign by name) works: `AssignToGroupIT.shouldCreateGroupByNameWhenUserHasNoVisibleGroups`.
- `totalTransactions` counts the assignments of the same request, so Hibernate flushes before the count query: `AssignToGroupIT.shouldCreateGroupByNameWhenUserHasNoVisibleGroups` (2 of 2), `shouldReuseGroupByNameAndReportTheTotalAcrossRequests` (3 after 2 plus 1) and `shouldCountAddedAndAlreadyInGroupInTheSameRequest`.
- Group names ignore case and accents, both in the lookup and in the unique index (`ignore_accents` collation with `LOWER`). Lookup: `AssignToGroupIT.shouldMatchGroupNameIgnoringCase` and `shouldMatchGroupNameIgnoringAccents` ("ferias" finds "Férias"). Uniqueness for the same creator: `shouldRejectTwoGroupsOfTheSameCreatorWhoseNamesDifferOnlyByCase` and `shouldRejectTwoGroupsOfTheSameCreatorWhoseNamesDifferOnlyByAccents`. `LIKE` on this column fails with SQLSTATE 0A000 on Postgres 16, which is why the list has no name filter yet (see the list rules and the known limit below).
- Concurrent creates of the same name return a 409 from the `DataIntegrityViolationException` handler. The handler is asserted by `GlobalExceptionHandlerTest`. A real concurrent create is **unverified**: the ITs only show that the second save fails at the database.
- The same name from two different creators is allowed, because uniqueness is per creator. Asserted by `AssignToGroupIT.shouldPickTheOldestWhenTwoVisibleGroupsShareTheSameName`, which saves both groups without error.
- **Unverified:** the foreign keys `ON DELETE SET NULL` (`transactions.group_id`) and `ON DELETE CASCADE` (`transaction_group_accounts.group_id`) are applied by the migrations on every integration test run, but no test deletes a group. No code path deletes a group today, so this only matters once a delete-group feature exists.
- **List, no name filter yet:** filtering groups by name needs `LIKE` on the nondeterministic `ignore_accents` column, which Postgres 16 rejects. A workaround with a second, deterministic collation was tried and dropped on purpose, because it made the filter accent sensitive and so different from the assign lookup. PostgreSQL 18 supports `LIKE` on nondeterministic collations, so the filter comes with the upgrade, as a plain `lower(name) like lower(pattern)` in `TransactionGroupSpecs` (the `LOWER` stays: the collation most likely keeps case significant, which was inferred from its definition and not tested). Two `@Disabled` tests in `FindAllTransactionGroupsIT` already describe the expected behavior. Until then, a client that needs name search has to filter the page itself.
- **List, currencies:** totals are never added across currencies, because there is no exchange rate in the system. A group that spans currencies returns one entry per currency, ordered by currency code.
- **List, opening balance:** a group that only holds an opening balance shows `transactionCount` 1 and no totals. Assign still accepts opening-balance transactions, which is a separate rule left out of this change.
- **List, amount signs:** the totals sum stored amounts as they are. Expense and income amounts are validated as positive on create (`CreateTransactionRequestDto`), which is why net is income minus expense. The sign of amounts created by the transfer flow was not checked.
- **List, indexes:** `transactions` has no index on `occurred_at`, so the date filter relies on the `group_id` index and the account filter. It was not measured and no index was added.
- **List, time zone:** the date range compares plain local date-times (start of the first day up to, but not including, the day after the last day), with no time zone conversion.
- **List, order by creation date:** two groups saved within the same instant are ordered by `id`, which follows insertion order, so ties are stable but not meaningful.
- **No drill-down yet:** there is no endpoint to list the transactions of one group. `GET /transactions` requires an `accountSid` and has no group filter.
