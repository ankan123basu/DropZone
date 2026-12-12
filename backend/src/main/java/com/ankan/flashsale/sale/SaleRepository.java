package com.ankan.flashsale.sale;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SaleRepository extends JpaRepository<Sale, UUID> {

    // JOIN FETCH loads the product in the same query; without it, listing N sales would run N extra queries.
    @Query("SELECT s FROM Sale s JOIN FETCH s.product WHERE s.endsAt > :now ORDER BY s.startsAt, s.id")
    List<Sale> findLiveAndUpcoming(Instant now);

    @Query("SELECT s FROM Sale s JOIN FETCH s.product WHERE s.id = :id")
    Optional<Sale> findWithProductById(UUID id);
}
