package com.example.tallyup.ui

import com.example.tallyup.data.AssetItem
import com.example.tallyup.data.AssetValue
import com.example.tallyup.data.BalanceMove
import com.example.tallyup.data.Bill
import com.example.tallyup.data.BillShare
import com.example.tallyup.data.Budget
import com.example.tallyup.data.Goal
import com.example.tallyup.data.GoalEntry
import com.example.tallyup.data.Label
import com.example.tallyup.data.Loan
import com.example.tallyup.data.LoanPayment
import com.example.tallyup.data.Person
import com.example.tallyup.data.Settlement
import com.example.tallyup.data.TxnLabel
import com.example.tallyup.data.TxnPerson

/** Everything the Money & Tools screens read, observed from the database in one snapshot. */
data class ToolsData(
    val people: List<Person> = emptyList(),
    val budgets: List<Budget> = emptyList(),
    val loans: List<Loan> = emptyList(),
    val payments: List<LoanPayment> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val goalEntries: List<GoalEntry> = emptyList(),
    val bills: List<Bill> = emptyList(),
    val shares: List<BillShare> = emptyList(),
    val settlements: List<Settlement> = emptyList(),
    val labels: List<Label> = emptyList(),
    val txnLabels: List<TxnLabel> = emptyList(),
    val txnPeople: List<TxnPerson> = emptyList(),
    val assets: List<AssetItem> = emptyList(),
    val assetValues: List<AssetValue> = emptyList(),
    val moves: List<BalanceMove> = emptyList()
) {
    /** The "Me" person's id, or -1 before it exists. */
    val selfId: Long get() = people.firstOrNull { it.isSelf }?.id ?: -1L
    fun personName(id: Long): String = people.firstOrNull { it.id == id }?.name ?: "Unknown"
}
