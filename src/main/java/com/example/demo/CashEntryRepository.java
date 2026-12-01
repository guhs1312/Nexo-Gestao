package com.example.demo;

import com.example.demo.Entities.CashEntry;
import com.example.demo.Entities.CashEntryOrigin;
import com.example.demo.Entities.CashEntryStatus;
import com.example.demo.Entities.CashCategory;
import com.example.demo.Entities.CashMovementType;
import com.example.demo.Entities.PaymentMethod;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CashEntryRepository extends JpaRepository<CashEntry, UUID> {
	@EntityGraph(attributePaths = {"supplier", "relatedEntry"})
	@Query("select e from CashEntry e where coalesce(e.expectedAt, e.occurredAt, e.createdAt) >= :start " +
		"and coalesce(e.expectedAt, e.occurredAt, e.createdAt) < :end " +
		"and (:type is null or e.type = :type) and (:paymentMethod is null or e.paymentMethod = :paymentMethod) " +
		"and (:category is null or e.category = :category) and (:status is null or e.status = :status) " +
		"order by coalesce(e.expectedAt, e.occurredAt, e.createdAt) desc, e.createdAt desc")
	List<CashEntry> findForPeriod(@Param("start") Instant start, @Param("end") Instant end,
		@Param("type") CashMovementType type, @Param("paymentMethod") PaymentMethod paymentMethod,
		@Param("category") CashCategory category, @Param("status") CashEntryStatus status);

	@Query("select e.status, e.type, sum(e.amount) from CashEntry e " +
		"where ((e.status = :settled and e.occurredAt >= :start and e.occurredAt < :end) " +
		"or (e.status <> :settled and " +
		"coalesce(e.expectedAt, e.occurredAt, e.createdAt) >= :start and coalesce(e.expectedAt, e.occurredAt, e.createdAt) < :end)) " +
		"and (:type is null or e.type = :type) and (:paymentMethod is null or e.paymentMethod = :paymentMethod) " +
		"and (:category is null or e.category = :category) and (:status is null or e.status = :status) " +
		"group by e.status, e.type")
	List<Object[]> aggregateForPeriod(@Param("start") Instant start, @Param("end") Instant end,
		@Param("type") CashMovementType type, @Param("paymentMethod") PaymentMethod paymentMethod,
		@Param("category") CashCategory category, @Param("status") CashEntryStatus status,
		@Param("settled") CashEntryStatus settled);

	Optional<CashEntry> findByOriginAndOriginId(CashEntryOrigin origin, UUID originId);
	Optional<CashEntry> findByIdempotencyKey(UUID idempotencyKey);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select e from CashEntry e where e.id = :id")
	Optional<CashEntry> findLockedById(@Param("id") UUID id);
}
