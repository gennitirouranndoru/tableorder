package com.mikazuki.tableorder;

import org.springframework.boot.SpringApplication;

public class TestTableOrderApplication {

	public static void main(String[] args) {
		SpringApplication.from(TableOrderApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
