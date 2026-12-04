package edu.atm.repository;

import edu.atm.model.TransactionRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TransactionRecordRepository extends JpaRepository<TransactionRecord, Long> {
    List<TransactionRecord> findByAccountNumberOrderByTransactionTimeDesc(String accountNumber);
}