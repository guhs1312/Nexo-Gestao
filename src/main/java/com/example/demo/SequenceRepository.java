package com.example.demo;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface SequenceRepository extends Repository<com.example.demo.Entities.Client, java.util.UUID> {
	@Query(value = "select nextval('work_order_number_seq')", nativeQuery = true)
	long nextWorkOrderNumber();

	@Query(value = "select nextval('sale_number_seq')", nativeQuery = true)
	long nextSaleNumber();
}
