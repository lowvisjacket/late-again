package io.github.lowvisjacket.lateagain;

import org.springframework.boot.SpringApplication;

public class TestLateAgainApplication {

	public static void main(String[] args) {
		SpringApplication.from(LateAgainApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
