package me.ferreira.graveto.moneytracker.transactions.web;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import me.ferreira.graveto.moneytracker.transactions.domain.TransactionGroup_;
import me.ferreira.graveto.moneytracker.transactions.service.TransactionGroupService;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.command.AssignToGroupCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.command.FindAllGroupsCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.command.UngroupCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.payload.AssignToGroupDetails;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.payload.GroupDetails;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.payload.UngroupDetails;
import me.ferreira.graveto.moneytracker.transactions.web.dto.request.transactiongroup.AssignToGroupRequestDto;
import me.ferreira.graveto.moneytracker.transactions.web.dto.request.transactiongroup.TransactionGroupFilterRequestDto;
import me.ferreira.graveto.moneytracker.transactions.web.dto.request.transactiongroup.UngroupRequestDto;
import me.ferreira.graveto.moneytracker.transactions.web.dto.response.transactiongroup.TransactionGroupResponseDto;
import me.ferreira.graveto.moneytracker.transactions.web.dto.response.transactiongroup.TransactionGroupSummaryResponseDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.SortDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(value = "/transaction-groups")
@RequiredArgsConstructor
public class TransactionGroupController {

  private static final String UNGROUP_PATH = "/ungroup";

  private final TransactionGroupService transactionGroupService;

  @GetMapping(produces = "application/json")
  public ResponseEntity<Page<TransactionGroupSummaryResponseDto>> findAll(
      @AuthenticationPrincipal final UUID userSid,
      @Valid @ModelAttribute final TransactionGroupFilterRequestDto requestDto,
      @PageableDefault(size = 20) @SortDefault(sort = TransactionGroup_.NAME, direction = Sort.Direction.ASC)
      final Pageable pageable) {

    final FindAllGroupsCommand command = new FindAllGroupsCommand(
        userSid,
        requestDto.startDate(),
        requestDto.endDate(),
        pageable
    );

    final Page<GroupDetails> groupDetails = transactionGroupService.findAll(command);

    return ResponseEntity.ok().body(groupDetails.map(TransactionGroupSummaryResponseDto::from));
  }

  @PostMapping(produces = "application/json")
  public ResponseEntity<TransactionGroupResponseDto> assignToGroup(
      @AuthenticationPrincipal final UUID userSid,
      @Valid @RequestBody final AssignToGroupRequestDto requestDto) {

    final AssignToGroupCommand command = new AssignToGroupCommand(
        userSid,
        requestDto.accountSid(),
        requestDto.groupSid(),
        requestDto.groupName(),
        requestDto.transactionSids(),
        requestDto.replaceExistingGroup()
    );

    final AssignToGroupDetails assignToGroupDetails = transactionGroupService.assignToGroup(command);

    return ResponseEntity.ok().body(TransactionGroupResponseDto.from(assignToGroupDetails));
  }

  @PostMapping(path = UNGROUP_PATH, produces = "application/json")
  public ResponseEntity<TransactionGroupResponseDto> ungroup(
      @AuthenticationPrincipal final UUID userSid,
      @Valid @RequestBody final UngroupRequestDto requestDto) {

    final UngroupCommand command = new UngroupCommand(
        userSid,
        requestDto.accountSid(),
        requestDto.transactionSids()
    );

    final UngroupDetails ungroupDetails = transactionGroupService.ungroup(command);

    return ResponseEntity.ok(TransactionGroupResponseDto.from(ungroupDetails));
  }

}
