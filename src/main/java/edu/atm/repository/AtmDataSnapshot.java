package edu.atm.repository;

import edu.atm.model.Account;
import edu.atm.model.AtmCard;
import edu.atm.model.CashDispenser;
import edu.atm.model.Customer;
import edu.atm.model.TransactionRecord;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 對應本地 atm-data.json 的完整資料結構（資料存放型態）
 */
public class AtmDataSnapshot {
    private Map<Long, Customer> customers = new LinkedHashMap<>();
    private Map<String, Account> accounts = new LinkedHashMap<>();
    private Map<String, AtmCard> cardsById = new LinkedHashMap<>();
    private CashDispenser cashDispenser;
    private List<TransactionRecord> transactionRecords = new ArrayList<>();
    private long nextTransactionId = 1L;

    public AtmDataSnapshot() {}

    public Map<Long, Customer> getCustomers() { return customers; }
    public void setCustomers(Map<Long, Customer> customers) { this.customers = customers; }

    public Map<String, Account> getAccounts() { return accounts; }
    public void setAccounts(Map<String, Account> accounts) { this.accounts = accounts; }

    public Map<String, AtmCard> getCardsById() { return cardsById; }
    public void setCardsById(Map<String, AtmCard> cardsById) { this.cardsById = cardsById; }

    public CashDispenser getCashDispenser() { return cashDispenser; }
    public void setCashDispenser(CashDispenser cashDispenser) { this.cashDispenser = cashDispenser; }

    public List<TransactionRecord> getTransactionRecords() { return transactionRecords; }
    public void setTransactionRecords(List<TransactionRecord> transactionRecords) { this.transactionRecords = transactionRecords; }

    public long getNextTransactionId() { return nextTransactionId; }
    public void setNextTransactionId(long nextTransactionId) { this.nextTransactionId = nextTransactionId; }
}