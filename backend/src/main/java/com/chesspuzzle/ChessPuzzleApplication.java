package com.chesspuzzle;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ChessPuzzleApplication {
    public static void main(String[] args) {
        SpringApplication.run(ChessPuzzleApplication.class, args);
    }
}
