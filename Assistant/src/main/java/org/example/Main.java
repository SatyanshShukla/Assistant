package org.example;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class Main {

    // Add this static block here
    static {
        System.setProperty("jna.library.path", "/opt/homebrew/lib");
    }

    public static void main(String[] args) {
        SpringApplication.run(Main.class, args);
    }
}
