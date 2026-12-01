package com.example.demo;

import com.example.demo.Entities.Equipment;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface EquipmentRepository extends JpaRepository<Equipment, UUID> {
	List<Equipment> findAllByOrderByCreatedAtDesc();
	boolean existsByClientId(UUID clientId);
}
