package com.example.demo;

import com.example.demo.Entities.EquipmentAttachment;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface EquipmentAttachmentRepository extends JpaRepository<EquipmentAttachment, UUID> {}
