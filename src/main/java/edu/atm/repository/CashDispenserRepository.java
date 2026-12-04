package edu.atm.repository;

import edu.atm.model.CashDispenser;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CashDispenserRepository extends JpaRepository<CashDispenser, String> {
}