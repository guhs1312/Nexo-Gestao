package com.example.demo;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;

@SpringBootTest
class DemoApplicationTests {
	@Autowired private ManagementService managementService;

	@Test
	void contextLoads() {
	}

	@Test
	void managementReportQueriesPostgresAggregates() {
		Assertions.assertNotNull(managementService.report(
			LocalDate.of(1900, 1, 1), LocalDate.of(1900, 1, 1)));
	}

}
