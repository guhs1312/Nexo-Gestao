package com.example.demo;

import com.example.demo.Entities.Reservation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.UUID;

public interface ReservationRepository extends JpaRepository<Reservation, UUID> {
	@Query("select coalesce(sum(case when r.quantity > r.consumed + r.released then r.quantity - r.consumed - r.released else 0 end), 0L) " +
		"from Reservation r where r.product.id = :productId and r.workOrder.status = 'IN_PROGRESS'")
	Long outstandingForProduct(@Param("productId") UUID productId);
	@Query("select coalesce(sum(case when r.quantity > r.consumed + r.released then r.quantity - r.consumed - r.released else 0 end), 0L) " +
		"from Reservation r where r.product.id = :productId and r.workOrder.id = :workOrderId and r.workOrder.status = 'IN_PROGRESS'")
	Long outstandingForProductAndWorkOrder(@Param("productId") UUID productId, @Param("workOrderId") UUID workOrderId);
	List<Reservation> findAllByWorkOrderId(UUID orderId);
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select r from Reservation r where r.id = :id")
	java.util.Optional<Reservation> findLockedById(@Param("id") UUID id);
}
