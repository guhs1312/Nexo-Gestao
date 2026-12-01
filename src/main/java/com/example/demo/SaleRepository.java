package com.example.demo;

import com.example.demo.Entities.Sale;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SaleRepository extends JpaRepository<Sale, UUID> {
	Optional<Sale> findFirstByStatusOrderByCreatedAtAsc(String status);
	List<Sale> findAllByStatusOrderByNumberDesc(String status);
	List<Sale> findAllByStatusInOrderByNumberDesc(List<String> statuses);
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select s from Sale s where s.id = :id")
	Optional<Sale> findLockedById(@Param("id") UUID id);
}
