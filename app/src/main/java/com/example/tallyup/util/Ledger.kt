package com.example.tallyup.util

import com.example.tallyup.data.Account
import com.example.tallyup.data.BalanceMove
import com.example.tallyup.data.Txn

/**
 * The single source of truth for how a transaction moves money. Balances are never stored; they are
 * always computed from [Account.initialBalance] plus the effect of every transaction, so adding,
 * editing, deleting and transferring can never leave a balance out of sync.
 *
 * Rules:
 *  - income adds to its account, expense subtracts from its account;
 *  - a transfer subtracts from its source ([Txn.accountId]) and adds to its target
 *    ([Txn.transferAccountId]); it is neither income nor expense;
 *  - a transfer whose source and target are the same account has no effect;
 *  - loans, repayments, fronted bill money and settlements are [BalanceMove]s: signed amounts added to the
 *    account on top of its transactions. They are not transactions, so they never count as income or expense.
 */
object Ledger {
    /** Signed effect of [t] on [accountId]'s balance (0.0 when [t] does not touch it). */
    fun effect(t: Txn, accountId: Long): Double {
        val to = t.transferAccountId
        return if (to != null) {
            when {
                to == t.accountId -> 0.0
                t.accountId == accountId -> -t.amount
                to == accountId -> t.amount
                else -> 0.0
            }
        } else if (t.accountId == accountId) {
            if (t.isIncome) t.amount else -t.amount
        } else {
            0.0
        }
    }

    /** True when [t] belongs in [accountId]'s history (its own entries and transfers in or out). */
    fun affects(t: Txn, accountId: Long): Boolean =
        t.accountId == accountId || t.transferAccountId == accountId

    fun balance(account: Account, txns: List<Txn>, moves: List<BalanceMove> = emptyList()): Double =
        Money.round(
            account.initialBalance +
                Money.sum(txns.map { effect(it, account.id) }) +
                Money.sum(moves.filter { it.accountId == account.id }.map { it.amount })
        )

    fun balances(accounts: List<Account>, txns: List<Txn>, moves: List<BalanceMove> = emptyList()): Map<Long, Double> =
        accounts.associate { it.id to balance(it, txns, moves) }

    /** Income and expense only; transfers are excluded from both. */
    fun income(txns: List<Txn>): Double =
        Money.sum(txns.filter { !it.isTransfer && it.isIncome }.map { it.amount })

    fun expense(txns: List<Txn>): Double =
        Money.sum(txns.filter { !it.isTransfer && !it.isIncome }.map { it.amount })

    /**
     * What [target]'s balance would be if [removed] were deleted and all its transactions
     * (including transfers pointing at it) were moved to [target].
     */
    fun balanceAfterMerge(target: Account, removed: Long, txns: List<Txn>, moves: List<BalanceMove> = emptyList()): Double {
        val moved = txns.map {
            it.copy(
                accountId = if (it.accountId == removed) target.id else it.accountId,
                transferAccountId = it.transferAccountId?.let { to -> if (to == removed) target.id else to }
            )
        }
        val movedMoves = moves.map { if (it.accountId == removed) it.copy(accountId = target.id) else it }
        return balance(target, moved, movedMoves)
    }
}
