package com.ankan.flashsale.sale;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface SaleRepository extends JpaRepository<Sale, UUID> {

    // JOIN FETCH loads the product in the same query; without it, listing N sales would run N extra queries.
    @Query("SELECT s FROM Sale s JOIN FETCH s.product WHERE s.endsAt > :now ORDER BY s.startsAt, s.id")
    List<Sale> findLiveAndUpcoming(Instant now);

    @Query("SELECT s FROM Sale s JOIN FETCH s.product WHERE s.id = :id")
    Optional<Sale> findWithProductById(UUID id);

    @Query("SELECT s FROM Sale s JOIN FETCH s.product WHERE s.id IN :ids")
    List<Sale> findAllWithProductByIdIn(Collection<UUID> ids);

    @Query("SELECT s FROM Sale s JOIN FETCH s.product WHERE s.endsAt > :cutoff ORDER BY s.createdAt DESC, s.id DESC")
    List<Sale> findNewestEndingAfter(Instant cutoff, Limit limit);

    List<Sale> findByStatusAndStartsAtLessThanEqual(SaleStatus status, Instant startsAt);

    @Query("SELECT s.id FROM Sale s WHERE s.status <> SCHEDULED AND s.endsAt > :cutoff")
    List<UUID> findStartedIdsEndingAfter(Instant cutoff);

    @Query("""
            SELECT s FROM Sale s JOIN FETCH s.product
            WHERE s.status <> SCHEDULED AND s.endsAt > :cutoff ORDER BY s.createdAt DESC, s.id DESC""")
    List<Sale> findStartedEndingAfter(Instant cutoff);

    @Query("SELECT s.id FROM Sale s WHERE s.status = LIVE")
    List<UUID> findLiveIds();

    // The status condition makes both updates safe to run from several app instances at once.
    @Modifying
    @Transactional
    @Query("UPDATE Sale s SET s.status = LIVE WHERE s.id = :id AND s.status = SCHEDULED")
    int markLive(UUID id);

    @Modifying
    @Transactional
    @Query("UPDATE Sale s SET s.status = ENDED WHERE s.status <> ENDED AND s.endsAt <= :now")
    int markEnded(Instant now);
}
