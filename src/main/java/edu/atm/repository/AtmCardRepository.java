package edu.atm.repository;

import edu.atm.model.AtmCard;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AtmCardRepository extends JpaRepository<AtmCard, String> {
    Optional<AtmCard> findByCardId(String cardId);
}