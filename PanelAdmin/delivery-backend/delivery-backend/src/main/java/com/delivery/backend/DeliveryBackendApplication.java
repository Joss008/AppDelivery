package com.delivery.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class DeliveryBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(DeliveryBackendApplication.class, args);
	}

}
