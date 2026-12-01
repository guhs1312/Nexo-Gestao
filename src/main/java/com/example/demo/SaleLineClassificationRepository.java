package com.example.demo;

import com.example.demo.Entities.SaleLineClassificationChange;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface SaleLineClassificationRepository extends JpaRepository<SaleLineClassificationChange, UUID> {}
