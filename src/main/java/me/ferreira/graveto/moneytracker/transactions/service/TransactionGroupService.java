package me.ferreira.graveto.moneytracker.transactions.service;

import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.command.AssignToGroupCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.command.FindAllGroupsCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.command.UngroupCommand;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.payload.AssignToGroupDetails;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.payload.GroupDetails;
import me.ferreira.graveto.moneytracker.transactions.service.transactiongroup.payload.UngroupDetails;
import org.springframework.data.domain.Page;

public interface TransactionGroupService {

  Page<GroupDetails> findAll(FindAllGroupsCommand command);

  AssignToGroupDetails assignToGroup(AssignToGroupCommand command);

  UngroupDetails ungroup(UngroupCommand command);

}
