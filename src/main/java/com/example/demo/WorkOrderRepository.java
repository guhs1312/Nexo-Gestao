package com.example.demo;

import com.example.demo.Entities.WorkOrder;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkOrderRepository extends JpaRepository<WorkOrder, UUID> {
	@EntityGraph(attributePaths = {"equipmentRecord", "client", "lines.product", "lines.reservation"})
	List<WorkOrder> findAllByOrderByNumberDesc();
	boolean existsByClientId(UUID clientId);
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select o from WorkOrder o where o.id = :id")
	Optional<WorkOrder> findLockedById(@Param("id") UUID id);
	@EntityGraph(attributePaths = {"equipmentRecord", "client", "lines.product", "lines.reservation"})
	@Query("select o from WorkOrder o where o.id = :id")
	Optional<WorkOrder> findWithDetailsById(@Param("id") UUID id);
}
