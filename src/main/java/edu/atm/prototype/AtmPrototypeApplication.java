package edu.atm.prototype;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "edu.atm")
public class AtmPrototypeApplication {
    public static void main(String[] args) {
        SpringApplication.run(AtmPrototypeApplication.class, args);
    }
}