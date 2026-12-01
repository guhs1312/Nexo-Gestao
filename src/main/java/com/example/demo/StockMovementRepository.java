package com.example.demo;

import com.example.demo.Entities.StockMovement;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface StockMovementRepository extends JpaRepository<StockMovement, UUID> {
	@EntityGraph(attributePaths = {"product", "supplier", "workOrder", "sale", "reservation"})
	List<StockMovement> findTop200ByOrderByCreatedAtDesc();
}
