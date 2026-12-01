package com.example.demo;

import com.example.demo.Entities.SaleLine;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface SaleLineRepository extends JpaRepository<SaleLine, UUID> {}
